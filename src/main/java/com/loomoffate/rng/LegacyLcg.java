package com.loomoffate.rng;

/**
 * Pure-Java 48-bit LCG matching Minecraft 26.4.1 {@code LegacyRandomSource} and {@code BitRandomSource}
 * bit-for-bit, with O(log |k|) forward/backward jump support.
 */
public final class LegacyLcg {
    public static final long MULTIPLIER = 25214903917L;
    public static final long INCREMENT = 11L;
    public static final long MASK = (1L << 48) - 1L;
    public static final long MULTIPLIER_INV = 246154705703781L;

    private static final float FLOAT_MULTIPLIER = 5.9604645E-8f;
    private static final double DOUBLE_MULTIPLIER = 1.1102230246251565E-16d;
    private static final long BACKWARD_ADD = ((-INCREMENT) * MULTIPLIER_INV) & MASK;

    private long state;

    public LegacyLcg(long initialInternalState) {
        this.state = initialInternalState & MASK;
    }

    public static LegacyLcg fromSetSeed(long seed) {
        return new LegacyLcg((seed ^ MULTIPLIER) & MASK);
    }

    public long getInternalState() {
        return this.state;
    }

    public void setInternalState(long state) {
        this.state = state & MASK;
    }

    public void setSeed(long seed) {
        this.state = (seed ^ MULTIPLIER) & MASK;
    }

    public int next(int bits) {
        this.state = (this.state * MULTIPLIER + INCREMENT) & MASK;
        return (int) (this.state >>> (48 - bits));
    }

    public int nextInt() {
        return next(32);
    }

    /**
     * Exact match for MC 26.4.1 {@code BitRandomSource.nextInt(int)}:
     * powers of two (including {@code bound == 1}) always consume 1 {@code next(31)} step.
     */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("Bound must be positive");
        }
        if ((bound & (bound - 1)) == 0) {
            return (int) (((long) bound * (long) next(31)) >> 31);
        }
        int bits;
        int val;
        do {
            bits = next(31);
            val = bits % bound;
        } while (bits - val + (bound - 1) < 0);
        return val;
    }

    public float nextFloat() {
        return (float) next(24) * FLOAT_MULTIPLIER;
    }

    public double nextDouble() {
        long high = (long) next(26) << 27;
        long low = (long) next(27);
        return (double) (high + low) * DOUBLE_MULTIPLIER;
    }

    public long nextLong() {
        long high = (long) next(32) << 32;
        long low = (long) next(32);
        return high + low;
    }

    public boolean nextBoolean() {
        return next(1) != 0;
    }

    public LegacyLcg copy() {
        return new LegacyLcg(this.state);
    }

    public static long stepForward(long state) {
        return (state * MULTIPLIER + INCREMENT) & MASK;
    }

    public static long stepBackward(long state) {
        return ((state - INCREMENT) * MULTIPLIER_INV) & MASK;
    }

    /**
     * Advances (or rewinds for negative {@code steps}) an internal 48-bit state in O(log |steps|).
     */
    public static long advance(long state, long steps) {
        long masked = state & MASK;
        if (steps == 0L) {
            return masked;
        }
        if (steps == 1L) {
            return stepForward(masked);
        }
        if (steps == -1L) {
            return stepBackward(masked);
        }
        long[] params = jumpParams(steps);
        return (masked * params[0] + params[1]) & MASK;
    }

    /**
     * Computes affine jump parameters {@code {A_k, C_k}} mod 2^48 such that
     * {@code s_{t+k} = (A_k * s_t + C_k) & MASK}. Supports positive, zero, and negative steps.
     */
    public static long[] jumpParams(long steps) {
        long accMult = 1L;
        long accAdd = 0L;
        long curMult = (steps >= 0L) ? MULTIPLIER : MULTIPLIER_INV;
        long curAdd = (steps >= 0L) ? INCREMENT : BACKWARD_ADD;
        long rem = (steps >= 0L) ? steps : -steps;

        while (rem != 0L) {
            if ((rem & 1L) != 0L) {
                accMult = (accMult * curMult) & MASK;
                accAdd = (accAdd * curMult + curAdd) & MASK;
            }
            curAdd = (curAdd * curMult + curAdd) & MASK;
            curMult = (curMult * curMult) & MASK;
            rem >>>= 1;
        }
        return new long[] { accMult, accAdd };
    }

    /**
     * Computes the multiplicative inverse of an odd integer modulo 2^48 via Newton iteration.
     */
    public static long modInverse2_48(long oddValue) {
        if ((oddValue & 1L) == 0L) {
            throw new IllegalArgumentException("Modular inverse mod 2^48 requires an odd value: " + oddValue);
        }
        long inv = 1L;
        for (int i = 0; i < 6; i++) {
            inv = (inv * (2L - oddValue * inv)) & MASK;
        }
        return inv;
    }
}
