package com.loomoffate.enchant;

import java.util.Objects;

/**
 * Full 3-slot simulation result for a given 32-bit {@code xpSeed} and bookshelf count.
 */
public record TableSimulationResult(
    int xpSeed,
    int bookshelfCount,
    EnchantmentSlotResult[] slots
) {
    public TableSimulationResult {
        Objects.requireNonNull(slots, "slots");
        if (slots.length != 3) {
            throw new IllegalArgumentException("Enchanting table must have exactly 3 slots, got " + slots.length);
        }
    }

    /**
     * Checks whether this simulated table matches observed {@code EnchantmentMenu} DataSlot values.
     */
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
