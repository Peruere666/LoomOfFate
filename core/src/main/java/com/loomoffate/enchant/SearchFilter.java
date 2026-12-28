package com.loomoffate.enchant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Filter criteria used by {@link AsyncEnchantSearcher} to match enchanting table slots.
 */
public final class SearchFilter {
    public static final int ALL_SLOTS_MASK = 0b111;

    private final Map<String, Integer> requiredMinLevels;
    private final Set<String> excludedIds;
    private final int allowedSlotMask;

    public SearchFilter(Map<String, Integer> requiredMinLevels, Set<String> excludedIds, int allowedSlotMask) {
        this.requiredMinLevels = (requiredMinLevels == null || requiredMinLevels.isEmpty())
            ? Collections.<String, Integer>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(requiredMinLevels));
        this.excludedIds = (excludedIds == null || excludedIds.isEmpty())
            ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(excludedIds));
        this.allowedSlotMask = allowedSlotMask & ALL_SLOTS_MASK;
    }

    public static SearchFilter empty() {
        return new SearchFilter(Collections.<String, Integer>emptyMap(), Collections.<String>emptySet(), ALL_SLOTS_MASK);
    }

    public Map<String, Integer> requiredMinLevels() {
        return requiredMinLevels;
    }

    public Set<String> excludedIds() {
        return excludedIds;
    }

    public int allowedSlotMask() {
        return allowedSlotMask;
    }

    public boolean isEmpty() {
        return requiredMinLevels.isEmpty() && excludedIds.isEmpty();
    }

    public boolean matches(EnchantmentSlotResult slotResult) {
        if (slotResult == null || slotResult.levelCost() <= 0) {
            return false;
        }
        int slot = slotResult.slot();
        if (slot < 0 || slot > 2 || (allowedSlotMask & (1 << slot)) == 0) {
            return false;
        }
        List<SimulatedEnchantment> enchantments = slotResult.enchantments();
        if (enchantments.isEmpty()) {
            return false;
        }

        if (!excludedIds.isEmpty()) {
            for (int i = 0; i < enchantments.size(); i++) {
                if (excludedIds.contains(enchantments.get(i).enchantment().id())) {
                    return false;
                }
            }
        }

        if (!requiredMinLevels.isEmpty()) {
            for (Map.Entry<String, Integer> req : requiredMinLevels.entrySet()) {
                String reqId = req.getKey();
                int minLvl = req.getValue().intValue();
                boolean satisfied = false;
                for (int i = 0; i < enchantments.size(); i++) {
                    SimulatedEnchantment se = enchantments.get(i);
                    if (se.enchantment().id().equals(reqId) && se.level() >= minLvl) {
                        satisfied = true;
                        break;
                    }
                }
                if (!satisfied) {
                    return false;
                }
            }
        }

        return true;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SearchFilter)) {
            return false;
        }
        SearchFilter that = (SearchFilter) o;
        return allowedSlotMask == that.allowedSlotMask
            && requiredMinLevels.equals(that.requiredMinLevels)
            && excludedIds.equals(that.excludedIds);
    }

    @Override
    public int hashCode() {
        return Objects.hash(requiredMinLevels, excludedIds, allowedSlotMask);
    }
}
