package com.loomoffate.enchant;

import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java immutable definition of an enchanting-table enchantment, mirroring
 * MC 26.4.1 {@code net.minecraft.world.item.enchantment.Enchantment}.
 */
public record EnchantmentDef(
    String id,
    String descriptionKey,
    int registryId,
    int minLevel,
    int maxLevel,
    int weight,
    int minCostBase,
    int minCostPerLevel,
    int maxCostBase,
    int maxCostPerLevel,
    Set<String> exclusiveIds
) {
    public EnchantmentDef {
        Objects.requireNonNull(id, "id");
        descriptionKey = descriptionKey == null ? "" : descriptionKey;
        exclusiveIds = exclusiveIds == null ? Set.of() : Set.copyOf(exclusiveIds);
    }

    /**
     * Exact equivalent of {@code Enchantment$Cost.calculate(int)} for minCost:
     * {@code base + perLevelAboveFirst * (level - 1)}.
     */
    public int getMinCost(int level) {
        return minCostBase + minCostPerLevel * (level - 1);
    }

    /**
     * Exact equivalent of {@code Enchantment$Cost.calculate(int)} for maxCost:
     * {@code base + perLevelAboveFirst * (level - 1)}.
     */
    public int getMaxCost(int level) {
        return maxCostBase + maxCostPerLevel * (level - 1);
    }

    /**
     * Exact equivalent of {@code Enchantment.areCompatible(Holder, Holder)}:
     * two enchantments are compatible iff they are distinct and neither lists
     * the other in its {@code exclusiveSet}.
     */
    public boolean isCompatibleWith(EnchantmentDef other) {
        if (other == null) {
            return false;
        }
        return !this.id.equals(other.id)
            && !this.exclusiveIds.contains(other.id)
            && !other.exclusiveIds.contains(this.id);
    }
}
