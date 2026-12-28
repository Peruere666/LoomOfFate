package com.loomoffate.rng;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.IntConsumer;

/**
 * Maintains a client-side shadow copy of {@code ServerPlayer.random} (48-bit LCG),
 * supporting all Minecraft versions from 1.12.2 through 26.4.1 via {@link VelocityEncoding},
 * {@link TrigTableMode}, and {@link XpSeedSyncMode}.
 */
public final class ShadowRngManager {
    public static final String DETAIL_RESPAWN = "loomoffate.status.detail.respawn";
    public static final String DETAIL_SPRINT = "loomoffate.status.detail.sprint";
    public static final String DETAIL_CONSUMABLE = "loomoffate.status.detail.consumable";
    public static final String DETAIL_XP_ORB = "loomoffate.status.detail.xp_orb";
    public static final String DETAIL_WATER = "loomoffate.status.detail.water";
    public static final String DETAIL_HURT = "loomoffate.status.detail.hurt";
    public static final String DETAIL_VELOCITY_MISMATCH = "loomoffate.status.detail.velocity_mismatch";
    public static final String DETAIL_XPSEED_MISMATCH = "loomoffate.status.detail.xpseed_mismatch";
    public static final String DETAIL_SOLVED_DROP = "loomoffate.status.detail.solved_drop";
    public static final String DETAIL_SOLVED_XPSEED = "loomoffate.status.detail.solved_xpseed";

    private static final long PENDING_EXPIRY_NANOS = 5_000_000_000L;
    private static final int MAX_PENDING_DROPS = 16;
    private static final double MAX_SPAWN_HORIZ_DIST_SQ = 4.0d;
    private static final double MAX_SPAWN_VERT_DIST = 2.5d;
    private static final int DRIFT_SCAN_MAX_STEPS = 16;

    private static final class PendingDrop {
        final float xRot;
        final float yRot;
        final double eyeX;
        final double eyeY;
        final double eyeZ;
        final long timestampNanos;

        PendingDrop(float xRot, float yRot, double eyeX, double eyeY, double eyeZ, long timestampNanos) {
            this.xRot = xRot;
            this.yRot = yRot;
            this.eyeX = eyeX;
            this.eyeY = eyeY;
            this.eyeZ = eyeZ;
            this.timestampNanos = timestampNanos;
        }
    }

    private final VelocityEncoding velocityEncoding;
    private final TrigTableMode trigMode;
    private final XpSeedSyncMode xpSeedSyncMode;

    private RngStatus status = RngStatus.UNSYNCED;
    private RngStatus statusBeforeSolving = RngStatus.UNSYNCED;
    private String statusDetailKey = "";
    private boolean hasState = false;
    private long internalState = 0L;
    private Integer knownCurrentXpSeed = null;
    private Integer expectedXpSeedAfterEnchant = null;
    private Short lastObservedShortXpSeed = null;

    private final Deque<PendingDrop> pendingDrops = new ArrayDeque<PendingDrop>();
    private boolean pendingEnchantClick = false;
    private long pendingEnchantClickNanos = 0L;
    private Integer preClickKnownXpSeed = null;

    private Integer previousConfirmedXpSeed = null;
    private int stepsSincePreviousXpSeed = 0;
    private boolean interferedSincePreviousXpSeed = false;

    private int lastDetectedDriftSteps = -1;

    private IntConsumer enchantConfirmedListener = null;
    private boolean awaitingUnsyncedEnchantConfirm = false;

    public ShadowRngManager() {
        this(VelocityEncoding.LP_VEC3, TrigTableMode.MODERN_DOUBLE_ROUND, XpSeedSyncMode.LOW_16_BITS);
    }

    public ShadowRngManager(
        VelocityEncoding velocityEncoding,
        TrigTableMode trigMode,
        XpSeedSyncMode xpSeedSyncMode
    ) {
        this.velocityEncoding = velocityEncoding != null ? velocityEncoding : VelocityEncoding.LP_VEC3;
        this.trigMode = trigMode != null ? trigMode : TrigTableMode.MODERN_DOUBLE_ROUND;
        this.xpSeedSyncMode = xpSeedSyncMode != null ? xpSeedSyncMode : XpSeedSyncMode.LOW_16_BITS;
    }

