package com.loomoffate.enchant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of enchantments belonging to {@code EnchantmentTags.IN_ENCHANTING_TABLE}
 * in the exact stream order synchronized from the server.
 */
public record EnchantmentRegistrySnapshot(
    List<EnchantmentDef> inEnchantingTableOrder,
    Map<String, EnchantmentDef> byId,
    Map<Integer, EnchantmentDef> byRegistryId
) {
    public static final EnchantmentRegistrySnapshot EMPTY =
        new EnchantmentRegistrySnapshot(List.of(), Map.of(), Map.of());

    public EnchantmentRegistrySnapshot {
        inEnchantingTableOrder = inEnchantingTableOrder == null ? List.of() : List.copyOf(inEnchantingTableOrder);
        byId = byId == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(byId));
        byRegistryId = byRegistryId == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(byRegistryId));
    }

    /**
     * Convenience factory that builds lookup maps from an ordered list of definitions.
     */
    public static EnchantmentRegistrySnapshot of(List<EnchantmentDef> orderedDefs) {
        if (orderedDefs == null || orderedDefs.isEmpty()) {
            return EMPTY;
        }
        List<EnchantmentDef> ordered = List.copyOf(orderedDefs);
        Map<String, EnchantmentDef> idMap = new LinkedHashMap<>(ordered.size() * 2);
        Map<Integer, EnchantmentDef> regIdMap = new LinkedHashMap<>(ordered.size() * 2);
        for (EnchantmentDef def : ordered) {
            idMap.putIfAbsent(def.id(), def);
            regIdMap.putIfAbsent(def.registryId(), def);
        }
        return new EnchantmentRegistrySnapshot(ordered, idMap, regIdMap);
    }
}
