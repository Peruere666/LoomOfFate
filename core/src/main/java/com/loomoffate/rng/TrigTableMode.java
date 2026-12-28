package com.loomoffate.rng;

/**
 * Lookup table convention used by {@code Mth.sin} / {@code MathHelper.sin} for item drop physics.
 */
public enum TrigTableMode {
    /** MC 26.4.1 {@code Mth.sin(double)} with +0.5 rounding and exact quadrant overrides. */
    MODERN_DOUBLE_ROUND,
    /** MC 1.21.11 {@code Mth.sin(double)} truncation without +0.5 rounding or quadrant overrides. */
    MODERN_DOUBLE_TRUNC,
    /** Classic MC 1.12.2 ~ 1.21.x {@code Mth.sin(float)} / {@code MathHelper.sin(float)} truncation table. */
    CLASSIC_FLOAT_TRUNC
}