    public VelocityEncoding getVelocityEncoding() {
        return velocityEncoding;
    }

    public TrigTableMode getTrigMode() {
        return trigMode;
    }

    public XpSeedSyncMode getXpSeedSyncMode() {
        return xpSeedSyncMode;
    }

    public synchronized void setEnchantConfirmedListener(IntConsumer listener) {
        this.enchantConfirmedListener = listener;
    }

    public synchronized RngStatus getStatus() {
        return this.status;
    }

    public synchronized String getStatusDetailKey() {
        return this.statusDetailKey;
    }

    public synchronized OptionalLong getInternalState() {
        return this.hasState ? OptionalLong.of(this.internalState) : OptionalLong.empty();
    }

    public synchronized Integer getKnownCurrentXpSeed() {
        return this.knownCurrentXpSeed;
    }

    public synchronized int getLastDetectedDriftSteps() {
        return this.lastDetectedDriftSteps;
    }

    public synchronized void setSyncedState(long internalState, String sourceTag) {
        this.internalState = internalState & LegacyLcg.MASK;
        this.hasState = true;
        this.status = RngStatus.SYNCED;
        this.statusBeforeSolving = RngStatus.SYNCED;
        this.statusDetailKey = (sourceTag != null && !sourceTag.isEmpty()) ? sourceTag : DETAIL_SOLVED_DROP;
        this.pendingDrops.clear();
        this.pendingEnchantClick = false;
        this.preClickKnownXpSeed = null;
        this.expectedXpSeedAfterEnchant = null;
        this.previousConfirmedXpSeed = null;
        this.stepsSincePreviousXpSeed = 0;
        this.interferedSincePreviousXpSeed = false;
        this.awaitingUnsyncedEnchantConfirm = false;
        this.lastDetectedDriftSteps = -1;
    }

    public synchronized void setSolving(boolean solving) {
        if (solving) {
            if (this.status != RngStatus.SOLVING) {
                this.statusBeforeSolving = this.status;
            }
            this.status = RngStatus.SOLVING;
            this.statusDetailKey = "";
            this.pendingDrops.clear();
            this.pendingEnchantClick = false;
            this.preClickKnownXpSeed = null;
        } else if (this.status == RngStatus.SOLVING) {
            this.status = (this.statusBeforeSolving == RngStatus.SOLVING)
                ? RngStatus.UNSYNCED
                : this.statusBeforeSolving;
        }
    }

    public void setKnownCurrentXpSeed(Integer xpSeed) {
        IntConsumer listenerToNotify = null;
        int seedToNotify = 0;

        synchronized (this) {
            if (xpSeed == null) {
                this.knownCurrentXpSeed = null;
                return;
            }

            if (this.hasState
                    && (this.status == RngStatus.SYNCED || this.status == RngStatus.NEEDS_REVERIFY)
                    && this.expectedXpSeedAfterEnchant != null) {
                if (xpSeed.intValue() != this.expectedXpSeedAfterEnchant.intValue()) {
                    this.knownCurrentXpSeed = xpSeed;
                    this.expectedXpSeedAfterEnchant = null;
                    markDesyncedInternal(DETAIL_XPSEED_MISMATCH);
                    if (this.awaitingUnsyncedEnchantConfirm && this.enchantConfirmedListener != null) {
                        this.awaitingUnsyncedEnchantConfirm = false;
                        listenerToNotify = this.enchantConfirmedListener;
                        seedToNotify = xpSeed.intValue();
                    }
                } else {
                    this.expectedXpSeedAfterEnchant = null;
                    if (this.status == RngStatus.NEEDS_REVERIFY) {
                        this.status = RngStatus.SYNCED;
                        this.statusDetailKey = "";
                    }
                    this.knownCurrentXpSeed = xpSeed;
                    return;
                }
            } else {
                this.knownCurrentXpSeed = xpSeed;

                if (this.awaitingUnsyncedEnchantConfirm) {
                    this.awaitingUnsyncedEnchantConfirm = false;
                    if (this.enchantConfirmedListener != null) {
                        listenerToNotify = this.enchantConfirmedListener;
                        seedToNotify = xpSeed.intValue();
                    }
                }

                if ((!this.hasState || this.status == RngStatus.UNSYNCED || this.status == RngStatus.DESYNCED)
                        && this.status != RngStatus.SOLVING
                        && this.previousConfirmedXpSeed != null
                        && !this.interferedSincePreviousXpSeed
                        && this.stepsSincePreviousXpSeed > 0
                        && !xpSeed.equals(this.previousConfirmedXpSeed)) {
                    int firstSeed = this.previousConfirmedXpSeed.intValue();
                    int stepDelta = this.stepsSincePreviousXpSeed;
                    this.previousConfirmedXpSeed = null;
                    this.stepsSincePreviousXpSeed = 0;

                    List<Long> candidates = XpSeedSolver.solveFromConsecutiveXpSeeds(firstSeed, xpSeed.intValue(), stepDelta);
                    if (candidates.size() == 1) {
                        setSyncedState(candidates.get(0).longValue(), DETAIL_SOLVED_XPSEED);
                        this.knownCurrentXpSeed = xpSeed;
                    }
                }
            }
        }

        if (listenerToNotify != null) {
            listenerToNotify.accept(seedToNotify);
        }
    }

