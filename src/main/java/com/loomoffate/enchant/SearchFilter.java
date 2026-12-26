package com.loomoffate.enchant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Filter criteria used by {@link AsyncEnchantSearcher} to match enchanting table slots.
 */
public record SearchFilter(
    Map<String, Integer> requiredMinLevels,
    Set<String> excludedIds,
    int allowedSlotMask
) {
    public static final int ALL_SLOTS_MASK = 0b111;

    public SearchFilter {
        requiredMinLevels = (requiredMinLevels == null || requiredMinLevels.isEmpty())
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(requiredMinLevels));
        excludedIds = (excludedIds == null || excludedIds.isEmpty())
            ? Set.of()
            : Collections.unmodifiableSet(new LinkedHashSet<>(excludedIds));
        allowedSlotMask = allowedSlotMask & ALL_SLOTS_MASK;
    }

    public static SearchFilter empty() {
        return new SearchFilter(Map.of(), Set.of(), ALL_SLOTS_MASK);
    }

    /**
     * Returns {@code true} when neither required nor excluded enchantments have been configured.
     */
    public boolean isEmpty() {
        return requiredMinLevels.isEmpty() && excludedIds.isEmpty();
    }

    /**
     * Evaluates whether a single simulated slot satisfies slot mask, exclusions, and required levels.
     */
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
                int minLvl = req.getValue();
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
}
