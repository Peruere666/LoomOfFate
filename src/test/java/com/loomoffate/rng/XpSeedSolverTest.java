package com.loomoffate.rng;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XpSeedSolverTest {

    /**
     * Minimal faithful 3-slot cost + synthetic clue generator using LegacyLcg to test 16->32 lifting
     * without introducing any dependency on {@code com.loomoffate.enchant}.
     */
    private static int[] syntheticCostsAndClues(int xpSeed, int bookshelves) {
        LegacyLcg lcg = LegacyLcg.fromSetSeed(xpSeed);
        int[] out = new int[6]; // [cost0..2, clue0..2]
        for (int slot = 0; slot < 3; slot++) {
            int base = lcg.nextInt(8) + 1 + (bookshelves >> 1) + lcg.nextInt(bookshelves + 1);
            int cost = (slot == 0) ? Math.max(base / 3, 1)
                : (slot == 1) ? (base * 2 / 3 + 1)
                : Math.max(base, bookshelves * 2);
            out[slot] = (cost < slot + 1) ? 0 : cost;
        }
        for (int slot = 0; slot < 3; slot++) {
            LegacyLcg slotLcg = LegacyLcg.fromSetSeed(xpSeed + slot);
            out[3 + slot] = slotLcg.nextInt(1000);
        }
        return out;
    }

    @Test
    void lifts16BitShortXpSeedToExact32BitWithin20Ms() {
        int[] trueSeeds = { 0x1234ABCD, -0x56789ABC, 0xFFFF0000, 0x7FFFFFFF, 0x00008001 };

        for (int trueXpSeed : trueSeeds) {
            int[] obs = syntheticCostsAndClues(trueXpSeed, 15);
            int[] costs = { obs[0], obs[1], obs[2] };
            int[] clueIds = { obs[3], obs[4], obs[5] };
            int[] clueLvls = { 1, 2, 3 };
            short truncated = (short) trueXpSeed;

            long t0 = System.nanoTime();
            List<Integer> lifted = XpSeedSolver.liftShortXpSeed(
                truncated,
                costs,
                clueIds,
                clueLvls,
                cand -> {
                    int[] sim = syntheticCostsAndClues(cand, 15);
                    return sim[0] == obs[0] && sim[1] == obs[1] && sim[2] == obs[2]
                        && sim[3] == obs[3] && sim[4] == obs[4] && sim[5] == obs[5];
                }
            );
            double elapsedMs = (System.nanoTime() - t0) / 1_000_000.0d;

            assertEquals(List.of(trueXpSeed), lifted);
            assertTrue(elapsedMs < 20.0d, "Lifting took too long: " + elapsedMs + " ms");
        }
    }

    @Test
    void emptyObservedCostsReturnEmptyImmediately() {
        List<Integer> res = XpSeedSolver.liftShortXpSeed(
            (short) 0x1234,
            new int[] { 0, 0, 0 },
            new int[] { -1, -1, -1 },
            new int[] { -1, -1, -1 },
            cand -> true
        );
        assertTrue(res.isEmpty());
    }

    @Test
    void solves48BitStateFromConsecutiveXpSeedsForStepDelta1And5And13() {
        Random rng = new Random(20260401L);
        int[] deltas = { 1, 5, 13 };

        for (int delta : deltas) {
            for (int i = 0; i < 20; i++) {
                long s1 = rng.nextLong() & LegacyLcg.MASK;
                long s2 = LegacyLcg.advance(s1, delta);
                int xpSeed1 = (int) (s1 >>> 16);
                int xpSeed2 = (int) (s2 >>> 16);

                long t0 = System.nanoTime();
                List<Long> solved = XpSeedSolver.solveFromConsecutiveXpSeeds(xpSeed1, xpSeed2, delta);
                double elapsedMs = (System.nanoTime() - t0) / 1_000_000.0d;

                assertTrue(solved.contains(s2), "Expected state s2 missing from candidates");
                assertEquals(1, solved.size());
                assertTrue(elapsedMs < 5.0d, "Consecutive xpSeed solve took too long: " + elapsedMs + " ms");
            }
        }

        assertThrows(IllegalArgumentException.class, () -> XpSeedSolver.solveFromConsecutiveXpSeeds(1, 2, 0));
        assertThrows(IllegalArgumentException.class, () -> XpSeedSolver.solveFromConsecutiveXpSeeds(1, 2, -1));
    }
}
