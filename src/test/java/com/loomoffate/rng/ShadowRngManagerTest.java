package com.loomoffate.rng;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadowRngManagerTest {

    private static double[] quantizedDecodedDrop(long stateBefore, float xRot, float yRot) {
        long[] q = VanillaDropPhysics.simulateDropQuantized(stateBefore, xRot, yRot);
        return LpVec3Codec.decode(1L, q[0], q[1], q[2]);
    }

    @Test
    void tracksDropsAndEnchantsAccuratelyAndIgnoresDistantItems() {
        ShadowRngManager mgr = new ShadowRngManager();
        long s0 = 0x123456789ABCL & LegacyLcg.MASK;
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);

        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        assertEquals(OptionalLong.of(s0), mgr.getInternalState());

        // 1. Dispatch drop at arbitrary pitch/yaw
        float xRot = 32.5f;
        float yRot = -114.0f;
        mgr.onClientDropDispatched(xRot, yRot, 10.0d, 65.62d, -20.0d);

        // Unrelated item entity spawned 30 blocks away must be ignored
        mgr.onItemEntitySpawnPacket(40.0d, 65.0d, -20.0d, 0.1d, 0.2d, -0.1d);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        assertEquals(OptionalLong.of(s0), mgr.getInternalState());

        // Matching item entity near eye position advances +4 steps
        double[] vel = quantizedDecodedDrop(s0, xRot, yRot);
        mgr.onItemEntitySpawnPacket(10.05d, 65.32d, -20.02d, vel[0], vel[1], vel[2]);
        long sAfterDrop = LegacyLcg.advance(s0, 4L);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        assertEquals(OptionalLong.of(sAfterDrop), mgr.getInternalState());

        // 2. Enchant operation advances +1 step and verifies DataSlot #3 low-16 bits
        long sAfterEnchant = LegacyLcg.stepForward(sAfterDrop);
        int expectedXpSeed = (int) (sAfterEnchant >>> 16);
        mgr.onEnchantButtonClicked(2);
        mgr.onEnchantmentSeedDataSlot((short) expectedXpSeed);

        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        assertEquals(OptionalLong.of(sAfterEnchant), mgr.getInternalState());
        assertEquals(expectedXpSeed, mgr.getKnownCurrentXpSeed());

        // Full 32-bit confirmation succeeds
        mgr.setKnownCurrentXpSeed(expectedXpSeed);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());
    }

    @Test
    void detectsVelocityMismatchAndRecordsSmallDriftOffset() {
        ShadowRngManager mgr = new ShadowRngManager();
        long s0 = 0x55AA33CC11EEL & LegacyLcg.MASK;
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);

        // Server actually drifted by +4 steps (e.g. unnoticed sprint tick)
        long driftedState = LegacyLcg.advance(s0, 4L);
        double[] actualVel = quantizedDecodedDrop(driftedState, 90.0f, 0.0f);

        mgr.onClientDropDispatched(90.0f, 0.0f, 0.0d, 64.62d, 0.0d);
        mgr.onItemEntitySpawnPacket(0.0d, 64.32d, 0.0d, actualVel[0], actualVel[1], actualVel[2]);

        assertEquals(RngStatus.DESYNCED, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_VELOCITY_MISMATCH, mgr.getStatusDetailKey());
        assertEquals(4, mgr.getLastDetectedDriftSteps());
    }

    @Test
    void detectsXpSeedMismatchOnShortAndFull32BitCheck() {
        ShadowRngManager mgr = new ShadowRngManager();
        long s0 = 0x777711112222L & LegacyLcg.MASK;
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);

        long sNext = LegacyLcg.stepForward(s0);
        int expectedXpSeed = (int) (sNext >>> 16);

        // Wrong low-16 bits immediately desyncs
        mgr.onEnchantButtonClicked(0);
        mgr.onEnchantmentSeedDataSlot((short) (expectedXpSeed ^ 0x00FF));
        assertEquals(RngStatus.DESYNCED, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_XPSEED_MISMATCH, mgr.getStatusDetailKey());

        // Matching low-16 bits but wrong upper-16 bits caught by full 32-bit lift check
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.onEnchantButtonClicked(1);
        mgr.onEnchantmentSeedDataSlot((short) expectedXpSeed);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());

        mgr.setKnownCurrentXpSeed(expectedXpSeed ^ 0x00010000);
        assertEquals(RngStatus.DESYNCED, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_XPSEED_MISMATCH, mgr.getStatusDetailKey());
    }

    @Test
    void handlesRespawnAndRiskScansAndReverificationProperly() {
        ShadowRngManager mgr = new ShadowRngManager();
        long s0 = 0x2468ACE01357L & LegacyLcg.MASK;
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);

        // Dimension teleport (keepAllData = true) -> NEEDS_REVERIFY without discarding state
        mgr.onRespawnPacket(true);
        assertEquals(RngStatus.NEEDS_REVERIFY, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_RESPAWN, mgr.getStatusDetailKey());
        assertEquals(OptionalLong.of(s0), mgr.getInternalState());

        // Verified matching drop restores SYNCED
        double[] vel = quantizedDecodedDrop(s0, 90.0f, 0.0f);
        mgr.onClientDropDispatched(90.0f, 0.0f, 0.0d, 64.62d, 0.0d);
        mgr.onItemEntitySpawnPacket(0.0d, 64.32d, 0.0d, vel[0], vel[1], vel[2]);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        long s1 = LegacyLcg.advance(s0, 4L);
        assertEquals(OptionalLong.of(s1), mgr.getInternalState());

        // Risk scan triggers (never guesses steps!)
        mgr.onClientTickRiskScan(true, false, false, false, false);
        assertEquals(RngStatus.NEEDS_REVERIFY, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_SPRINT, mgr.getStatusDetailKey());
        assertEquals(OptionalLong.of(s1), mgr.getInternalState());

        mgr.setSyncedState(s1, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.onClientTickRiskScan(false, true, false, false, false);
        assertEquals(ShadowRngManager.DETAIL_CONSUMABLE, mgr.getStatusDetailKey());

        mgr.setSyncedState(s1, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.onClientTickRiskScan(false, false, false, false, true);
        assertEquals(ShadowRngManager.DETAIL_XP_ORB, mgr.getStatusDetailKey());

        mgr.setSyncedState(s1, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.onClientTickRiskScan(false, false, true, false, false);
        assertEquals(ShadowRngManager.DETAIL_WATER, mgr.getStatusDetailKey());

        mgr.setSyncedState(s1, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.onClientTickRiskScan(false, false, false, true, false);
        assertEquals(ShadowRngManager.DETAIL_HURT, mgr.getStatusDetailKey());

        // Death respawn (keepAllData = false) -> DESYNCED immediately and clears state
        mgr.onRespawnPacket(false);
        assertEquals(RngStatus.DESYNCED, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_RESPAWN, mgr.getStatusDetailKey());
        assertTrue(mgr.getInternalState().isEmpty());
    }

    @Test
    void doesNotFalseDesyncWhileSolvingAndSupportsFallbackConsecutiveXpSeedSolve() {
        ShadowRngManager mgr = new ShadowRngManager();
        long s0 = 0xABCDEF012345L & LegacyLcg.MASK;
        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);

        // Enter SOLVING mode: random item packets must not desync
        mgr.setSolving(true);
        assertEquals(RngStatus.SOLVING, mgr.getStatus());
        mgr.onClientDropDispatched(90.0f, 0.0f, 0.0d, 64.62d, 0.0d);
        mgr.onItemEntitySpawnPacket(0.0d, 64.32d, 0.0d, 0.123d, -0.25d, -0.09d);
        assertEquals(RngStatus.SOLVING, mgr.getStatus());

        // Cancel solving restores prior status
        mgr.setSolving(false);
        assertEquals(RngStatus.SYNCED, mgr.getStatus());

        // Disconnect resets completely
        mgr.resetOnDisconnect();
        assertEquals(RngStatus.UNSYNCED, mgr.getStatus());
        assertTrue(mgr.getInternalState().isEmpty());
        assertNull(mgr.getKnownCurrentXpSeed());

        // Fallback consecutive clean enchant 48-bit recovery from UNSYNCED
        long s1 = 0x314159265358L & LegacyLcg.MASK;
        long s2 = LegacyLcg.stepForward(s1);
        int xpSeed1 = (int) (s1 >>> 16);
        int xpSeed2 = (int) (s2 >>> 16);

        mgr.onEnchantmentSeedDataSlot((short) xpSeed1);
        mgr.setKnownCurrentXpSeed(xpSeed1);
        mgr.onEnchantButtonClicked(0);
        mgr.onEnchantmentSeedDataSlot((short) xpSeed2);
        mgr.setKnownCurrentXpSeed(xpSeed2);

        assertEquals(RngStatus.SYNCED, mgr.getStatus());
        assertEquals(ShadowRngManager.DETAIL_SOLVED_XPSEED, mgr.getStatusDetailKey());
        assertEquals(OptionalLong.of(s2), mgr.getInternalState());
        assertEquals(xpSeed2, mgr.getKnownCurrentXpSeed());
    }

    @Test
    void notifiesEnchantConfirmedListenerExactlyOncePerEnchantAndSurvivesDisconnect() {
        ShadowRngManager mgr = new ShadowRngManager();
        List<Integer> received = new ArrayList<>();
        mgr.setEnchantConfirmedListener(received::add);

        // 0. Plain opening/tick lifting via setKnownCurrentXpSeed without an enchant must NEVER fire
        mgr.setKnownCurrentXpSeed(0x13579BDF);
        assertTrue(received.isEmpty());

        // 1. Synced enchant notifies exactly once on DataSlot #3, NOT duplicated on subsequent 32-bit lift confirmation
        long s0 = 0x112233445566L & LegacyLcg.MASK;
        long s1 = LegacyLcg.stepForward(s0);
        int expected1 = (int) (s1 >>> 16);

        mgr.setSyncedState(s0, ShadowRngManager.DETAIL_SOLVED_DROP);
        mgr.setKnownCurrentXpSeed(0x2468ACE0); // plain lift while synced (e.g. CURRENT_TABLE open) must NOT fire
        assertTrue(received.isEmpty());

        mgr.onEnchantButtonClicked(2);
        mgr.onEnchantmentSeedDataSlot((short) expected1);
        mgr.setKnownCurrentXpSeed(expected1);
        mgr.setKnownCurrentXpSeed(expected1);

        assertEquals(List.of(expected1), received);

        // 2. Listener persists across disconnect and fires once when unsynced enchant is lifted to 32-bit
        mgr.resetOnDisconnect();
        received.clear();
        int unsyncedNewSeed = 0x76543210;
        mgr.onEnchantButtonClicked(0);
        mgr.onEnchantmentSeedDataSlot((short) unsyncedNewSeed);
        assertTrue(received.isEmpty());
        mgr.setKnownCurrentXpSeed(unsyncedNewSeed);
        mgr.setKnownCurrentXpSeed(unsyncedNewSeed);

        assertEquals(List.of(unsyncedNewSeed), received);
    }
}
