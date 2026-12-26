package com.loomoffate.enchant;

import java.util.Objects;

/**
 * Concrete actionable plan produced by {@link AsyncEnchantSearcher}.
 */
public record SearchPlan(
    PlanKind kind,
    int prePadEnchants,
    int dropsRequired,
    boolean needsFinalRefresh,
    int targetSlot,
    int targetXpSeed,
    EnchantmentSlotResult matchedResult,
    long elapsedMillis
) {
    public SearchPlan {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(matchedResult, "matchedResult");
    }

    public enum PlanKind {
        CURRENT_TABLE,
        DROP_THEN_REFRESH,
        PAD_AND_DROP
    }
}
