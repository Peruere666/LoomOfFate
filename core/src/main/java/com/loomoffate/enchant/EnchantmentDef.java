package com.loomoffate.enchant;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java immutable definition of an enchanting-table enchantment.
 * Supports both linear cost formulas (MC 1.14+ / 26.4.1) and explicit per-level cost arrays
 * (for exact 1.12.2 / 1.20.1 compatibility).
 */
public final class EnchantmentDef {
    private final String id;
    private final String descriptionKey;
    private final int registryId;
    private final int minLevel;
    private final int maxLevel;
    private final int weight;
    private final int minCostBase;
    private final int minCostPerLevel;
    private final int maxCostBase;
    private final int maxCostPerLevel;
    private final int[] explicitMinCosts;
    private final int[] explicitMaxCosts;
    private final Set<String> exclusiveIds;

    public EnchantmentDef(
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
        this.id = Objects.requireNonNull(id, "id");
        this.descriptionKey = descriptionKey == null ? "" : descriptionKey;
        this.registryId = registryId;
        this.minLevel = minLevel;
        this.maxLevel = maxLevel;
        this.weight = weight;
        this.minCostBase = minCostBase;
        this.minCostPerLevel = minCostPerLevel;
        this.maxCostBase = maxCostBase;
        this.maxCostPerLevel = maxCostPerLevel;
        this.explicitMinCosts = null;
        this.explicitMaxCosts = null;
        this.exclusiveIds = (exclusiveIds == null || exclusiveIds.isEmpty())
            ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(exclusiveIds));
    }

    public EnchantmentDef(
        String id,
        String descriptionKey,
        int registryId,
        int minLevel,
        int maxLevel,
        int weight,
        int[] explicitMinCosts,
        int[] explicitMaxCosts,
        Set<String> exclusiveIds
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.descriptionKey = descriptionKey == null ? "" : descriptionKey;
        this.registryId = registryId;
        this.minLevel = minLevel;
        this.maxLevel = maxLevel;
        this.weight = weight;
        this.minCostBase = 0;
        this.minCostPerLevel = 0;
        this.maxCostBase = 0;
        this.maxCostPerLevel = 0;
        this.explicitMinCosts = explicitMinCosts != null ? explicitMinCosts.clone() : new int[0];
        this.explicitMaxCosts = explicitMaxCosts != null ? explicitMaxCosts.clone() : new int[0];
        this.exclusiveIds = (exclusiveIds == null || exclusiveIds.isEmpty())
            ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(exclusiveIds));
    }

    public String id() {
        return id;
    }

    public String descriptionKey() {
        return descriptionKey;
    }

    public int registryId() {
        return registryId;
    }

    public int minLevel() {
        return minLevel;
    }

    public int maxLevel() {
        return maxLevel;
    }

    public int weight() {
        return weight;
    }

    public int minCostBase() {
        return minCostBase;
    }

    public int minCostPerLevel() {
        return minCostPerLevel;
    }

    public int maxCostBase() {
        return maxCostBase;
    }

    public int maxCostPerLevel() {
        return maxCostPerLevel;
    }

    public Set<String> exclusiveIds() {
        return exclusiveIds;
    }

    public int getMinCost(int level) {
        if (explicitMinCosts != null) {
            int idx = level - minLevel;
            if (idx >= 0 && idx < explicitMinCosts.length) {
                return explicitMinCosts[idx];
            }
            return Integer.MAX_VALUE;
        }
        return minCostBase + minCostPerLevel * (level - 1);
    }

    public int getMaxCost(int level) {
        if (explicitMaxCosts != null) {
            int idx = level - minLevel;
            if (idx >= 0 && idx < explicitMaxCosts.length) {
                return explicitMaxCosts[idx];
            }
            return Integer.MIN_VALUE;
        }
        return maxCostBase + maxCostPerLevel * (level - 1);
    }

    public boolean isCompatibleWith(EnchantmentDef other) {
        if (other == null) {
            return false;
        }
        return !this.id.equals(other.id)
            && !this.exclusiveIds.contains(other.id)
            && !other.exclusiveIds.contains(this.id);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof EnchantmentDef)) {
            return false;
        }
        EnchantmentDef that = (EnchantmentDef) o;
        return registryId == that.registryId
            && minLevel == that.minLevel
            && maxLevel == that.maxLevel
            && weight == that.weight
            && minCostBase == that.minCostBase
            && minCostPerLevel == that.minCostPerLevel
            && maxCostBase == that.maxCostBase
            && maxCostPerLevel == that.maxCostPerLevel
            && id.equals(that.id)
            && descriptionKey.equals(that.descriptionKey)
            && Arrays.equals(explicitMinCosts, that.explicitMinCosts)
            && Arrays.equals(explicitMaxCosts, that.explicitMaxCosts)
            && exclusiveIds.equals(that.exclusiveIds);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(id, descriptionKey, registryId, minLevel, maxLevel, weight,
            minCostBase, minCostPerLevel, maxCostBase, maxCostPerLevel, exclusiveIds);
        result = 31 * result + Arrays.hashCode(explicitMinCosts);
        result = 31 * result + Arrays.hashCode(explicitMaxCosts);
        return result;
    }
}
