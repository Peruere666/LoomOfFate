package com.loomoffate.enchant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of enchantments available in the enchanting table, preserving exact
 * registry/tag iteration order.
 */
public final class EnchantmentRegistrySnapshot {
    public static final EnchantmentRegistrySnapshot EMPTY =
        new EnchantmentRegistrySnapshot(
            Collections.<EnchantmentDef>emptyList(),
            Collections.<String, EnchantmentDef>emptyMap(),
            Collections.<Integer, EnchantmentDef>emptyMap()
        );

    private final List<EnchantmentDef> inEnchantingTableOrder;
    private final Map<String, EnchantmentDef> byId;
    private final Map<Integer, EnchantmentDef> byRegistryId;

    public EnchantmentRegistrySnapshot(
        List<EnchantmentDef> inEnchantingTableOrder,
        Map<String, EnchantmentDef> byId,
        Map<Integer, EnchantmentDef> byRegistryId
    ) {
        this.inEnchantingTableOrder = (inEnchantingTableOrder == null || inEnchantingTableOrder.isEmpty())
            ? Collections.<EnchantmentDef>emptyList()
            : Collections.unmodifiableList(new ArrayList<EnchantmentDef>(inEnchantingTableOrder));
        this.byId = (byId == null || byId.isEmpty())
            ? Collections.<String, EnchantmentDef>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<String, EnchantmentDef>(byId));
        this.byRegistryId = (byRegistryId == null || byRegistryId.isEmpty())
            ? Collections.<Integer, EnchantmentDef>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<Integer, EnchantmentDef>(byRegistryId));
    }

    public List<EnchantmentDef> inEnchantingTableOrder() {
        return inEnchantingTableOrder;
    }

    public Map<String, EnchantmentDef> byId() {
        return byId;
    }

    public Map<Integer, EnchantmentDef> byRegistryId() {
        return byRegistryId;
    }

    public static EnchantmentRegistrySnapshot of(List<EnchantmentDef> orderedDefs) {
        if (orderedDefs == null || orderedDefs.isEmpty()) {
            return EMPTY;
        }
        List<EnchantmentDef> ordered = new ArrayList<EnchantmentDef>(orderedDefs);
        Map<String, EnchantmentDef> idMap = new LinkedHashMap<String, EnchantmentDef>(ordered.size() * 2);
        Map<Integer, EnchantmentDef> regIdMap = new LinkedHashMap<Integer, EnchantmentDef>(ordered.size() * 2);
        for (EnchantmentDef def : ordered) {
            if (!idMap.containsKey(def.id())) {
                idMap.put(def.id(), def);
            }
            Integer key = Integer.valueOf(def.registryId());
            if (!regIdMap.containsKey(key)) {
                regIdMap.put(key, def);
            }
        }
        return new EnchantmentRegistrySnapshot(ordered, idMap, regIdMap);
    }
}
