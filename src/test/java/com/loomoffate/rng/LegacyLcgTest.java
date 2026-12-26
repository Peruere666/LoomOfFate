package com.loomoffate.rng;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LegacyLcgTest {

    @Test
    void matchesJavaRandomAndVanillaLegacyRandomSourceBitForBit() {
        long[] seeds = { 0L, 1L, -1L, 42L, 0x123456789ABCL, Long.MIN_VALUE, Long.MAX_VALUE, 20260401L };
        int[] bounds = { 1, 2, 3, 4, 5, 7, 8, 13, 16, 50, 128, 999, 1024, 100_000 };

        for (long seed : seeds) {
            LegacyLcg lcg = LegacyLcg.fromSetSeed(seed);
            Random javaRand = new Random(seed);
            LegacyRandomSource vanilla = new LegacyRandomSource(seed);

            for (int i = 0; i < 64; i++) {
                long s = seed + i;
                lcg.setSeed(s);
                javaRand.setSeed(s);
                vanilla.setSeed(s);

                assertEquals(vanilla.nextInt(), lcg.nextInt());
                assertEquals(javaRand.nextInt(), LegacyLcg.fromSetSeed(s).nextInt());

                float fVanilla = vanilla.nextFloat();
                assertEquals(fVanilla, javaRand.nextFloat());
                assertEquals(fVanilla, lcg.nextFloat());

                double dVanilla = vanilla.nextDouble();
                assertEquals(dVanilla, javaRand.nextDouble());
                assertEquals(dVanilla, lcg.nextDouble());

                long lVanilla = vanilla.nextLong();
                assertEquals(lVanilla, javaRand.nextLong());
                assertEquals(lVanilla, lcg.nextLong());

                boolean bVanilla = vanilla.nextBoolean();
                assertEquals(bVanilla, javaRand.nextBoolean());
                assertEquals(bVanilla, lcg.nextBoolean());

                for (int bound : bounds) {
                    int vVal = vanilla.nextInt(bound);
                    assertEquals(vVal, javaRand.nextInt(bound));
                    assertEquals(vVal, lcg.nextInt(bound));
                }
            }
        }
    }

    @Test
    void nextIntBoundOneConsumesExactlyOneStepLikeVanilla26_4_1() {
        long seed = 987654321L;
        LegacyLcg lcg = LegacyLcg.fromSetSeed(seed);
        LegacyRandomSource vanilla = new LegacyRandomSource(seed);

        long stateBefore = lcg.getInternalState();
        int valLcg = lcg.nextInt(1);
        int valVanilla = vanilla.nextInt(1);

        assertEquals(0, valLcg);
        assertEquals(0, valVanilla);
        assertEquals(LegacyLcg.stepForward(stateBefore), lcg.getInternalState());
        assertNotEquals(stateBefore, lcg.getInternalState());

        // Subsequent outputs remain locked in step with vanilla LegacyRandomSource
        for (int i = 0; i < 20; i++) {
            assertEquals(vanilla.nextInt(), lcg.nextInt());
        }
    }

    @Test
    void nonPowerOfTwoRejectionSamplingEdgeMatchesVanilla() {
        // Test bound with high rejection probability (slightly over 2^30)
        int hardBound = (1 << 30) + 7;
        LegacyLcg lcg = LegacyLcg.fromSetSeed(0xCAFEBABEL);
        LegacyRandomSource vanilla = new LegacyRandomSource(0xCAFEBABEL);
        for (int i = 0; i < 500; i++) {
            assertEquals(vanilla.nextInt(hardBound), lcg.nextInt(hardBound));
        }
        assertEquals(vanilla.nextInt(), lcg.nextInt());
    }

    @Test
    void stepForwardBackwardAndLargeAdvanceAreConsistentAndInvertible() {
        long s0 = 0xABCDEF123456L & LegacyLcg.MASK;
        long forward1 = LegacyLcg.stepForward(s0);
        assertEquals(s0, LegacyLcg.stepBackward(forward1));

        // Verify small step-by-step equivalence for positive and negative jumps
        long cur = s0;
        for (int k = 0; k <= 200; k++) {
            assertEquals(cur, LegacyLcg.advance(s0, k));
            assertEquals(s0, LegacyLcg.advance(cur, -k));
            cur = LegacyLcg.stepForward(cur);
        }

        // Verify large jump (10^9) forward and backward cancel out
        long largeSteps = 1_000_000_000L;
        long jumped = LegacyLcg.advance(s0, largeSteps);
        assertEquals(s0, LegacyLcg.advance(jumped, -largeSteps));

        // Verify split jump: advance(a + b) == advance(advance(a), b)
        long part1 = LegacyLcg.advance(s0, 345_678_901L);
        long part2 = LegacyLcg.advance(part1, largeSteps - 345_678_901L);
        assertEquals(jumped, part2);
    }

    @Test
    void modInverseAndInvalidArguments() {
        assertEquals(1L, (LegacyLcg.MULTIPLIER * LegacyLcg.MULTIPLIER_INV) & LegacyLcg.MASK);

        Random r = new Random(12345L);
        for (int i = 0; i < 500; i++) {
            long odd = (r.nextLong() & LegacyLcg.MASK) | 1L;
            long inv = LegacyLcg.modInverse2_48(odd);
            assertEquals(1L, (odd * inv) & LegacyLcg.MASK);
        }

        assertThrows(IllegalArgumentException.class, () -> LegacyLcg.modInverse2_48(0L));
        assertThrows(IllegalArgumentException.class, () -> LegacyLcg.modInverse2_48(246L));

        LegacyLcg lcg = new LegacyLcg(0L);
        assertThrows(IllegalArgumentException.class, () -> lcg.nextInt(0));
        assertThrows(IllegalArgumentException.class, () -> lcg.nextInt(-1));
    }
}
