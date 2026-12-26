package com.loomoffate.enchant;

import java.util.List;

/**
 * Simulation result for one enchanting table slot (0, 1, or 2).
 */
public record EnchantmentSlotResult(
    int slot,
    int levelCost,
    List<SimulatedEnchantment> enchantments,
    SimulatedEnchantment clue
) {
    public EnchantmentSlotResult {
        enchantments = enchantments == null ? List.of() : List.copyOf(enchantments);
    }

    public boolean isAvailable() {
        return levelCost > 0 && !enchantments.isEmpty();
    }

    public int clueRegistryId() {
        return clue != null ? clue.enchantment().registryId() : -1;
    }

    public int clueLevel() {
        return clue != null ? clue.level() : -1;
    }
}
