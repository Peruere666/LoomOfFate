package com.loomoffate.enchant;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java immutable snapshot of an item placed into the enchanting table input slot.
 */
public final class EnchantableItemSnapshot {
    private final String itemId;
    private final int enchantability;
    private final boolean isBook;
    private final Set<String> primaryEnchantmentIds;

    public EnchantableItemSnapshot(
        String itemId,
        int enchantability,
        boolean isBook,
        Set<String> primaryEnchantmentIds
    ) {
        this.itemId = Objects.requireNonNull(itemId, "itemId");
        this.enchantability = enchantability;
        this.isBook = isBook;
        this.primaryEnchantmentIds = (primaryEnchantmentIds == null || primaryEnchantmentIds.isEmpty())
            ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(primaryEnchantmentIds));
    }

    public String itemId() {
        return itemId;
    }

    public int enchantability() {
        return enchantability;
    }

    public boolean isBook() {
        return isBook;
    }

    public Set<String> primaryEnchantmentIds() {
        return primaryEnchantmentIds;
    }

    public boolean isEnchantable() {
        return enchantability > 0;
    }

    public boolean acceptsEnchantment(String enchantmentId) {
        return isBook || primaryEnchantmentIds.contains(enchantmentId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof EnchantableItemSnapshot)) {
            return false;
        }
        EnchantableItemSnapshot that = (EnchantableItemSnapshot) o;
        return enchantability == that.enchantability
            && isBook == that.isBook
            && itemId.equals(that.itemId)
            && primaryEnchantmentIds.equals(that.primaryEnchantmentIds);
    }

    @Override
    public int hashCode() {
        return Objects.hash(itemId, enchantability, isBook, primaryEnchantmentIds);
    }
}
