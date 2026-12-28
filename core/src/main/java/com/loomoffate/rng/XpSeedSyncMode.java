package com.loomoffate.rng;

/**
 * How the server transmits {@code Player.enchantmentSeed} ({@code xpSeed}) via container data slots.
 */
public enum XpSeedSyncMode {
    /** MC 1.14+ sends raw {@code (short) xpSeed} (exact lower 16 bits). */
    LOW_16_BITS,
    /** MC 1.12.2 masks {@code xpSeed & 0xFFFFFFF0} before truncating to {@code short}. */
    MASKED_LOW_4_ZERO
}
