package com.loomoffate.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 在附魔台目标选项按钮 (0/1/2) 上绘制动态脉动的金色/翠绿边框与星标角标。
 * 由 Fabric ScreenEvents.afterForeground 调用，确保位于按钮之上、Tooltip 之下。
 */
public final class SlotHighlightRenderer {
    public static final int SLOT_OFFSET_X = 60;
    public static final int SLOT_OFFSET_Y = 14;
    public static final int SLOT_WIDTH = 108;
    public static final int SLOT_HEIGHT = 19;

    private SlotHighlightRenderer() {}

    public static void render(
        GuiGraphicsExtractor graphics,
        int leftPos,
        int topPos,
        int targetSlot,
        boolean isCurrentHit
    ) {
        if (targetSlot < 0 || targetSlot > 2) {
            return;
        }

        int x = leftPos + SLOT_OFFSET_X;
        int y = topPos + SLOT_OFFSET_Y + targetSlot * SLOT_HEIGHT;

        float wave = GuiTheme.pulseWave(1100L);
        int baseColor = isCurrentHit ? GuiTheme.HIGHLIGHT_GREEN : GuiTheme.HIGHLIGHT_GOLD;
        int altColor = isCurrentHit ? GuiTheme.HIGHLIGHT_GOLD : GuiTheme.HIGHLIGHT_GREEN;
        int borderColor = GuiTheme.blendRgb(baseColor, altColor, wave * 0.45f);
        int bgTint = GuiTheme.withAlpha(baseColor, 0.14f + 0.14f * wave);

        // 内部柔和脉动高亮底色
        graphics.fill(x + 1, y + 1, x + SLOT_WIDTH - 1, y + SLOT_HEIGHT - 1, bgTint);

        // 双层清晰发光边框
        graphics.outline(x - 1, y - 1, SLOT_WIDTH + 2, SLOT_HEIGHT + 2, GuiTheme.withAlpha(borderColor, 0.65f + 0.30f * wave));
        graphics.outline(x, y, SLOT_WIDTH, SLOT_HEIGHT, borderColor);

        // 右上角星标徽章
        Minecraft mc = Minecraft.getInstance();
        Font font = mc != null ? mc.font : null;
        if (font != null) {
            String badge = "★";
            int bx = x + SLOT_WIDTH - font.width(badge) - 2;
            int by = y + 2;
            graphics.text(font, badge, bx, by, borderColor, true);
        }
    }
}