    public synchronized void markDesynced(String detailKey) {
        markDesyncedInternal(detailKey);
    }

    public synchronized void markNeedsReverify(String detailKey) {
        if (this.status == RngStatus.SYNCED) {
            this.status = RngStatus.NEEDS_REVERIFY;
            this.statusDetailKey = (detailKey != null) ? detailKey : "";
        } else if (this.status == RngStatus.NEEDS_REVERIFY && detailKey != null && !detailKey.isEmpty()) {
            this.statusDetailKey = detailKey;
        }
    }

    public synchronized void resetOnDisconnect() {
        this.status = RngStatus.UNSYNCED;
        this.statusBeforeSolving = RngStatus.UNSYNCED;
        this.statusDetailKey = "";
        this.hasState = false;
        this.internalState = 0L;
        this.knownCurrentXpSeed = null;
        this.expectedXpSeedAfterEnchant = null;
        this.lastObservedShortXpSeed = null;
        this.pendingDrops.clear();
        this.pendingEnchantClick = false;
        this.pendingEnchantClickNanos = 0L;
        this.preClickKnownXpSeed = null;
        this.previousConfirmedXpSeed = null;
        this.stepsSincePreviousXpSeed = 0;
        this.interferedSincePreviousXpSeed = false;
        this.awaitingUnsyncedEnchantConfirm = false;
        this.lastDetectedDriftSteps = -1;
    }

    public synchronized void onClientDropDispatched(
        float xRot,
        float yRot,
        double eyeX,
        double eyeY,
        double eyeZ
    ) {
        if (this.status == RngStatus.SOLVING) {
            return;
        }
        if (this.previousConfirmedXpSeed != null) {
            this.interferedSincePreviousXpSeed = true;
        }
        if (!this.hasState || (this.status != RngStatus.SYNCED && this.status != RngStatus.NEEDS_REVERIFY)) {
            return;
        }
        long now = System.nanoTime();
        pruneExpiredPendingDrops(now);
        while (this.pendingDrops.size() >= MAX_PENDING_DROPS) {
            this.pendingDrops.pollFirst();
        }
        this.pendingDrops.addLast(new PendingDrop(xRot, yRot, eyeX, eyeY, eyeZ, now));
    }

    public synchronized void onItemEntitySpawnPacket(
        double x,
        double y,
        double z,
        double vx,
        double vy,
        double vz
    ) {
        if (this.status == RngStatus.SOLVING) {
            return;
        }
        if (!this.hasState || (this.status != RngStatus.SYNCED && this.status != RngStatus.NEEDS_REVERIFY)) {
            return;
        }
        long[] observedQ = (this.velocityEncoding == VelocityEncoding.SHORT_8000)
            ? ShortVelocityCodec.quantize(vx, vy, vz)
            : LpVec3Codec.quantizeUnitScale(vx, vy, vz);
        onItemEntitySpawnQuantized(x, y, z, observedQ);
    }

