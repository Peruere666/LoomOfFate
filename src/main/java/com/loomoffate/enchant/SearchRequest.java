package com.loomoffate.enchant;

import com.loomoffate.rng.LegacyLcg;

import java.util.Objects;

/**
 * Immutable input parameters for an asynchronous future-enchantment search.
 */
public record SearchRequest(
    long startInternalState,
    Integer currentXpSeed,
    int bookshelfCount,
    EnchantableItemSnapshot targetItem,
    EnchantmentRegistrySnapshot registry,
    SearchFilter filter,
    SearchMode mode,
    int maxDrops,
    int padPenaltyDrops
) {
    public SearchRequest {
        startInternalState = startInternalState & LegacyLcg.MASK;
        Objects.requireNonNull(targetItem, "targetItem");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(filter, "filter");
        mode = mode == null ? SearchMode.DROP_ONLY : mode;
        maxDrops = Math.max(0, maxDrops);
        padPenaltyDrops = Math.max(0, padPenaltyDrops);
    }
}
