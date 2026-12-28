package com.loomoffate.action;

import com.loomoffate.config.LoomOfFateConfig;
import java.util.List;
import java.util.Set;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemEnchantedBook;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;

/**
 * MC 1.12.2 safe-junk whitelist adapter using pre-flattening IDs ({@link JunkItemRules#LEGACY_112_DEFAULT_JUNK_IDS}).
 */
public final class JunkItemWhitelist {
    public static final int HOTBAR_SIZE = 9;
    public static final int MAIN_INVENTORY_SIZE = 36;

    public enum JunkRuleState {
        DEFAULT_ALLOWED,
        CUSTOM_ALLOWED,
        PROTECTED_BLOCKED,
        NOT_ALLOWED
    }

    private JunkItemWhitelist() {
    }

    private static JunkRuleState mapState(JunkItemRules.JunkRuleState state) {
        switch (state) {
            case DEFAULT_ALLOWED:
                return JunkRuleState.DEFAULT_ALLOWED;
            case CUSTOM_ALLOWED:
                return JunkRuleState.CUSTOM_ALLOWED;
            case PROTECTED_BLOCKED:
                return JunkRuleState.PROTECTED_BLOCKED;
            default:
                return JunkRuleState.NOT_ALLOWED;
        }
    }

    public static Set<String> getDefaultJunkItemIds() {
        return JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS;
    }

    public static List<String> getOrderedDefaultJunkItemIds() {
        return JunkItemRules.LEGACY_112_DEFAULT_JUNK_ORDER;
    }

    public static JunkRuleState getRuleState(String rawItemId, LoomOfFateConfig config) {
        return mapState(JunkItemRules.getRuleState(rawItemId, config, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS));
    }

    public static boolean toggleItemAllowed(String rawItemId, LoomOfFateConfig config) {
        return JunkItemRules.toggleItemAllowed(rawItemId, config, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS);
    }

    public static boolean setItemAllowed(String rawItemId, boolean allowed, LoomOfFateConfig config) {
        return JunkItemRules.setItemAllowed(rawItemId, allowed, config, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS);
    }

    public static void resetCustomRules(LoomOfFateConfig config) {
        JunkItemRules.resetCustomRules(config);
    }

    public static boolean isItemIdAllowed(String rawItemId, LoomOfFateConfig config) {
        return JunkItemRules.isItemIdAllowed(rawItemId, config, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS);
    }

    public static boolean hasProtectedMetadata(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.hasDisplayName()) {
            return true;
        }
        if (stack.isItemEnchanted()) {
            return true;
        }
        NBTTagList stored = ItemEnchantedBook.getEnchantments(stack);
        if (stored != null && stored.tagCount() > 0) {
            return true;
        }
        // Use isItemDamaged() (NOT getItemDamage() > 0) because 1.12.2 uses metadata for block/item variants.
        if (stack.isItemDamaged()) {
            return true;
        }
        NBTTagCompound tag = stack.getTagCompound();
        if (tag != null) {
            if (tag.getBoolean("Unbreakable")) {
                return true;
            }
            if (tag.hasKey("BlockEntityTag", 10)) {
                NBTTagCompound bet = tag.getCompoundTag("BlockEntityTag");
                if (bet.hasKey("Items", 9) && bet.getTagList("Items", 10).tagCount() > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isSafeJunk(ItemStack stack, LoomOfFateConfig config) {
        if (stack == null || stack.isEmpty() || hasProtectedMetadata(stack)) {
            return false;
        }
        ResourceLocation key = Item.REGISTRY.getNameForObject(stack.getItem());
        String itemId = key != null ? key.toString() : "";
        return isItemIdAllowed(itemId, config);
    }

    public static int findNextHotbarJunkSlot(InventoryPlayer inv, LoomOfFateConfig config) {
        if (inv == null) {
            return -1;
        }
        int selected = inv.currentItem;
        if (selected >= 0 && selected < HOTBAR_SIZE && isSafeJunk(inv.getStackInSlot(selected), config)) {
            return selected;
        }
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            if (slot == selected) {
                continue;
            }
            if (isSafeJunk(inv.getStackInSlot(slot), config)) {
                return slot;
            }
        }
        return -1;
    }

    public static int countAvailableInventoryJunk(InventoryPlayer inv, LoomOfFateConfig config) {
        if (inv == null) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < MAIN_INVENTORY_SIZE; slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (isSafeJunk(stack, config)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public static int findNextBackpackJunkSlot(InventoryPlayer inv, LoomOfFateConfig config) {
        if (inv == null) {
            return -1;
        }
        for (int slot = HOTBAR_SIZE; slot < MAIN_INVENTORY_SIZE; slot++) {
            if (isSafeJunk(inv.getStackInSlot(slot), config)) {
                return slot;
            }
        }
        return -1;
    }

    public static int chooseSwapTargetHotbarSlot(InventoryPlayer inv, LoomOfFateConfig config) {
        if (inv == null) {
            return 0;
        }
        int selected = Math.max(0, Math.min(HOTBAR_SIZE - 1, inv.currentItem));
        if (inv.getStackInSlot(selected).isEmpty()) {
            return selected;
        }
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            if (inv.getStackInSlot(slot).isEmpty()) {
                return slot;
            }
        }
        return selected;
    }
}
