package com.loomoffate.action;

import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;

/** Format at the output boundary. Keep the original translation keys in snapshots. */
public final class ActionMessages {
    private ActionMessages() {}

    private static ITextComponent prefix() {
        return new TextComponentString("[").appendSibling(new TextComponentTranslation("loomoffate.ui.title"))
            .appendText("] ");
    }

    static ITextComponent notification(String key, Object... args) {
        ITextComponent body = new TextComponentTranslation(key, args);
        if (key.startsWith("loomoffate.hud.") || key.startsWith("loomoffate.cmd.junk.")) {
            return body;
        }
        ITextComponent label = prefix();
        label.getStyle().setColor(TextFormatting.AQUA);
        return new TextComponentString("").appendSibling(label).appendSibling(body);
    }

    public static String sidebarText(ActionStatusSnapshot snapshot) {
        String key = snapshot.messageKey();
        String text = new TextComponentTranslation(key, snapshot.messageArgs()).getUnformattedText();
        if (key.startsWith("loomoffate.hud.")) {
            String plain = TextFormatting.getTextWithoutFormattingCodes(text);
            String label = prefix().getUnformattedText();
            if (plain.startsWith(label)) {
                return plain.substring(label.length());
            }
        }
        return text;
    }

    static void notifyOverlay(EntityPlayerSP player, String key, Object... args) {
        player.sendStatusMessage(notification(key, args), true);
    }

    static void notifyBoth(EntityPlayerSP player, String key, Object... args) {
        ITextComponent message = notification(key, args);
        player.sendStatusMessage(message, true);
        player.sendMessage(message);
    }
}
