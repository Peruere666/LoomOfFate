package com.loomoffate.action;

import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** 只在输出时处理前缀，状态快照保留原始翻译键和参数。 */
public final class ActionMessages {
    private ActionMessages() {}

    private static MutableComponent prefix() {
        return Component.literal("[").append(Component.translatable("loomoffate.ui.title")).append("] ");
    }

    static Component notification(String key, Object... args) {
        Component body = Component.translatable(key, args);
        if (key.startsWith("loomoffate.hud.") || key.startsWith("loomoffate.cmd.junk.")) {
            return body;
        }
        return Component.empty().append(prefix().withStyle(ChatFormatting.AQUA)).append(body);
    }

    public static String sidebarText(ActionStatusSnapshot snapshot) {
        String key = snapshot.messageKey();
        String text = Component.translatable(key, snapshot.messageArgs()).getString();
        if (key.startsWith("loomoffate.hud.")) {
            // 共享语言文件的 HUD 进度行自带彩色前缀，侧边栏直接绘制纯文本。
            String plain = ChatFormatting.stripFormatting(text);
            String prefix = prefix().getString();
            if (plain.startsWith(prefix)) {
                return plain.substring(prefix.length());
            }
        }
        return text;
    }

    static void notifyOverlay(LocalPlayer player, String key, Object... args) {
        player.displayClientMessage(notification(key, args), true);
    }

    static void notifyBoth(LocalPlayer player, String key, Object... args) {
        Component message = notification(key, args);
        player.displayClientMessage(message, true);
        player.displayClientMessage(message, false);
    }
}
