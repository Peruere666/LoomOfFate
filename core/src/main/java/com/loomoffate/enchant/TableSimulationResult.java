package com.loomoffate.enchant;

import java.util.Objects;

/**
 * Full 3-slot simulation result for a given 32-bit {@code xpSeed} and bookshelf count.
 */
public final class TableSimulationResult {
    private final int xpSeed;
    private final int bookshelfCount;
    private final EnchantmentSlotResult[] slots;

    public TableSimulationResult(int xpSeed, int bookshelfCount, EnchantmentSlotResult[] slots) {
        Objects.requireNonNull(slots, "slots");
        if (slots.length != 3) {
            throw new IllegalArgumentException("Enchanting table must have exactly 3 slots, got " + slots.length);
        }
        this.xpSeed = xpSeed;
        this.bookshelfCount = bookshelfCount;
        this.slots = slots;
    }

    public int xpSeed() {
        return xpSeed;
    }

    public int bookshelfCount() {
        return bookshelfCount;
    }

    public EnchantmentSlotResult[] slots() {
        return slots;
    }

    public boolean matchesObserved(int[] observedCosts, int[] observedClueIds, int[] observedClueLevels) {
        if (observedCosts == null || observedClueIds == null || observedClueLevels == null
            || observedCosts.length != 3 || observedClueIds.length != 3 || observedClueLevels.length != 3) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            EnchantmentSlotResult slot = slots[i];
            if (slot.levelCost() != observedCosts[i]) {
                return false;
            }
            if (slot.clueRegistryId() != observedClueIds[i]) {
                return false;
            }
            if (slot.clueLevel() != observedClueLevels[i]) {
                return false;
            }
        }
        return true;
    }
}
