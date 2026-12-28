package com.loomoffate.enchant;

import com.loomoffate.rng.LegacyLcg;

import java.util.Objects;

/**
 * Immutable input parameters for an asynchronous future-enchantment search.
 */
public final class SearchRequest {
    private final long startInternalState;
    private final Integer currentXpSeed;
    private final int bookshelfCount;
    private final EnchantableItemSnapshot targetItem;
    private final EnchantmentRegistrySnapshot registry;
    private final SearchFilter filter;
    private final SearchMode mode;
    private final int maxDrops;
    private final int padPenaltyDrops;

    public SearchRequest(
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
        this.startInternalState = startInternalState & LegacyLcg.MASK;
        this.currentXpSeed = currentXpSeed;
        this.bookshelfCount = bookshelfCount;
        this.targetItem = Objects.requireNonNull(targetItem, "targetItem");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.filter = Objects.requireNonNull(filter, "filter");
        this.mode = mode == null ? SearchMode.DROP_ONLY : mode;
        this.maxDrops = Math.max(0, maxDrops);
        this.padPenaltyDrops = Math.max(0, padPenaltyDrops);
    }

    public long startInternalState() {
        return startInternalState;
    }

    public Integer currentXpSeed() {
        return currentXpSeed;
    }

    public int bookshelfCount() {
        return bookshelfCount;
    }

    public EnchantableItemSnapshot targetItem() {
        return targetItem;
    }

    public EnchantmentRegistrySnapshot registry() {
        return registry;
    }

    public SearchFilter filter() {
        return filter;
    }

    public SearchMode mode() {
        return mode;
    }

    public int maxDrops() {
        return maxDrops;
    }

    public int padPenaltyDrops() {
        return padPenaltyDrops;
    }
}