    public synchronized void onItemEntitySpawnQuantized(double x, double y, double z, long[] observedQ) {
        if (this.status == RngStatus.SOLVING) {
            return;
        }
        if (!this.hasState || (this.status != RngStatus.SYNCED && this.status != RngStatus.NEEDS_REVERIFY)) {
            return;
        }
        long now = System.nanoTime();
        pruneExpiredPendingDrops(now);
        PendingDrop expectedDrop = this.pendingDrops.peekFirst();
        if (expectedDrop == null) {
            return;
        }

        double dx = x - expectedDrop.eyeX;
        double dz = z - expectedDrop.eyeZ;
        double dy = Math.abs(y - (expectedDrop.eyeY - 0.3d));
        if (dx * dx + dz * dz > MAX_SPAWN_HORIZ_DIST_SQ || dy > MAX_SPAWN_VERT_DIST) {
            return;
        }

        this.pendingDrops.pollFirst();
        long[] predictedQ = VanillaDropPhysics.simulateDropQuantized(
            this.internalState,
            expectedDrop.xRot,
            expectedDrop.yRot,
            this.velocityEncoding,
            this.trigMode
        );

        if (Arrays.equals(predictedQ, observedQ)) {
            this.internalState = LegacyLcg.advance(this.internalState, 4L);
            this.lastDetectedDriftSteps = -1;
            if (this.status == RngStatus.NEEDS_REVERIFY) {
                this.status = RngStatus.SYNCED;
                this.statusDetailKey = "";
            }
            return;
        }

        this.lastDetectedDriftSteps = scanSmallDrift(
            this.internalState,
            expectedDrop.xRot,
            expectedDrop.yRot,
            observedQ
        );
        markDesyncedInternal(DETAIL_VELOCITY_MISMATCH);
    }

    public synchronized void onEnchantButtonClicked(int buttonId) {
        if (buttonId < 0 || buttonId > 2) {
            return;
        }
        this.pendingEnchantClick = true;
        this.pendingEnchantClickNanos = System.nanoTime();
        this.preClickKnownXpSeed = this.knownCurrentXpSeed;
    }

    public boolean shortXpSeedMatches(int fullXpSeed, short observedShort) {
        if (this.xpSeedSyncMode == XpSeedSyncMode.MASKED_LOW_4_ZERO) {
            return ((short) (fullXpSeed & 0xFFFFFFF0)) == observedShort;
        }
        return ((short) fullXpSeed) == observedShort;
    }

    public void onEnchantmentSeedDataSlot(short truncatedXpSeed) {
        IntConsumer listenerToNotify = null;
        int seedToNotify = 0;

        synchronized (this) {
            long now = System.nanoTime();
            if (this.pendingEnchantClick && (now - this.pendingEnchantClickNanos > PENDING_EXPIRY_NANOS)) {
                this.pendingEnchantClick = false;
                this.preClickKnownXpSeed = null;
            }

            if (this.pendingEnchantClick) {
                this.pendingEnchantClick = false;
                Integer priorXpSeed = this.preClickKnownXpSeed;
                this.preClickKnownXpSeed = null;
                this.lastObservedShortXpSeed = Short.valueOf(truncatedXpSeed);
                this.knownCurrentXpSeed = null;

                if (this.hasState && (this.status == RngStatus.SYNCED || this.status == RngStatus.NEEDS_REVERIFY)) {
                    long nextState = LegacyLcg.stepForward(this.internalState);
                    int expectedXpSeed = (int) (nextState >>> 16);
                    if (shortXpSeedMatches(expectedXpSeed, truncatedXpSeed)) {
                        this.internalState = nextState;
                        this.knownCurrentXpSeed = Integer.valueOf(expectedXpSeed);
                        this.expectedXpSeedAfterEnchant = Integer.valueOf(expectedXpSeed);
                        this.awaitingUnsyncedEnchantConfirm = false;
                        if (this.status == RngStatus.NEEDS_REVERIFY) {
                            this.status = RngStatus.SYNCED;
                            this.statusDetailKey = "";
                        }
                        if (this.enchantConfirmedListener != null) {
                            listenerToNotify = this.enchantConfirmedListener;
                            seedToNotify = expectedXpSeed;
                        }
                    } else {
                        markDesyncedInternal(DETAIL_XPSEED_MISMATCH);
                        this.awaitingUnsyncedEnchantConfirm = true;
                    }
                } else if (this.status != RngStatus.SOLVING) {
                    this.awaitingUnsyncedEnchantConfirm = true;
                    if (priorXpSeed != null) {
                        this.previousConfirmedXpSeed = priorXpSeed;
                        this.stepsSincePreviousXpSeed = 1;
                        this.interferedSincePreviousXpSeed = false;
                    }
                }
            } else {
                if (this.knownCurrentXpSeed != null
                        && !shortXpSeedMatches(this.knownCurrentXpSeed.intValue(), truncatedXpSeed)) {
                    this.knownCurrentXpSeed = null;
                    this.expectedXpSeedAfterEnchant = null;
                }
                this.lastObservedShortXpSeed = Short.valueOf(truncatedXpSeed);
            }
        }

        if (listenerToNotify != null) {
            listenerToNotify.accept(seedToNotify);
        }
    }

