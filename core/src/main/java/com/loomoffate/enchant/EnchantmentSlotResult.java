package com.loomoffate.enchant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Simulation result for one enchanting table slot (0, 1, or 2).
 */
public final class EnchantmentSlotResult {
    private final int slot;
    private final int levelCost;
    private final List<SimulatedEnchantment> enchantments;
    private final SimulatedEnchantment clue;

    public EnchantmentSlotResult(
        int slot,
        int levelCost,
        List<SimulatedEnchantment> enchantments,
        SimulatedEnchantment clue
    ) {
        this.slot = slot;
        this.levelCost = levelCost;
        this.enchantments = (enchantments == null || enchantments.isEmpty())
            ? Collections.<SimulatedEnchantment>emptyList()
            : Collections.unmodifiableList(new ArrayList<SimulatedEnchantment>(enchantments));
        this.clue = clue;
    }

    public int slot() {
        return slot;
    }

    public int levelCost() {
        return levelCost;
    }

    public List<SimulatedEnchantment> enchantments() {
        return enchantments;
    }

    public SimulatedEnchantment clue() {
        return clue;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof EnchantmentSlotResult)) {
            return false;
        }
        EnchantmentSlotResult that = (EnchantmentSlotResult) o;
        return slot == that.slot
            && levelCost == that.levelCost
            && enchantments.equals(that.enchantments)
            && Objects.equals(clue, that.clue);
    }

    @Override
    public int hashCode() {
        return Objects.hash(slot, levelCost, enchantments, clue);
    }
}
