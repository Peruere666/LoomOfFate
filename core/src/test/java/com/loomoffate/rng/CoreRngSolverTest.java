package com.loomoffate.rng;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreRngSolverTest {

    @Test
    void legacyLcgMatchesJavaUtilRandomAndJumpParams() {
        long seed = 0x123456789ABCL;
        Random javaRng = new Random(seed);
        LegacyLcg lcg = LegacyLcg.fromSetSeed(seed);
        for (int i = 0; i < 50; i++) {
            assertEquals(javaRng.nextInt(), lcg.nextInt());
            assertEquals(javaRng.nextFloat(), lcg.nextFloat());
            assertEquals(javaRng.nextInt(13), lcg.nextInt(13));
            assertEquals(javaRng.nextInt(1), lcg.nextInt(1));
        }

        long s = 0xCAFEBABE1234L & LegacyLcg.MASK;
        long jumped = LegacyLcg.advance(s, 37);
        long cur = s;
        for (int i = 0; i < 37; i++) {
            cur = LegacyLcg.stepForward(cur);
        }
        assertEquals(cur, jumped);
        assertEquals(s, LegacyLcg.advance(jumped, -37));
    }

    @Test
    void lpVec3ThreeDropSolverRecoversUniqueSeed() {
        Random rng = new Random(20261228L);
        int unique = 0;
        for (int trial = 0; trial < 200; trial++) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            List<DropObservation> obs = new ArrayList<DropObservation>();
            long s = s0;
            for (int d = 0; d < 3; d++) {
                double[] v = VanillaDropPhysics.simulateDropVelocity(s, 90.0f, 0.0f, TrigTableMode.MODERN_DOUBLE_ROUND);
                long[] q = LpVec3Codec.quantizeUnitScale(v[0], v[1], v[2]);
                double[] dec = LpVec3Codec.decode(1L, q[0], q[1], q[2]);
                obs.add(DropObservation.fromDecodedVelocity(
                    dec[0], dec[1], dec[2], 90.0f, 0.0f,
                    VelocityEncoding.LP_VEC3, TrigTableMode.MODERN_DOUBLE_ROUND
                ));
                s = LegacyLcg.advance(s, 4);
            }
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            if (result.status() == SeedSolveResult.Status.UNIQUE) {
                assertEquals(s0, result.internalStateBeforeFirst());
                assertEquals(s, result.internalStateAfterLastDrop());
                unique++;
            }
        }
        assertTrue(unique >= 198, "Expected >=198/200 unique LpVec3 solves, got " + unique);
    }

    @Test
    void modernDoubleTruncMatches12111BytecodeAndSolvesUniqueSeed() {
        double scale = 10430.378350470453d;
        float degToRad = 0.017453292f;
        float[] testAngles = { 0.0f, 90.0f, -90.0f, -179.0f, -45.5f, 33.25f, 137.75f };
        for (float deg : testAngles) {
            double rad = (double) (deg * degToRad);
            int expectedSinIdx = (int) ((long) (rad * scale) & 65535L);
            int expectedCosIdx = (int) ((long) (rad * scale + 16384.0d) & 65535L);
            assertEquals(
                (float) Math.sin((double) expectedSinIdx / scale),
                VanillaDropPhysics.mthSin(rad, TrigTableMode.MODERN_DOUBLE_TRUNC)
            );
            assertEquals(
                (float) Math.sin((double) expectedCosIdx / scale),
                VanillaDropPhysics.mthCos(rad, TrigTableMode.MODERN_DOUBLE_TRUNC)
            );
        }

        Random rng = new Random(121112026L);
        int unique = 0;
        for (int trial = 0; trial < 200; trial++) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            List<DropObservation> obs = new ArrayList<DropObservation>();
            long s = s0;
            for (int d = 0; d < 3; d++) {
                double[] v = VanillaDropPhysics.simulateDropVelocity(s, 90.0f, -179.0f, TrigTableMode.MODERN_DOUBLE_TRUNC);
                long[] q = LpVec3Codec.quantizeUnitScale(v[0], v[1], v[2]);
                double[] dec = LpVec3Codec.decode(1L, q[0], q[1], q[2]);
                obs.add(DropObservation.fromDecodedVelocity(
                    dec[0], dec[1], dec[2], 90.0f, -179.0f,
                    VelocityEncoding.LP_VEC3, TrigTableMode.MODERN_DOUBLE_TRUNC
                ));
                s = LegacyLcg.advance(s, 4);
            }
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            if (result.status() == SeedSolveResult.Status.UNIQUE) {
                assertEquals(s0, result.internalStateBeforeFirst());
                assertEquals(s, result.internalStateAfterLastDrop());
                unique++;
            }
        }
        assertTrue(unique >= 198, "Expected >=198/200 unique MODERN_DOUBLE_TRUNC LpVec3 solves, got " + unique);
    }

    @Test
    void short8000FourDropSolverRecoversUniqueSeed() {
        Random rng = new Random(1122026L);
        int unique = 0;
        for (int trial = 0; trial < 200; trial++) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            List<DropObservation> obs = new ArrayList<DropObservation>();
            long s = s0;
            for (int d = 0; d < 4; d++) {
                double[] v = VanillaDropPhysics.simulateDropVelocity(s, 90.0f, 0.0f, TrigTableMode.CLASSIC_FLOAT_TRUNC);
                int qx = ShortVelocityCodec.packAxis(v[0]);
                int qy = ShortVelocityCodec.packAxis(v[1]);
                int qz = ShortVelocityCodec.packAxis(v[2]);
                obs.add(DropObservation.fromRawShortAxes(
                    qx, qy, qz, 90.0f, 0.0f, TrigTableMode.CLASSIC_FLOAT_TRUNC
                ));
                s = LegacyLcg.advance(s, 4);
            }
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            if (result.status() == SeedSolveResult.Status.UNIQUE) {
                assertEquals(s0, result.internalStateBeforeFirst());
                assertEquals(s, result.internalStateAfterLastDrop());
                unique++;
            }
        }
        assertTrue(unique >= 195, "Expected >=195/200 unique SHORT_8000 4-drop solves, got " + unique);
    }

    @Test
    void xpSeedSolverHandlesLow16AndMaskedLow4AndConsecutive() {
        int trueSeed = 0x5A3C91E7;
        List<Integer> low16 = XpSeedSolver.liftShortXpSeed(
            (short) trueSeed, new int[]{7, 15, 30}, null, null, c -> c == trueSeed
        );
        assertEquals(1, low16.size());
        assertEquals(trueSeed, low16.get(0).intValue());

        List<Integer> maskedInt = XpSeedSolver.liftMaskedLow4IntXpSeed(
            trueSeed & 0xFFFFFFF0, new int[]{7, 15, 30}, c -> c == trueSeed
        );
        assertEquals(1, maskedInt.size());
        assertEquals(trueSeed, maskedInt.get(0).intValue());

        long s1 = 0x0123456789ABL & LegacyLcg.MASK;
        long s2 = LegacyLcg.stepForward(s1);
        List<Long> solved = XpSeedSolver.solveFromConsecutiveXpSeeds((int) (s1 >>> 16), (int) (s2 >>> 16), 1);
        assertTrue(solved.contains(Long.valueOf(s2)));
    }

    @Test
    void shadowRngManagerTracksBothEncodingsAndMaskedXpSeed() {
        long s0 = 0x77771234ABCDL & LegacyLcg.MASK;
        ShadowRngManager legacyMgr = new ShadowRngManager(
            VelocityEncoding.SHORT_8000, TrigTableMode.CLASSIC_FLOAT_TRUNC, XpSeedSyncMode.MASKED_LOW_4_ZERO
        );
        legacyMgr.setSyncedState(s0, "test");
        legacyMgr.onClientDropDispatched(90.0f, 0.0f, 0.0d, 65.62d, 0.0d);
        double[] v = VanillaDropPhysics.simulateDropVelocity(s0, 90.0f, 0.0f, TrigTableMode.CLASSIC_FLOAT_TRUNC);
        legacyMgr.onItemEntitySpawnPacket(0.0d, 65.32d, 0.0d, v[0], v[1], v[2]);
        assertEquals(RngStatus.SYNCED, legacyMgr.getStatus());
        long afterDrop = LegacyLcg.advance(s0, 4);
        assertEquals(afterDrop, legacyMgr.getInternalState().getAsLong());

        long afterEnchant = LegacyLcg.stepForward(afterDrop);
        int expectedXpSeed = (int) (afterEnchant >>> 16);
        assertTrue(legacyMgr.shortXpSeedMatches(expectedXpSeed, (short) (expectedXpSeed & 0xFFFFFFF0)));
        legacyMgr.onEnchantButtonClicked(0);
        legacyMgr.onEnchantmentSeedDataSlot((short) (expectedXpSeed & 0xFFFFFFF0));
        assertEquals(RngStatus.SYNCED, legacyMgr.getStatus());
        assertEquals(afterEnchant, legacyMgr.getInternalState().getAsLong());
    }
}
