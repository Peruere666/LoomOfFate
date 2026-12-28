package com.loomoffate.action;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * MC 1.21.11 客户端快捷指令：/loomoffate junk add|remove|reset|list。
 */
public final class LoomOfFateCommands {
    private LoomOfFateCommands() {
    }

    public static void register(
        CommandDispatcher<FabricClientCommandSource> dispatcher,
        CommandBuildContext buildContext
    ) {
        dispatcher.register(
            ClientCommandManager.literal("loomoffate")
                .then(ClientCommandManager.literal("junk")
                    .then(ClientCommandManager.literal("add").executes(ctx -> addHeldItem(ctx.getSource())))
                    .then(ClientCommandManager.literal("remove").executes(ctx -> removeHeldItem(ctx.getSource())))
                    .then(ClientCommandManager.literal("reset").executes(ctx -> resetRules(ctx.getSource())))
                    .then(ClientCommandManager.literal("list").executes(ctx -> listRules(ctx.getSource())))
                )
        );
    }

    private static int addHeldItem(FabricClientCommandSource source) {
        LocalPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendError(Component.translatable("loomoffate.cmd.junk.empty_hand"));
            return 0;
        }
        if (JunkItemWhitelist.hasProtectedMetadata(held)) {
            source.sendError(Component.translatable("loomoffate.cmd.junk.protected_meta", held.getHoverName()));
            return 0;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(held.getItem());
        String itemId = key != null ? key.toString() : "";
        if (itemId.isEmpty()) {
            source.sendError(Component.translatable("loomoffate.cmd.junk.empty_hand"));
            return 0;
        }
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        boolean changed = JunkItemWhitelist.setItemAllowed(itemId, true, cfg);
        configManager.save();

        if (changed) {
            source.sendFeedback(Component.translatable("loomoffate.cmd.junk.added", held.getHoverName(), itemId));
        } else {
            source.sendFeedback(Component.translatable("loomoffate.cmd.junk.already_allowed", held.getHoverName(), itemId));
        }
        return 1;
    }

    private static int removeHeldItem(FabricClientCommandSource source) {
        LocalPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendError(Component.translatable("loomoffate.cmd.junk.empty_hand"));
            return 0;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(held.getItem());
        String itemId = key != null ? key.toString() : "";
        if (itemId.isEmpty()) {
            source.sendError(Component.translatable("loomoffate.cmd.junk.empty_hand"));
            return 0;
        }
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        boolean changed = JunkItemWhitelist.setItemAllowed(itemId, false, cfg);
        configManager.save();

        if (changed) {
            source.sendFeedback(Component.translatable("loomoffate.cmd.junk.removed", held.getHoverName(), itemId));
        } else {
            source.sendFeedback(Component.translatable("loomoffate.cmd.junk.already_blocked", held.getHoverName(), itemId));
        }
        return 1;
    }

    private static int resetRules(FabricClientCommandSource source) {
        ConfigManager configManager = LoomOfFateServices.config();
        JunkItemWhitelist.resetCustomRules(configManager.get());
        configManager.save();
        source.sendFeedback(Component.translatable(
            "loomoffate.cmd.junk.reset",
            JunkItemWhitelist.getOrderedDefaultJunkItemIds().size()
        ));
        return 1;
    }

    private static int listRules(FabricClientCommandSource source) {
        LocalPlayer player = source.getPlayer();
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        int available = player != null
            ? JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), cfg)
            : 0;
        String extraStr = (cfg.extraJunkItemIds == null || cfg.extraJunkItemIds.isEmpty())
            ? "-"
            : String.join(", ", cfg.extraJunkItemIds);
        String blockedStr = (cfg.protectedItemIds == null || cfg.protectedItemIds.isEmpty())
            ? "-"
            : String.join(", ", cfg.protectedItemIds);
        source.sendFeedback(Component.translatable(
            "loomoffate.cmd.junk.list",
            available,
            JunkItemWhitelist.getOrderedDefaultJunkItemIds().size(),
            extraStr,
            blockedStr
        ));
        return 1;
    }
}
