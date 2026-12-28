package com.loomoffate.rng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.IntPredicate;

/**
 * Pure-Java {@code xpSeed} recovery utilities:
 * <ol>
 *   <li>Lifts 16-bit truncated {@code DataSlot #3} ({@code short}) to full 32-bit {@code xpSeed} (MC 1.14+).</li>
 *   <li>Lifts masked 1.12.2 {@code (short)(xpSeed & 0xFFFFFFF0)} (enumerating high 16 bits and low 4 bits).</li>
 *   <li>Fallback 48-bit player LCG solver from two consecutive confirmed 32-bit {@code xpSeed} values.</li>
 * </ol>
 */
public final class XpSeedSolver {
    private XpSeedSolver() {
    }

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
                return Collections.emptyList();
            }
        }
        int low16 = truncatedXpSeed & 0xFFFF;
        List<Integer> matches = new ArrayList<Integer>(4);
        for (int hi = 0; hi < 65536; hi++) {
            int candidate = (hi << 16) | low16;
            if (costAndClueVerifier.test(candidate)) {
                matches.add(Integer.valueOf(candidate));
            }
        }
        return Collections.unmodifiableList(matches);
    }

    /**
     * Lifts a 1.12.2 {@code (short)(xpSeed & 0xFFFFFFF0)} value (or exact {@code int & 0xFFFFFFF0})
     * across both the missing upper 16 bits and lower 4 bits.
     */
    public static List<Integer> liftMaskedLow4XpSeed(
        short maskedShortXpSeed,
        int[] observedCosts,
        IntPredicate costAndClueVerifier
    ) {
        Objects.requireNonNull(costAndClueVerifier, "costAndClueVerifier");
        if (observedCosts != null && observedCosts.length >= 3) {
            if (observedCosts[0] <= 0 && observedCosts[1] <= 0 && observedCosts[2] <= 0) {
                return Collections.emptyList();
            }
        }
        int mid12 = maskedShortXpSeed & 0xFFF0;
        List<Integer> matches = new ArrayList<Integer>(8);
        for (int hi = 0; hi < 65536; hi++) {
            int prefix = (hi << 16) | mid12;
            for (int lo = 0; lo < 16; lo++) {
                int candidate = prefix | lo;
                if (costAndClueVerifier.test(candidate)) {
                    matches.add(Integer.valueOf(candidate));
                }
            }
        }
        return Collections.unmodifiableList(matches);
    }

    /**
     * Lifts a full-width 1.12.2 {@code xpSeed & 0xFFFFFFF0} value (when the packet was not short-truncated).
     */
    public static List<Integer> liftMaskedLow4IntXpSeed(
        int maskedIntXpSeed,
        int[] observedCosts,
        IntPredicate costAndClueVerifier
    ) {
        Objects.requireNonNull(costAndClueVerifier, "costAndClueVerifier");
        if (observedCosts != null && observedCosts.length >= 3) {
            if (observedCosts[0] <= 0 && observedCosts[1] <= 0 && observedCosts[2] <= 0) {
                return Collections.emptyList();
            }
        }
        int base = maskedIntXpSeed & 0xFFFFFFF0;
        List<Integer> matches = new ArrayList<Integer>(4);
        for (int lo = 0; lo < 16; lo++) {
            int candidate = base | lo;
            if (costAndClueVerifier.test(candidate)) {
                matches.add(Integer.valueOf(candidate));
            }
        }
        return Collections.unmodifiableList(matches);
    }

    public static List<Long> solveFromConsecutiveXpSeeds(int xpSeed1, int xpSeed2, int stepDelta) {
        if (stepDelta <= 0) {
            throw new IllegalArgumentException("stepDelta must be positive: " + stepDelta);
        }
        long[] jump = LegacyLcg.jumpParams(stepDelta);
        long mult = jump[0];
        long add = jump[1];
        long high32 = Integer.toUnsignedLong(xpSeed1) << 16;

        List<Long> matches = new ArrayList<Long>(2);
        for (int low16 = 0; low16 < 65536; low16++) {
            long s1 = high32 | (long) low16;
            long s2 = (s1 * mult + add) & LegacyLcg.MASK;
            if ((int) (s2 >>> 16) == xpSeed2) {
                matches.add(Long.valueOf(s2));
            }
        }
        return Collections.unmodifiableList(matches);
    }
}
