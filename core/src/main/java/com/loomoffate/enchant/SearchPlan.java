package com.loomoffate.enchant;

import java.util.Objects;

/**
 * Concrete actionable plan produced by {@link AsyncEnchantSearcher}.
 */
public final class SearchPlan {
    public enum PlanKind {
        CURRENT_TABLE,
        DROP_THEN_REFRESH,
        PAD_AND_DROP
    }

    private final PlanKind kind;
    private final int prePadEnchants;
    private final int dropsRequired;
    private final boolean needsFinalRefresh;
    private final int targetSlot;
    private final int targetXpSeed;
    private final EnchantmentSlotResult matchedResult;
    private final long elapsedMillis;

    public SearchPlan(
        PlanKind kind,
        int prePadEnchants,
        int dropsRequired,
        boolean needsFinalRefresh,
        int targetSlot,
        int targetXpSeed,
        EnchantmentSlotResult matchedResult,
        long elapsedMillis
    ) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.prePadEnchants = prePadEnchants;
        this.dropsRequired = dropsRequired;
        this.needsFinalRefresh = needsFinalRefresh;
        this.targetSlot = targetSlot;
        this.targetXpSeed = targetXpSeed;
        this.matchedResult = Objects.requireNonNull(matchedResult, "matchedResult");
        this.elapsedMillis = elapsedMillis;
    }

    public PlanKind kind() {
        return kind;
    }

    public int prePadEnchants() {
        return prePadEnchants;
    }

    public int dropsRequired() {
        return dropsRequired;
    }

    public boolean needsFinalRefresh() {
        return needsFinalRefresh;
    }

    public int targetSlot() {
        return targetSlot;
    }

    public int targetXpSeed() {
        return targetXpSeed;
    }

    public EnchantmentSlotResult matchedResult() {
        return matchedResult;
    }

    public long elapsedMillis() {
        return elapsedMillis;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SearchPlan)) {
            return false;
        }
        SearchPlan that = (SearchPlan) o;
        return prePadEnchants == that.prePadEnchants
            && dropsRequired == that.dropsRequired
            && needsFinalRefresh == that.needsFinalRefresh
            && targetSlot == that.targetSlot
            && targetXpSeed == that.targetXpSeed
            && elapsedMillis == that.elapsedMillis
            && kind == that.kind
            && matchedResult.equals(that.matchedResult);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, prePadEnchants, dropsRequired, needsFinalRefresh, targetSlot, targetXpSeed, matchedResult, elapsedMillis);
    }
}
