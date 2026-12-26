package com.loomoffate.rng;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntPredicate;

/**
 * Pure-Java {@code xpSeed} recovery utilities:
 * <ol>
 *   <li>Lifts the 16-bit truncated {@code DataSlot #3} ({@code short}) to full 32-bit {@code xpSeed}
 *       using caller-supplied table cost/clue verification (keeping {@code rng} free of {@code enchant} dependencies).</li>
 *   <li>Fallback 48-bit player LCG solver from two consecutive confirmed 32-bit {@code xpSeed} values.</li>
 * </ol>
 */
public final class XpSeedSolver {
    private XpSeedSolver() {
    }

    /**
     * Enumerates all 65,536 possible upper-16-bit prefixes for {@code truncatedXpSeed} and returns every
     * full 32-bit candidate accepted by {@code costAndClueVerifier}.
     */
    public static List<Integer> liftShortXpSeed(
        short truncatedXpSeed,
        int[] observedCosts,
        int[] observedClueIndices,
        int[] observedClueLevels,
        IntPredicate costAndClueVerifier
    ) {
        Objects.requireNonNull(costAndClueVerifier, "costAndClueVerifier");
        if (observedCosts != null && observedCosts.length >= 3) {
            if (observedCosts[0] <= 0 && observedCosts[1] <= 0 && observedCosts[2] <= 0) {
                return List.of();
            }
        }
        int low16 = truncatedXpSeed & 0xFFFF;
        List<Integer> matches = new ArrayList<>(4);
        for (int hi = 0; hi < 65536; hi++) {
            int candidate = (hi << 16) | low16;
            if (costAndClueVerifier.test(candidate)) {
                matches.add(candidate);
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Fallback 48-bit solver: given two full 32-bit {@code xpSeed} values separated by {@code stepDelta}
     * LCG steps ({@code stepDelta == 1} for back-to-back enchants without intervening RNG draws),
     * returns all matching 48-bit internal LCG states immediately after producing {@code xpSeed2}.
     */
    public static List<Long> solveFromConsecutiveXpSeeds(int xpSeed1, int xpSeed2, int stepDelta) {
        if (stepDelta <= 0) {
            throw new IllegalArgumentException("stepDelta must be positive: " + stepDelta);
        }
        long[] jump = LegacyLcg.jumpParams(stepDelta);
        long mult = jump[0];
        long add = jump[1];
        long high32 = Integer.toUnsignedLong(xpSeed1) << 16;

        List<Long> matches = new ArrayList<>(2);
        for (int low16 = 0; low16 < 65536; low16++) {
            long s1 = high32 | (long) low16;
            long s2 = (s1 * mult + add) & LegacyLcg.MASK;
            if ((int) (s2 >>> 16) == xpSeed2) {
                matches.add(s2);
            }
        }
        return List.copyOf(matches);
    }
}
