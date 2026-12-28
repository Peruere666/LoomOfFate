package com.loomoffate.action;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * MC 1.12.2 client command: /loomoffate junk add|remove|reset|list.
 */
public final class LoomOfFateCommand extends CommandBase {
    @Override
    public String getName() {
        return "loomoffate";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/loomoffate junk <add|remove|reset|list>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return true;
    }

    @Override
    public List<String> getTabCompletions(
        MinecraftServer server,
        ICommandSender sender,
        String[] args,
        @Nullable BlockPos targetPos
    ) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "junk");
        }
        if (args.length == 2 && "junk".equalsIgnoreCase(args[0])) {
            return getListOfStringsMatchingLastWord(args, "add", "remove", "reset", "list");
        }
        return Collections.emptyList();
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 2 || !"junk".equalsIgnoreCase(args[0])) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.empty_hand"));
            return;
        }
        String sub = args[1].toLowerCase();
        if ("add".equals(sub)) {
            addHeldItem(sender);
        } else if ("remove".equals(sub)) {
            removeHeldItem(sender);
        } else if ("reset".equals(sub)) {
            resetRules(sender);
        } else if ("list".equals(sub)) {
            listRules(sender);
        }
    }

    private void addHeldItem(ICommandSender sender) {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        if (player == null) {
            return;
        }
        ItemStack held = player.getHeldItemMainhand();
        if (held.isEmpty()) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.empty_hand"));
            return;
        }
        if (JunkItemWhitelist.hasProtectedMetadata(held)) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.protected_meta", held.getDisplayName()));
            return;
        }
        ResourceLocation key = Item.REGISTRY.getNameForObject(held.getItem());
        String itemId = key != null ? key.toString() : "";
        if (itemId.isEmpty()) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.empty_hand"));
            return;
        }
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        boolean changed = JunkItemWhitelist.setItemAllowed(itemId, true, cfg);
        configManager.save();
        if (changed) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.added", held.getDisplayName(), itemId));
        } else {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.already_allowed", held.getDisplayName(), itemId));
        }
    }

    private void removeHeldItem(ICommandSender sender) {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        if (player == null) {
            return;
        }
        ItemStack held = player.getHeldItemMainhand();
        if (held.isEmpty()) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.empty_hand"));
            return;
        }
        ResourceLocation key = Item.REGISTRY.getNameForObject(held.getItem());
        String itemId = key != null ? key.toString() : "";
        if (itemId.isEmpty()) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.empty_hand"));
            return;
        }
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        boolean changed = JunkItemWhitelist.setItemAllowed(itemId, false, cfg);
        configManager.save();
        if (changed) {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.removed", held.getDisplayName(), itemId));
        } else {
            sender.sendMessage(new TextComponentTranslation("loomoffate.cmd.junk.already_blocked", held.getDisplayName(), itemId));
        }
    }

    private void resetRules(ICommandSender sender) {
        ConfigManager configManager = LoomOfFateServices.config();
        JunkItemWhitelist.resetCustomRules(configManager.get());
        configManager.save();
        sender.sendMessage(new TextComponentTranslation(
            "loomoffate.cmd.junk.reset",
            Integer.valueOf(JunkItemWhitelist.getOrderedDefaultJunkItemIds().size())
        ));
    }

    private void listRules(ICommandSender sender) {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        ConfigManager configManager = LoomOfFateServices.config();
        LoomOfFateConfig cfg = configManager.get();
        int available = player != null
            ? JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, cfg)
            : 0;
        String extraStr = joinOrDash(cfg.extraJunkItemIds);
        String blockedStr = joinOrDash(cfg.protectedItemIds);
        sender.sendMessage(new TextComponentTranslation(
            "loomoffate.cmd.junk.list",
            Integer.valueOf(available),
            Integer.valueOf(JunkItemWhitelist.getOrderedDefaultJunkItemIds().size()),
            extraStr,
            blockedStr
        ));
    }

    private static String joinOrDash(List<String> items) {
        if (items == null || items.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }
}