    public synchronized void onRespawnPacket(boolean keepAllData) {
        this.pendingDrops.clear();
        this.pendingEnchantClick = false;
        this.preClickKnownXpSeed = null;
        this.previousConfirmedXpSeed = null;
        this.stepsSincePreviousXpSeed = 0;
        this.awaitingUnsyncedEnchantConfirm = false;

        if (!keepAllData) {
            this.hasState = false;
            this.expectedXpSeedAfterEnchant = null;
            if (this.status != RngStatus.UNSYNCED) {
                markDesyncedInternal(DETAIL_RESPAWN);
            }
            return;
        }

        if (this.status == RngStatus.SYNCED) {
            this.status = RngStatus.NEEDS_REVERIFY;
            this.statusDetailKey = DETAIL_RESPAWN;
        }
    }

    public synchronized void onClientTickRiskScan(
        boolean sprinting,
        boolean usingConsumable,
        boolean inWater,
        boolean hurtRecently,
        boolean nearXpOrb
    ) {
        if (sprinting || usingConsumable || inWater || hurtRecently || nearXpOrb) {
            if (this.previousConfirmedXpSeed != null) {
                this.interferedSincePreviousXpSeed = true;
            }
        }
        if (this.status != RngStatus.SYNCED) {
            return;
        }
        if (usingConsumable) {
            markNeedsReverify(DETAIL_CONSUMABLE);
        } else if (sprinting) {
            markNeedsReverify(DETAIL_SPRINT);
        } else if (nearXpOrb) {
            markNeedsReverify(DETAIL_XP_ORB);
        } else if (hurtRecently) {
            markNeedsReverify(DETAIL_HURT);
        } else if (inWater) {
            markNeedsReverify(DETAIL_WATER);
        }
    }

    private void markDesyncedInternal(String detailKey) {
        this.status = RngStatus.DESYNCED;
        this.statusBeforeSolving = RngStatus.DESYNCED;
        this.statusDetailKey = (detailKey != null) ? detailKey : "";
        this.pendingDrops.clear();
        this.expectedXpSeedAfterEnchant = null;
    }

    private void pruneExpiredPendingDrops(long nowNanos) {
        while (!this.pendingDrops.isEmpty()
                && (nowNanos - this.pendingDrops.peekFirst().timestampNanos > PENDING_EXPIRY_NANOS)) {
            this.pendingDrops.pollFirst();
        }
    }

    private int scanSmallDrift(long baseState, float xRot, float yRot, long[] observedQ) {
        long candidate = baseState;
        for (int offset = 1; offset <= DRIFT_SCAN_MAX_STEPS; offset++) {
            candidate = LegacyLcg.stepForward(candidate);
            long[] pred = VanillaDropPhysics.simulateDropQuantized(
                candidate, xRot, yRot, this.velocityEncoding, this.trigMode
            );
            if (Arrays.equals(pred, observedQ)) {
                return offset;
            }
        }
        return -1;
    }
}
