package com.loomoffate.gui;

import com.loomoffate.rng.RngStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.init.SoundEvents;
import org.lwjgl.opengl.GL11;

/**
 * LoomOfFate MC 1.12.2 Forge starlight visual theme and GL/Gui drawing helpers (Java 8).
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

    private GuiTheme() {
    }

    public static int colorForStatus(RngStatus status) {
        if (status == null) {
            return STATUS_UNSYNCED;
        }
        switch (status) {
            case SOLVING:
                return STATUS_SOLVING;
            case SYNCED:
                return STATUS_SYNCED;
            case NEEDS_REVERIFY:
                return STATUS_NEEDS_REVERIFY;
            case DESYNCED:
                return STATUS_DESYNCED;
            default:
                return STATUS_UNSYNCED;
        }
    }

    public static String statusTranslationKey(RngStatus status) {
        if (status == null) {
            return "loomoffate.status.unsynced";
        }
        switch (status) {
            case SOLVING:
                return "loomoffate.status.solving";
            case SYNCED:
                return "loomoffate.status.synced";
            case NEEDS_REVERIFY:
                return "loomoffate.status.needs_reverify";
            case DESYNCED:
                return "loomoffate.status.desynced";
            default:
                return "loomoffate.status.unsynced";
        }
    }

    public static float pulseWave(long periodMs) {
        long now = System.currentTimeMillis();
        double phase = (now % periodMs) / (double) periodMs;
        return (float) (0.5D + 0.5D * Math.sin(phase * Math.PI * 2.0D));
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
        float k = clampFloat(t, 0.0F, 1.0F);
        int a = Math.round(((argbA >>> 24) & 0xFF) * (1.0F - k) + ((argbB >>> 24) & 0xFF) * k);
        int r = Math.round(((argbA >>> 16) & 0xFF) * (1.0F - k) + ((argbB >>> 16) & 0xFF) * k);
        int g = Math.round(((argbA >>> 8) & 0xFF) * (1.0F - k) + ((argbB >>> 8) & 0xFF) * k);
        int b = Math.round((argbA & 0xFF) * (1.0F - k) + (argbB & 0xFF) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static void drawRect(int x, int y, int width, int height, int color) {
        Gui.drawRect(x, y, x + width, y + height, color);
    }

    public static void drawOutline(int x, int y, int width, int height, int color) {
        Gui.drawRect(x, y, x + width, y + 1, color);
        Gui.drawRect(x, y + height - 1, x + width, y + height, color);
        Gui.drawRect(x, y + 1, x + 1, y + height - 1, color);
        Gui.drawRect(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    public static void drawHorizontalLine(int x1, int x2, int y, int color) {
        Gui.drawRect(x1, y, x2 + 1, y + 1, color);
    }

    public static void drawPanel(int x, int y, int width, int height, int borderColor) {
        drawRect(x, y, width, height, PANEL_BG);
        drawOutline(x, y, width, height, borderColor);
    }

    public static void drawStatusDot(int x, int y, int size, int color, boolean pulse) {
        int drawColor = pulse ? blendRgb(withAlpha(color, 0.45F), color, pulseWave(900L)) : color;
        Gui.drawRect(x - 1, y - 1, x + size + 1, y + size + 1, withAlpha(drawColor, 0.30F));
        Gui.drawRect(x, y, x + size, y + size, drawColor);
    }

    public static void drawCenteredString(FontRenderer font, String text, int centerX, int y, int color) {
        int w = font.getStringWidth(text);
        font.drawStringWithShadow(text, centerX - w / 2.0F, y, color);
    }

    public static void drawButton(
        FontRenderer font,
        int x, int y, int width, int height,
        String label,
        int bgColor, int hoverBgColor, int borderColor, int textColor,
        boolean hovered, boolean enabled
    ) {
        int fill = !enabled ? BTN_BG_DISABLED : (hovered ? hoverBgColor : bgColor);
        int border = !enabled ? 0xFF2D3347 : (hovered ? BTN_BORDER_HOVER : borderColor);
        int txt = !enabled ? TEXT_DISABLED : textColor;

        drawRect(x, y, width, height, fill);
        drawOutline(x, y, width, height, border);

        String fitted = truncate(font, label, Math.max(4, width - 6));
        int textY = y + (height - font.FONT_HEIGHT) / 2 + 1;
        drawCenteredString(font, fitted, x + width / 2, textY, txt);
    }

    public static String truncate(FontRenderer font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (font.getStringWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ew = font.getStringWidth(ellipsis);
        if (maxWidth <= ew) {
            return font.trimStringToWidth(text, maxWidth);
        }
        return font.trimStringToWidth(text, maxWidth - ew) + ellipsis;
    }

    public static void enableScissor(Minecraft mc, int x, int y, int width, int height) {
        ScaledResolution sr = new ScaledResolution(mc);
        int scale = sr.getScaleFactor();
        int sx = x * scale;
        int sy = mc.displayHeight - (y + height) * scale;
        int sw = Math.max(0, width * scale);
        int sh = Math.max(0, height * scale);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(sx, sy, sw, sh);
    }

    public static void disableScissor() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    public static void playClickSound() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.getSoundHandler() != null) {
            mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    public static String toRoman(int level) {
        switch (level) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            case 6: return "VI";
            case 7: return "VII";
            case 8: return "VIII";
            case 9: return "IX";
            case 10: return "X";
            default: return String.valueOf(level);
        }
    }
}
