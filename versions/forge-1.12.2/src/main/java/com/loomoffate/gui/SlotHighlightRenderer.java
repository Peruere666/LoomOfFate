package com.loomoffate.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Draws the pulsing gold/green border and star badge on the target enchanting table slot (0/1/2).
 */
public final class SlotHighlightRenderer {
    public static final int SLOT_OFFSET_X = 60;
    public static final int SLOT_OFFSET_Y = 14;
    public static final int SLOT_WIDTH = 108;
    public static final int SLOT_HEIGHT = 19;

    private SlotHighlightRenderer() {
    }

    public static void render(int offsetX, int offsetY, int targetSlot, boolean isCurrentHit) {
        if (targetSlot < 0 || targetSlot > 2) {
            return;
        }

        int x = offsetX + SLOT_OFFSET_X;
        int y = offsetY + SLOT_OFFSET_Y + targetSlot * SLOT_HEIGHT;

        float wave = GuiTheme.pulseWave(1100L);
        int baseColor = isCurrentHit ? GuiTheme.HIGHLIGHT_GREEN : GuiTheme.HIGHLIGHT_GOLD;
        int altColor = isCurrentHit ? GuiTheme.HIGHLIGHT_GOLD : GuiTheme.HIGHLIGHT_GREEN;
        int borderColor = GuiTheme.blendRgb(baseColor, altColor, wave * 0.45F);
        int bgTint = GuiTheme.withAlpha(baseColor, 0.14F + 0.14F * wave);

        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();

        GuiTheme.drawRect(x + 1, y + 1, SLOT_WIDTH - 2, SLOT_HEIGHT - 2, bgTint);
        GuiTheme.drawOutline(x - 1, y - 1, SLOT_WIDTH + 2, SLOT_HEIGHT + 2,
            GuiTheme.withAlpha(borderColor, 0.65F + 0.30F * wave));
        GuiTheme.drawOutline(x, y, SLOT_WIDTH, SLOT_HEIGHT, borderColor);

        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc != null ? mc.fontRenderer : null;
        if (font != null) {
            String badge = "\u2605";
            int bx = x + SLOT_WIDTH - font.getStringWidth(badge) - 2;
            int by = y + 2;
            font.drawStringWithShadow(badge, bx, by, borderColor);
        }

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableDepth();
        GlStateManager.popMatrix();
    }
}
