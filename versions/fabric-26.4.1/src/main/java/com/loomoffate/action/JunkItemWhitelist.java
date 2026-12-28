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
 * MC 26.4.1 安全杂物白名单适配器（规则逻辑委托给共享核心 {@link JunkItemRules}）。
 */
public final class JunkItemWhitelist {
    public static final int HOTBAR_SIZE = 9;
    public static final int MAIN_INVENTORY_SIZE = 36;

    public static final class JunkRuleStateCompat {
        private JunkRuleStateCompat() {}
    }

    public enum JunkRuleState {
        DEFAULT_ALLOWED,
        CUSTOM_ALLOWED,
        PROTECTED_BLOCKED,
        NOT_ALLOWED
    }

    private JunkItemWhitelist() {
    }

    private static JunkRuleState mapState(JunkItemRules.JunkRuleState state) {
        return switch (state) {
            case DEFAULT_ALLOWED -> JunkRuleState.DEFAULT_ALLOWED;
            case CUSTOM_ALLOWED -> JunkRuleState.CUSTOM_ALLOWED;
            case PROTECTED_BLOCKED -> JunkRuleState.PROTECTED_BLOCKED;
            case NOT_ALLOWED -> JunkRuleState.NOT_ALLOWED;
        };
    }

    public static Set<String> getDefaultJunkItemIds() {
        return JunkItemRules.MODERN_DEFAULT_JUNK_IDS;
    }

    public static List<String> getOrderedDefaultJunkItemIds() {
        return JunkItemRules.MODERN_DEFAULT_JUNK_ORDER;
    }

    public static JunkRuleState getRuleState(String rawItemId, LoomOfFateConfig config) {
        return mapState(JunkItemRules.getRuleState(rawItemId, config, JunkItemRules.MODERN_DEFAULT_JUNK_IDS));
    }

    public static boolean toggleItemAllowed(String rawItemId, LoomOfFateConfig config) {
        return JunkItemRules.toggleItemAllowed(rawItemId, config, JunkItemRules.MODERN_DEFAULT_JUNK_IDS);
    }

    public static boolean setItemAllowed(String rawItemId, boolean allowed, LoomOfFateConfig config) {
        return JunkItemRules.setItemAllowed(rawItemId, allowed, config, JunkItemRules.MODERN_DEFAULT_JUNK_IDS);
    }

    public static void resetCustomRules(LoomOfFateConfig config) {
        JunkItemRules.resetCustomRules(config);
    }

    public static boolean isItemIdAllowed(String rawItemId, LoomOfFateConfig config) {
        return JunkItemRules.isItemIdAllowed(rawItemId, config, JunkItemRules.MODERN_DEFAULT_JUNK_IDS);
    }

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

    public static boolean isSafeJunk(ItemStack stack, LoomOfFateConfig config) {
        if (stack == null || stack.isEmpty() || hasProtectedMetadata(stack)) {
            return false;
        }
        Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemId = key != null ? key.toString() : "";
        return isItemIdAllowed(itemId, config);
    }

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
