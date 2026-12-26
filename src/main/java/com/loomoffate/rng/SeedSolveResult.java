package com.loomoffate.rng;

/**
 * Result of attempting to recover the 48-bit player LCG internal state from drop velocities.
 */
public record SeedSolveResult(
    Status status,
    long internalStateAfterLastDrop,
    long internalStateBeforeFirst,
    int candidateCount,
    int[] matchedStepOffsets,
    long elapsedNanos
) {
    public enum Status {
        UNIQUE,
        MULTIPLE,
        NO_SOLUTION
    }

    public SeedSolveResult {
        matchedStepOffsets = (matchedStepOffsets == null) ? new int[0] : matchedStepOffsets.clone();
    }

    @Override
    public int[] matchedStepOffsets() {
        return matchedStepOffsets.clone();
    }
}
