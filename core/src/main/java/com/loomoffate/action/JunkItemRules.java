package com.loomoffate.action;

import com.loomoffate.config.LoomOfFateConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java safe-junk whitelist rule engine shared across all Minecraft versions.
 * Supports both post-flattening IDs (1.13+) and pre-flattening IDs (1.12.2).
 */
public final class JunkItemRules {
    public enum JunkRuleState {
        DEFAULT_ALLOWED,
        CUSTOM_ALLOWED,
        PROTECTED_BLOCKED,
        NOT_ALLOWED
    }

    public static final List<String> MODERN_DEFAULT_JUNK_ORDER = Collections.unmodifiableList(Arrays.asList(
        "minecraft:cobblestone",
        "minecraft:cobbled_deepslate",
        "minecraft:dirt",
        "minecraft:coarse_dirt",
        "minecraft:sand",
        "minecraft:red_sand",
        "minecraft:gravel",
        "minecraft:netherrack",
        "minecraft:stone",
        "minecraft:deepslate",
        "minecraft:granite",
        "minecraft:diorite",
        "minecraft:andesite",
        "minecraft:tuff",
        "minecraft:basalt",
        "minecraft:blackstone",
        "minecraft:rotten_flesh",
        "minecraft:wheat_seeds",
        "minecraft:stick",
        "minecraft:oak_planks",
        "minecraft:spruce_planks",
        "minecraft:birch_planks",
        "minecraft:kelp",
        "minecraft:snowball"
    ));

    public static final Set<String> MODERN_DEFAULT_JUNK_IDS =
        Collections.unmodifiableSet(new LinkedHashSet<String>(MODERN_DEFAULT_JUNK_ORDER));

    public static final List<String> LEGACY_112_DEFAULT_JUNK_ORDER = Collections.unmodifiableList(Arrays.asList(
        "minecraft:cobblestone",
        "minecraft:dirt",
        "minecraft:sand",
        "minecraft:gravel",
        "minecraft:netherrack",
        "minecraft:stone",
        "minecraft:rotten_flesh",
        "minecraft:wheat_seeds",
        "minecraft:stick",
        "minecraft:planks",
        "minecraft:snowball",
        "minecraft:flint",
        "minecraft:string",
        "minecraft:feather",
        "minecraft:bone"
    ));

    public static final Set<String> LEGACY_112_DEFAULT_JUNK_IDS =
        Collections.unmodifiableSet(new LinkedHashSet<String>(LEGACY_112_DEFAULT_JUNK_ORDER));

    private JunkItemRules() {
    }

    public static JunkRuleState getRuleState(String rawItemId, LoomOfFateConfig config, Set<String> defaults) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty()) {
            return JunkRuleState.NOT_ALLOWED;
        }
        if (config != null && containsNormalized(config.protectedItemIds, itemId)) {
            return JunkRuleState.PROTECTED_BLOCKED;
        }
        if (defaults.contains(itemId)) {
            return JunkRuleState.DEFAULT_ALLOWED;
        }
        if (config != null && containsNormalized(config.extraJunkItemIds, itemId)) {
            return JunkRuleState.CUSTOM_ALLOWED;
        }
        return JunkRuleState.NOT_ALLOWED;
    }

    public static boolean toggleItemAllowed(String rawItemId, LoomOfFateConfig config, Set<String> defaults) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty() || config == null) {
            return false;
        }
        JunkRuleState current = getRuleState(itemId, config, defaults);
        boolean nextAllowed = (current == JunkRuleState.PROTECTED_BLOCKED || current == JunkRuleState.NOT_ALLOWED);
        setItemAllowed(itemId, nextAllowed, config, defaults);
        return nextAllowed;
    }

    public static boolean setItemAllowed(String rawItemId, boolean allowed, LoomOfFateConfig config, Set<String> defaults) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty() || config == null) {
            return false;
        }
        config.sanitize();
        boolean isDefault = defaults.contains(itemId);
        boolean changed = false;

        if (allowed) {
            if (config.protectedItemIds.remove(itemId)) {
                changed = true;
            }
            if (!isDefault && !config.extraJunkItemIds.contains(itemId)) {
                config.extraJunkItemIds.add(itemId);
                changed = true;
            }
        } else {
            if (config.extraJunkItemIds.remove(itemId)) {
                changed = true;
            }
            if (isDefault && !config.protectedItemIds.contains(itemId)) {
                config.protectedItemIds.add(itemId);
                changed = true;
            }
        }

        if (changed) {
            config.sanitize();
        }
        return changed;
    }

    public static void resetCustomRules(LoomOfFateConfig config) {
        if (config == null) {
            return;
        }
        config.extraJunkItemIds = new ArrayList<String>();
        config.protectedItemIds = new ArrayList<String>();
        config.sanitize();
    }

    public static boolean isItemIdAllowed(String rawItemId, LoomOfFateConfig config, Set<String> defaults) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty()) {
            return false;
        }
        if (config != null && config.protectedItemIds != null) {
            for (String protectedId : config.protectedItemIds) {
                if (itemId.equals(LoomOfFateConfig.normalizeItemId(protectedId))) {
                    return false;
                }
            }
        }
        if (defaults.contains(itemId)) {
            return true;
        }
        if (config != null && config.extraJunkItemIds != null) {
            for (String extraId : config.extraJunkItemIds) {
                if (itemId.equals(LoomOfFateConfig.normalizeItemId(extraId))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isSafeJunkMetadata(
        boolean empty,
        String itemId,
        boolean hasCustomName,
        boolean hasEnchantments,
        boolean hasStoredEnchantments,
        boolean hasContainerContents,
        boolean hasBundleContents,
        boolean hasTrim,
        boolean damaged,
        boolean unbreakable,
        LoomOfFateConfig config,
        Set<String> defaults
    ) {
        if (empty || hasCustomName || hasEnchantments || hasStoredEnchantments
            || hasContainerContents || hasBundleContents || hasTrim || damaged || unbreakable) {
            return false;
        }
        return isItemIdAllowed(itemId, config, defaults);
    }

    private static boolean containsNormalized(List<String> list, String normalizedTarget) {
        if (list == null) {
            return false;
        }
        for (String entry : list) {
            if (normalizedTarget.equals(LoomOfFateConfig.normalizeItemId(entry))) {
                return true;
            }
        }
        return false;
    }
}
