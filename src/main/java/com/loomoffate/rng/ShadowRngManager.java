package com.loomoffate.rng;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.IntConsumer;

/**
 * Maintains a client-side shadow copy of {@code ServerPlayer.random} (48-bit {@code LegacyRandomSource}),
 * advances it deterministically on verified drop (+4) and enchant (+1) events, detects desyncs immediately,
 * scans client-visible risk triggers without blindly guessing steps, and supports fallback 48-bit recovery
 * from two consecutive clean 32-bit {@code xpSeed} observations.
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

    private record PendingDrop(
        float xRot,
        float yRot,
        double eyeX,
        double eyeY,
        double eyeZ,
        long timestampNanos
    ) {
    }

    private RngStatus status = RngStatus.UNSYNCED;
    private RngStatus statusBeforeSolving = RngStatus.UNSYNCED;
    private String statusDetailKey = "";
    private boolean hasState = false;
    private long internalState = 0L;
    private Integer knownCurrentXpSeed = null;
    private Integer expectedXpSeedAfterEnchant = null;
    private Short lastObservedShortXpSeed = null;

    private final Deque<PendingDrop> pendingDrops = new ArrayDeque<>();
    private boolean pendingEnchantClick = false;
    private long pendingEnchantClickNanos = 0L;
    private Integer preClickKnownXpSeed = null;

    // Fallback 48-bit solver state (consecutive clean enchants while unsynced)
    private Integer previousConfirmedXpSeed = null;
    private int stepsSincePreviousXpSeed = 0;
    private boolean interferedSincePreviousXpSeed = false;

    // Diagnostic info for small-step drift detection (+1..+16) on velocity mismatch
    private int lastDetectedDriftSteps = -1;

    // Optional application-level listener notified exactly once per confirmed enchant with the new 32-bit xpSeed
    private IntConsumer enchantConfirmedListener = null;
    private boolean awaitingUnsyncedEnchantConfirm = false;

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

    /**
     * Diagnostic helper returning the detected drift step offset in {@code [1..16]} from the most
     * recent velocity mismatch, or {@code -1} if none matched.
     */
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

            // Cross-check full 32-bit xpSeed after an observed enchant when synced/reverify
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
                        seedToNotify = xpSeed;
                    }
                    // Notify outside lock below if needed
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
                        seedToNotify = xpSeed;
                    }
                }

                // Fallback 48-bit recovery from two consecutive clean 32-bit xpSeeds while unsynced/desynced
                if ((!this.hasState || this.status == RngStatus.UNSYNCED || this.status == RngStatus.DESYNCED)
                        && this.status != RngStatus.SOLVING
                        && this.previousConfirmedXpSeed != null
                        && !this.interferedSincePreviousXpSeed
                        && this.stepsSincePreviousXpSeed > 0
                        && !xpSeed.equals(this.previousConfirmedXpSeed)) {
                    int firstSeed = this.previousConfirmedXpSeed;
                    int stepDelta = this.stepsSincePreviousXpSeed;
                    this.previousConfirmedXpSeed = null;
                    this.stepsSincePreviousXpSeed = 0;

                    List<Long> candidates = XpSeedSolver.solveFromConsecutiveXpSeeds(firstSeed, xpSeed, stepDelta);
                    if (candidates.size() == 1) {
                        setSyncedState(candidates.get(0), DETAIL_SOLVED_XPSEED);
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
        // Never false-flag desync while AutoSolveController owns drop velocity collection.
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

        // Spatial filter: ignore unrelated item entities spawned elsewhere in the world.
        double dx = x - expectedDrop.eyeX();
        double dz = z - expectedDrop.eyeZ();
        double dy = Math.abs(y - (expectedDrop.eyeY() - 0.3d));
        if (dx * dx + dz * dz > MAX_SPAWN_HORIZ_DIST_SQ || dy > MAX_SPAWN_VERT_DIST) {
            return;
        }

        this.pendingDrops.pollFirst();
        long[] observedQ = LpVec3Codec.quantizeUnitScale(vx, vy, vz);
        long[] predictedQ = VanillaDropPhysics.simulateDropQuantized(
            this.internalState,
            expectedDrop.xRot(),
            expectedDrop.yRot()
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

        // Mismatch: scan small forward step offsets (+1..+16) for diagnostics, then mark DESYNCED.
        this.lastDetectedDriftSteps = scanSmallDrift(
            this.internalState,
            expectedDrop.xRot(),
            expectedDrop.yRot(),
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
                this.lastObservedShortXpSeed = truncatedXpSeed;
                this.knownCurrentXpSeed = null;

                if (this.hasState && (this.status == RngStatus.SYNCED || this.status == RngStatus.NEEDS_REVERIFY)) {
                    long nextState = LegacyLcg.stepForward(this.internalState);
                    int expectedXpSeed = (int) (nextState >>> 16);
                    if ((short) expectedXpSeed == truncatedXpSeed) {
                        this.internalState = nextState;
                        this.knownCurrentXpSeed = expectedXpSeed;
                        this.expectedXpSeedAfterEnchant = expectedXpSeed;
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
                        // Record first confirmed 32-bit xpSeed to attempt fallback 48-bit solve after next lift.
                        this.previousConfirmedXpSeed = priorXpSeed;
                        this.stepsSincePreviousXpSeed = 1;
                        this.interferedSincePreviousXpSeed = false;
                    }
                }
            } else {
                // Initial container sync or unexpected external xpSeed change
                if (this.knownCurrentXpSeed != null && (short) this.knownCurrentXpSeed.intValue() != truncatedXpSeed) {
                    this.knownCurrentXpSeed = null;
                    this.expectedXpSeedAfterEnchant = null;
                }
                this.lastObservedShortXpSeed = truncatedXpSeed;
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
            // Death respawn creates a fresh ServerPlayer with a brand-new 48-bit RNG.
            this.hasState = false;
            this.expectedXpSeedAfterEnchant = null;
            if (this.status != RngStatus.UNSYNCED) {
                markDesyncedInternal(DETAIL_RESPAWN);
            }
            return;
        }

        // keepAllData == true covers both ordinary dimension teleports (same RNG) and End exit (new RNG).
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
                && (nowNanos - this.pendingDrops.peekFirst().timestampNanos() > PENDING_EXPIRY_NANOS)) {
            this.pendingDrops.pollFirst();
        }
    }

    private static int scanSmallDrift(long baseState, float xRot, float yRot, long[] observedQ) {
        long candidate = baseState;
        for (int offset = 1; offset <= DRIFT_SCAN_MAX_STEPS; offset++) {
            candidate = LegacyLcg.stepForward(candidate);
            long[] pred = VanillaDropPhysics.simulateDropQuantized(candidate, xRot, yRot);
            if (Arrays.equals(pred, observedQ)) {
                return offset;
            }
        }
        return -1;
    }
}
