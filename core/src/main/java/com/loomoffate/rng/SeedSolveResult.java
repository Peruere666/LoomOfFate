package com.loomoffate.rng;

import java.util.Arrays;
import java.util.Objects;

/**
 * Result of attempting to recover the 48-bit player LCG internal state from drop velocities.
 */
public final class SeedSolveResult {
    public enum Status {
        UNIQUE,
        MULTIPLE,
        NO_SOLUTION
    }

    private final Status status;
    private final long internalStateAfterLastDrop;
    private final long internalStateBeforeFirst;
    private final int candidateCount;
    private final int[] matchedStepOffsets;
    private final long elapsedNanos;

    public SeedSolveResult(
        Status status,
        long internalStateAfterLastDrop,
        long internalStateBeforeFirst,
        int candidateCount,
        int[] matchedStepOffsets,
        long elapsedNanos
    ) {
        this.status = status;
        this.internalStateAfterLastDrop = internalStateAfterLastDrop;
        this.internalStateBeforeFirst = internalStateBeforeFirst;
        this.candidateCount = candidateCount;
        this.matchedStepOffsets = (matchedStepOffsets == null) ? new int[0] : matchedStepOffsets.clone();
        this.elapsedNanos = elapsedNanos;
    }

    public Status status() {
        return status;
    }

    public long internalStateAfterLastDrop() {
        return internalStateAfterLastDrop;
    }

    public long internalStateBeforeFirst() {
        return internalStateBeforeFirst;
    }

    public int candidateCount() {
        return candidateCount;
    }

    public int[] matchedStepOffsets() {
        return matchedStepOffsets.clone();
    }

    public long elapsedNanos() {
        return elapsedNanos;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SeedSolveResult)) {
            return false;
        }
        SeedSolveResult that = (SeedSolveResult) o;
        return internalStateAfterLastDrop == that.internalStateAfterLastDrop
            && internalStateBeforeFirst == that.internalStateBeforeFirst
            && candidateCount == that.candidateCount
            && elapsedNanos == that.elapsedNanos
            && status == that.status
            && Arrays.equals(matchedStepOffsets, that.matchedStepOffsets);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(status, internalStateAfterLastDrop, internalStateBeforeFirst, candidateCount, elapsedNanos);
        return 31 * result + Arrays.hashCode(matchedStepOffsets);
    }
}
