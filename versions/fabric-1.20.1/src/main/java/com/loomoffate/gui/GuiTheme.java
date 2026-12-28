package com.loomoffate.gui;

import com.loomoffate.rng.RngStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * LoomOfFate MC 1.20.1 侧边栏与高亮框的统一视觉主题及基础绘制辅助。
 */
public final class GuiTheme {
    public static final int PANEL_BG = 0xE6141724;
    public static final int PANEL_HEADER_BG = 0xF01C2136;
    public static final int PANEL_INNER_BG = 0xCC0E101A;
    public static final int PANEL_BORDER = 0xFF3E4A70;
    public static final int PANEL_BORDER_ACCENT = 0xFF6B84D6;
    public static final int DIVIDER = 0xFF2B3452;

    public static final int BTN_BG = 0xFF262D45;
    public static final int BTN_BG_HOVER = 0xFF354063;
    public static final int BTN_BG_DISABLED = 0xFF1A1E2B;
    public static final int BTN_BORDER = 0xFF4A5985;
    public static final int BTN_BORDER_HOVER = 0xFF8AA4F5;

    public static final int BTN_PRIMARY_BG = 0xFF254B8A;
    public static final int BTN_PRIMARY_HOVER = 0xFF3264B5;
    public static final int BTN_PRIMARY_BORDER = 0xFF5D92E8;

    public static final int BTN_SUCCESS_BG = 0xFF1F5C3E;
    public static final int BTN_SUCCESS_HOVER = 0xFF2A7A53;
    public static final int BTN_SUCCESS_BORDER = 0xFF4DC484;

    public static final int BTN_DANGER_BG = 0xFF6E2733;
    public static final int BTN_DANGER_HOVER = 0xFF8F3443;
    public static final int BTN_DANGER_BORDER = 0xFFD95B6E;

    public static final int BTN_WARN_BG = 0xFF70511B;
    public static final int BTN_WARN_HOVER = 0xFF8F6924;
    public static final int BTN_WARN_BORDER = 0xFFE5B44C;

    public static final int ROW_BG_EVEN = 0x441B2033;
    public static final int ROW_BG_ODD = 0x22141826;
    public static final int ROW_BG_HOVER = 0x772E3859;
    public static final int ROW_BG_WANT = 0x881B5939;
    public static final int ROW_BG_EXCLUDE = 0x8861222C;

    public static final int TEXT_PRIMARY = 0xFFF2F5FF;
    public static final int TEXT_SECONDARY = 0xFFB8C2E0;
    public static final int TEXT_MUTED = 0xFF7D88A8;
    public static final int TEXT_DISABLED = 0xFF5B637A;
    public static final int TEXT_GOLD = 0xFFFFD866;
    public static final int TEXT_GREEN = 0xFF69EB9C;
    public static final int TEXT_RED = 0xFFFF7A8A;
    public static final int TEXT_BLUE = 0xFF78B7FF;

    public static final int STATUS_UNSYNCED = 0xFF8C96AD;
    public static final int STATUS_SOLVING = 0xFF52A8FF;
    public static final int STATUS_SYNCED = 0xFF4CE08A;
    public static final int STATUS_NEEDS_REVERIFY = 0xFFF5C443;
    public static final int STATUS_DESYNCED = 0xFFFF596B;

    public static final int SCROLL_TRACK = 0x660A0C14;
    public static final int SCROLL_THUMB = 0xCC586B9E;

    public static final int HIGHLIGHT_GOLD = 0xFFFFD54F;
    public static final int HIGHLIGHT_GREEN = 0xFF52E08E;

    private GuiTheme() {}

    public static int colorForStatus(RngStatus status) {
        if (status == null) {
            return STATUS_UNSYNCED;
        }
        return switch (status) {
            case UNSYNCED -> STATUS_UNSYNCED;
            case SOLVING -> STATUS_SOLVING;
            case SYNCED -> STATUS_SYNCED;
            case NEEDS_REVERIFY -> STATUS_NEEDS_REVERIFY;
            case DESYNCED -> STATUS_DESYNCED;
        };
    }

    public static String statusTranslationKey(RngStatus status) {
        if (status == null) {
            return "loomoffate.status.unsynced";
        }
        return switch (status) {
            case UNSYNCED -> "loomoffate.status.unsynced";
            case SOLVING -> "loomoffate.status.solving";
            case SYNCED -> "loomoffate.status.synced";
            case NEEDS_REVERIFY -> "loomoffate.status.needs_reverify";
            case DESYNCED -> "loomoffate.status.desynced";
        };
    }

    public static float pulseWave(long periodMs) {
        long now = System.currentTimeMillis();
        double phase = (now % periodMs) / (double) periodMs;
        return (float) (0.5 + 0.5 * Math.sin(phase * Math.PI * 2.0));
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int withAlpha(int argb, float alphaFactor) {
        int a = (argb >>> 24) & 0xFF;
        int na = clampInt(Math.round(a * alphaFactor), 0, 255);
        return (na << 24) | (argb & 0x00FFFFFF);
    }

    public static int blendRgb(int argbA, int argbB, float t) {
        float k = clampFloat(t, 0.0f, 1.0f);
        int a = Math.round(((argbA >>> 24) & 0xFF) * (1.0f - k) + ((argbB >>> 24) & 0xFF) * k);
        int r = Math.round(((argbA >>> 16) & 0xFF) * (1.0f - k) + ((argbB >>> 16) & 0xFF) * k);
        int g = Math.round(((argbA >>> 8) & 0xFF) * (1.0f - k) + ((argbB >>> 8) & 0xFF) * k);
        int b = Math.round((argbA & 0xFF) * (1.0f - k) + (argbB & 0xFF) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static void drawPanel(GuiGraphics graphics, int x, int y, int width, int height, int borderColor) {
        graphics.fill(x, y, x + width, y + height, PANEL_BG);
        graphics.renderOutline(x, y, width, height, borderColor);
    }

    public static void drawStatusDot(GuiGraphics graphics, int x, int y, int size, int color, boolean pulse) {
        int drawColor = pulse ? blendRgb(withAlpha(color, 0.45f), color, pulseWave(900L)) : color;
        graphics.fill(x - 1, y - 1, x + size + 1, y + size + 1, withAlpha(drawColor, 0.30f));
        graphics.fill(x, y, x + size, y + size, drawColor);
    }

    public static void drawButton(
        GuiGraphics graphics,
        Font font,
        int x, int y, int width, int height,
        Component label,
        int bgColor, int hoverBgColor, int borderColor, int textColor,
        boolean hovered, boolean enabled
    ) {
        int fill = !enabled ? BTN_BG_DISABLED : (hovered ? hoverBgColor : bgColor);
        int border = !enabled ? 0xFF2D3347 : (hovered ? BTN_BORDER_HOVER : borderColor);
        int txt = !enabled ? TEXT_DISABLED : textColor;

        graphics.fill(x, y, x + width, y + height, fill);
        graphics.renderOutline(x, y, width, height, border);

        String raw = label.getString();
        String fitted = truncate(font, raw, Math.max(4, width - 6));
        int textY = y + (height - font.lineHeight) / 2 + 1;
        graphics.drawCenteredString(font, fitted, x + width / 2, textY, txt);
    }

    public static String truncate(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ew = font.width(ellipsis);
        if (maxWidth <= ew) {
            return font.plainSubstrByWidth(text, maxWidth);
        }
        return font.plainSubstrByWidth(text, maxWidth - ew) + ellipsis;
    }

    public static void playClickSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.8f));
        }
    }

    public static String toRoman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(level);
        };
    }
}
