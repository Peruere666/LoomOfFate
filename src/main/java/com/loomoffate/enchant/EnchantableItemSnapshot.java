package com.loomoffate.enchant;

import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java immutable snapshot of an item placed into the enchanting table input slot.
 */
public record EnchantableItemSnapshot(
    String itemId,
    int enchantability,
    boolean isBook,
    Set<String> primaryEnchantmentIds
) {
    public EnchantableItemSnapshot {
        Objects.requireNonNull(itemId, "itemId");
        primaryEnchantmentIds = primaryEnchantmentIds == null ? Set.of() : Set.copyOf(primaryEnchantmentIds);
    }

    /**
     * Returns {@code true} iff the item has a positive {@code DataComponents.ENCHANTABLE} value
     * and can currently be enchanted on an enchanting table.
     */
    public boolean isEnchantable() {
        return enchantability > 0;
    }

    /**
     * Matches vanilla {@code EnchantmentHelper.getAvailableEnchantmentResults} predicate:
     * {@code ench.isPrimaryItem(stack) || stack.is(Items.BOOK)}.
     */
    public boolean acceptsEnchantment(String enchantmentId) {
        return isBook || primaryEnchantmentIds.contains(enchantmentId);
    }
}
