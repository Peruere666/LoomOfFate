package com.loomoffate.action;

import com.loomoffate.config.LoomOfFateConfig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.List;
import java.util.Set;

/**
 * 非贵重杂物白名单与防误丢双重校验工具。
 */
public final class JunkItemWhitelist {
    public static final int HOTBAR_SIZE = 9;
    public static final int MAIN_INVENTORY_SIZE = 36;

    /**
     * 安全杂物规则状态枚举。
     */
    public enum JunkRuleState {
        DEFAULT_ALLOWED,
        CUSTOM_ALLOWED,
        PROTECTED_BLOCKED,
        NOT_ALLOWED
    }

    private static final List<String> DEFAULT_JUNK_ITEM_ORDER = List.of(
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
    );

    private static final Set<String> DEFAULT_JUNK_ITEM_IDS = Set.copyOf(DEFAULT_JUNK_ITEM_ORDER);

    private JunkItemWhitelist() {
    }

    public static Set<String> getDefaultJunkItemIds() {
        return DEFAULT_JUNK_ITEM_IDS;
    }

    public static List<String> getOrderedDefaultJunkItemIds() {
        return DEFAULT_JUNK_ITEM_ORDER;
    }

    /**
     * 查询某物品 ID 在当前配置下的规则状态。
     */
    public static JunkRuleState getRuleState(String rawItemId, LoomOfFateConfig config) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty()) {
            return JunkRuleState.NOT_ALLOWED;
        }
        if (config != null && containsNormalized(config.protectedItemIds, itemId)) {
            return JunkRuleState.PROTECTED_BLOCKED;
        }
        if (DEFAULT_JUNK_ITEM_IDS.contains(itemId)) {
            return JunkRuleState.DEFAULT_ALLOWED;
        }
        if (config != null && containsNormalized(config.extraJunkItemIds, itemId)) {
            return JunkRuleState.CUSTOM_ALLOWED;
        }
        return JunkRuleState.NOT_ALLOWED;
    }

    /**
     * 在允许与禁止之间切换指定物品 ID（就地修改 {@code config} 并规范化）。
     *
     * @return 切换后该物品是否允许作为安全杂物丢弃
     */
    public static boolean toggleItemAllowed(String rawItemId, LoomOfFateConfig config) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty() || config == null) {
            return false;
        }
        JunkRuleState current = getRuleState(itemId, config);
        boolean nextAllowed = (current == JunkRuleState.PROTECTED_BLOCKED || current == JunkRuleState.NOT_ALLOWED);
        setItemAllowed(itemId, nextAllowed, config);
        return nextAllowed;
    }

    /**
     * 幂等设置指定物品 ID 是否允许作为安全杂物丢弃（就地修改 {@code config} 并规范化）。
     *
     * @return 配置是否实际发生变化
     */
    public static boolean setItemAllowed(String rawItemId, boolean allowed, LoomOfFateConfig config) {
        String itemId = LoomOfFateConfig.normalizeItemId(rawItemId);
        if (itemId.isEmpty() || config == null) {
            return false;
        }
        config.sanitize();
        boolean isDefault = DEFAULT_JUNK_ITEM_IDS.contains(itemId);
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

    /**
     * 清空所有自定义安全杂物与手动屏蔽项，恢复默认 24 种规则。
     */
    public static void resetCustomRules(LoomOfFateConfig config) {
        if (config == null) {
            return;
        }
        config.extraJunkItemIds = new java.util.ArrayList<>();
        config.protectedItemIds = new java.util.ArrayList<>();
        config.sanitize();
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

    /**
     * 纯 Java 规则判定物品 ID 是否在安全杂物白名单内且不在保护列表中。
     */
    public static boolean isItemIdAllowed(String rawItemId, LoomOfFateConfig config) {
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
        if (DEFAULT_JUNK_ITEM_IDS.contains(itemId)) {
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

    /**
     * 纯 Java 双重安全元数据校验，便于无头单元测试覆盖全部贵重物品拦截条件。
     */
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
        LoomOfFateConfig config
    ) {
        if (empty || hasCustomName || hasEnchantments || hasStoredEnchantments
            || hasContainerContents || hasBundleContents || hasTrim || damaged || unbreakable) {
            return false;
        }
        return isItemIdAllowed(itemId, config);
    }

    /**
     * 检测物品是否携带受保护的贵重/自定义元数据（重命名、附魔、非空容器、纹饰、损伤、无法破坏）。
     */
    public static boolean hasProtectedMetadata(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            return true;
        }
        ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
        if (stack.isEnchanted() || (enchantments != null && !enchantments.isEmpty())) {
            return true;
        }
        ItemEnchantments storedEnchantments = stack.get(DataComponents.STORED_ENCHANTMENTS);
        if (storedEnchantments != null && !storedEnchantments.isEmpty()) {
            return true;
        }
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null && container.nonEmptyItems().iterator().hasNext()) {
            return true;
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            return true;
        }
        if (stack.has(DataComponents.TRIM)) {
            return true;
        }
        Integer damage = stack.get(DataComponents.DAMAGE);
        if (stack.isDamaged() || (damage != null && damage > 0)) {
            return true;
        }
        return stack.has(DataComponents.UNBREAKABLE);
    }

    /**
     * 严格校验：必须命中非贵重杂物白名单，且无自定义名称、无附魔、非非空容器/收纳袋、无盔甲纹饰、无损伤、不在 protected 列表。
     */
    public static boolean isSafeJunk(ItemStack stack, LoomOfFateConfig config) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemId = key != null ? key.toString() : "";

        if (hasProtectedMetadata(stack)) {
            return false;
        }
        return isItemIdAllowed(itemId, config);
    }

    public static int countAvailableHotbarJunk(Inventory inv, LoomOfFateConfig config) {
        if (inv == null) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (isSafeJunk(stack, config)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * 优先返回当前选中槽位（若本身就是安全杂物），减少切换快捷栏开销。
     */
    public static int findNextHotbarJunkSlot(Inventory inv, LoomOfFateConfig config) {
        if (inv == null) {
            return -1;
        }
        int selected = inv.getSelectedSlot();
        if (selected >= 0 && selected < HOTBAR_SIZE && isSafeJunk(inv.getItem(selected), config)) {
            return selected;
        }
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            if (slot == selected) {
                continue;
            }
            if (isSafeJunk(inv.getItem(slot), config)) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * 统计整个主背包（快捷栏 0..8 与背包 9..35）安全杂物总数。
     */
    public static int countAvailableInventoryJunk(Inventory inv, LoomOfFateConfig config) {
        if (inv == null) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < MAIN_INVENTORY_SIZE; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (isSafeJunk(stack, config)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * 在主背包非快捷栏区域（9..35）查找首个安全杂物槽位，找不到返回 -1。
     */
    public static int findNextBackpackJunkSlot(Inventory inv, LoomOfFateConfig config) {
        if (inv == null) {
            return -1;
        }
        for (int slot = HOTBAR_SIZE; slot < MAIN_INVENTORY_SIZE; slot++) {
            if (isSafeJunk(inv.getItem(slot), config)) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * 为主背包安全杂物补给选择目标快捷栏槽位（优先空槽位，其次当前选中槽位）。
     */
    public static int chooseSwapTargetHotbarSlot(Inventory inv, LoomOfFateConfig config) {
        if (inv == null) {
            return 0;
        }
        int selected = Math.clamp(inv.getSelectedSlot(), 0, HOTBAR_SIZE - 1);
        if (inv.getItem(selected).isEmpty()) {
            return selected;
        }
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            if (inv.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        return selected;
    }
}
