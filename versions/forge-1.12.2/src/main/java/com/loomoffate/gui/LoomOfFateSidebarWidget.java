package com.loomoffate.gui;

import com.loomoffate.action.ActionMessages;
import com.loomoffate.action.ActionStatusSnapshot;
import com.loomoffate.action.JunkItemWhitelist;
import com.loomoffate.enchant.EnchantmentDef;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.enchant.SearchProgress;
import com.loomoffate.enchant.SimulatedEnchantment;
import com.loomoffate.enchant.VanillaEnchantSimulator;
import com.loomoffate.rng.RngStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiEnchantment;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;

/**
 * MC 1.12.2 Forge collapsible adaptive sidebar widget (0 Mixin, Java 8).
 */
public final class LoomOfFateSidebarWidget {
    private static final int SIDEBAR_GAP = 6;
    private static final int SCREEN_MARGIN = 4;
    private static final int PREFERRED_WIDTH = 172;
    private static final int MIN_NORMAL_WIDTH = 136;
    private static final int MIN_COMPACT_WIDTH = 108;

    private static final int COLLAPSED_WIDTH = 62;
    private static final int COLLAPSED_HEIGHT = 20;

    private static final int HEADER_HEIGHT = 54;
    private static final int TOOLBAR_HEIGHT = 34;
    private static final int FOOTER_HEIGHT = 56;
    private static final int ROW_HEIGHT = 17;
    private static final int JUNK_ROW_HEIGHT = 19;

    private final LoomOfFateGuiController controller;
    private final GuiEnchantment screen;
    private final int leftPos;
    private final int topPos;
    private final int imageWidth;
    private final int imageHeight;

    private int x;
    private int y;
    private int width;
    private int height;

    private int scrollOffset;
    private int maxScroll;
    private int junkScrollOffset;
    private int junkMaxScroll;

    private int listX;
    private int listY;
    private int listW;
    private int listH;

    private int cachedPreviewRevision = -1;
    private final Map<String, VanillaEnchantSimulator.FilterDiagnostic> rowPreviewCache =
        new HashMap<String, VanillaEnchantSimulator.FilterDiagnostic>();

    private final List<HitRect> hitRects = new ArrayList<HitRect>();
    private List<String> pendingTooltip;

    private static final class HitRect {
        final int x;
        final int y;
        final int w;
        final int h;
        final String id;
        final Object payload;

        HitRect(int x, int y, int w, int h, String id, Object payload) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.id = id;
            this.payload = payload;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public LoomOfFateSidebarWidget(
        LoomOfFateGuiController controller,
        GuiEnchantment screen,
        int leftPos,
        int topPos,
        int imageWidth,
        int imageHeight
    ) {
        this.controller = controller;
        this.screen = screen;
        this.leftPos = leftPos;
        this.topPos = topPos;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        recomputeLayout();
    }

    public void resetScroll() {
        this.scrollOffset = 0;
    }

    public boolean containsPoint(int mx, int my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private void recomputeLayout() {
        int sw = screen.width;
        int sh = screen.height;

        int availRight = sw - (leftPos + imageWidth + SIDEBAR_GAP) - SCREEN_MARGIN;
        int availLeft = leftPos - SIDEBAR_GAP - SCREEN_MARGIN;

        if (!controller.isSidebarExpanded()) {
            this.width = COLLAPSED_WIDTH;
            this.height = COLLAPSED_HEIGHT;
            if (availRight >= COLLAPSED_WIDTH) {
                this.x = leftPos + imageWidth + SIDEBAR_GAP;
            } else if (availLeft >= COLLAPSED_WIDTH) {
                this.x = leftPos - SIDEBAR_GAP - COLLAPSED_WIDTH;
            } else {
                this.x = Math.max(2, sw - COLLAPSED_WIDTH - 2);
            }
            this.y = GuiTheme.clampInt(topPos, 2, Math.max(2, sh - COLLAPSED_HEIGHT - 2));
            return;
        }

        if (availRight >= MIN_NORMAL_WIDTH) {
            this.width = Math.min(PREFERRED_WIDTH, availRight);
            this.x = leftPos + imageWidth + SIDEBAR_GAP;
        } else if (availLeft >= MIN_NORMAL_WIDTH) {
            this.width = Math.min(PREFERRED_WIDTH, availLeft);
            this.x = leftPos - SIDEBAR_GAP - this.width;
        } else if (availRight >= availLeft) {
            this.width = Math.max(MIN_COMPACT_WIDTH, Math.min(PREFERRED_WIDTH, availRight));
            this.x = Math.min(leftPos + imageWidth + SIDEBAR_GAP, Math.max(2, sw - this.width - 2));
        } else {
            this.width = Math.max(MIN_COMPACT_WIDTH, Math.min(PREFERRED_WIDTH, availLeft));
            this.x = Math.max(2, leftPos - SIDEBAR_GAP - this.width);
        }

        int desiredH = Math.max(imageHeight + 16, Math.min(sh - 12, 224));
        this.height = GuiTheme.clampInt(desiredH, 152, Math.max(152, sh - 8));
        this.y = GuiTheme.clampInt(topPos - 4, 4, Math.max(4, sh - this.height - 4));
    }

    public void render(int mx, int my, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.fontRenderer == null) {
            return;
        }
        recomputeLayout();
        hitRects.clear();
        pendingTooltip = null;

        FontRenderer font = mc.fontRenderer;
        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        if (!controller.isSidebarExpanded()) {
            renderCollapsed(font, mx, my);
            GlStateManager.enableDepth();
            GlStateManager.popMatrix();
            flushTooltip(font, mx, my);
            return;
        }

        RngStatus status = controller.getRngStatus();
        int accentBorder;
        switch (status) {
            case DESYNCED: accentBorder = GuiTheme.STATUS_DESYNCED; break;
            case NEEDS_REVERIFY: accentBorder = GuiTheme.STATUS_NEEDS_REVERIFY; break;
            case SYNCED: accentBorder = GuiTheme.PANEL_BORDER_ACCENT; break;
            case SOLVING: accentBorder = GuiTheme.STATUS_SOLVING; break;
            default: accentBorder = GuiTheme.PANEL_BORDER; break;
        }
        GuiTheme.drawPanel(x, y, width, height, accentBorder);

        renderHeader(font, mx, my, status);
        int cursorY = y + HEADER_HEIGHT;

        int footerY = y + height - FOOTER_HEIGHT;
        if (controller.isJunkEditorOpen()) {
            renderJunkToolbar(font, mx, my, cursorY);
            cursorY += TOOLBAR_HEIGHT;
            renderJunkList(mc, font, mx, my, cursorY, Math.max(18, footerY - cursorY - 2));
            renderJunkFooter(font, mx, my, footerY);
        } else {
            renderToolbar(font, mx, my, cursorY);
            cursorY += TOOLBAR_HEIGHT;
            renderFilterList(mc, font, mx, my, cursorY, Math.max(18, footerY - cursorY - 2));
            renderFooter(font, mx, my, footerY);
        }

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableDepth();
        GlStateManager.popMatrix();
        flushTooltip(font, mx, my);
    }

    private void renderCollapsed(FontRenderer font, int mx, int my) {
        boolean hovered = containsPoint(mx, my);
        RngStatus status = controller.getRngStatus();
        int dotColor = GuiTheme.colorForStatus(status);
        int bg = hovered ? GuiTheme.BTN_BG_HOVER : GuiTheme.PANEL_BG;
        int border = hovered ? GuiTheme.BTN_BORDER_HOVER : GuiTheme.PANEL_BORDER_ACCENT;

        GuiTheme.drawRect(x, y, width, height, bg);
        GuiTheme.drawOutline(x, y, width, height, border);
        GuiTheme.drawStatusDot(x + 6, y + 7, 6, dotColor, status == RngStatus.SOLVING);
        font.drawStringWithShadow("LoF", x + 16, y + 6, GuiTheme.TEXT_PRIMARY);
        font.drawStringWithShadow("+", x + width - 11, y + 6, GuiTheme.TEXT_SECONDARY);

        hitRects.add(new HitRect(x, y, width, height, "toggle_collapse", null));
        if (hovered) {
            pendingTooltip = new ArrayList<String>();
            pendingTooltip.add(TextFormatting.AQUA + "" + TextFormatting.BOLD + I18n.format("loomoffate.ui.title"));
            pendingTooltip.add(TextFormatting.GRAY + I18n.format("loomoffate.ui.expand"));
            pendingTooltip.add(TextFormatting.YELLOW + I18n.format(GuiTheme.statusTranslationKey(status)));
        }
    }

    private void renderHeader(FontRenderer font, int mx, int my, RngStatus status) {
        int innerW = width - 8;
        int hx = x + 4;

        GuiTheme.drawRect(x + 1, y + 1, width - 2, HEADER_HEIGHT - 2, GuiTheme.PANEL_HEADER_BG);
        GuiTheme.drawHorizontalLine(x + 1, x + width - 2, y + HEADER_HEIGHT - 1, GuiTheme.DIVIDER);

        int dotColor = GuiTheme.colorForStatus(status);
        GuiTheme.drawStatusDot(hx + 1, y + 7, 6, dotColor, status == RngStatus.SOLVING);

        int collapseW = 14;
        int collapseX = x + width - collapseW - 3;
        int collapseY = y + 3;
        boolean collapseHover = mx >= collapseX && mx < collapseX + collapseW && my >= collapseY && my < collapseY + 13;
        GuiTheme.drawButton(font, collapseX, collapseY, collapseW, 13,
            "\u2212", GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            collapseHover, true);
        hitRects.add(new HitRect(collapseX, collapseY, collapseW, 13, "toggle_collapse", null));
        if (collapseHover) {
            pendingTooltip = singleLine(I18n.format("loomoffate.ui.collapse"));
        }

        String titleText = GuiTheme.truncate(font, I18n.format("loomoffate.ui.title"),
            Math.max(20, collapseX - (hx + 11) - 2));
        font.drawStringWithShadow(titleText, hx + 10, y + 6, GuiTheme.TEXT_PRIMARY);

        String statusText = I18n.format(GuiTheme.statusTranslationKey(status));
        int junkCount = controller.getSafeJunkCount();
        String junkStr = I18n.format("loomoffate.ui.junk_count", Integer.valueOf(junkCount));
        int junkBtnW = font.getStringWidth(junkStr) + 8;
        int junkBtnX = x + width - 4 - junkBtnW;
        int junkBtnY = y + 17;
        int junkBtnH = 13;
        boolean junkOpen = controller.isJunkEditorOpen();
        boolean junkHover = mx >= junkBtnX && mx < junkBtnX + junkBtnW && my >= junkBtnY && my < junkBtnY + junkBtnH;

        font.drawStringWithShadow(GuiTheme.truncate(font, statusText, Math.max(24, junkBtnX - hx - 4)),
            hx, y + 19, dotColor);

        int junkFill = junkOpen ? GuiTheme.BTN_PRIMARY_BG : (junkHover ? GuiTheme.BTN_BG_HOVER : GuiTheme.BTN_BG);
        int junkBorder = junkOpen ? GuiTheme.BTN_PRIMARY_BORDER : (junkHover ? GuiTheme.BTN_BORDER_HOVER : GuiTheme.DIVIDER);
        int junkTextColor = junkOpen ? GuiTheme.TEXT_PRIMARY : (junkCount >= 3 ? GuiTheme.TEXT_SECONDARY : GuiTheme.TEXT_RED);
        GuiTheme.drawRect(junkBtnX, junkBtnY, junkBtnW, junkBtnH, junkFill);
        GuiTheme.drawOutline(junkBtnX, junkBtnY, junkBtnW, junkBtnH, junkBorder);
        font.drawString(junkStr, junkBtnX + 4, junkBtnY + 3, junkTextColor, false);
        hitRects.add(new HitRect(junkBtnX, junkBtnY, junkBtnW, junkBtnH, "toggle_junk_editor", null));

        if (junkHover && pendingTooltip == null) {
            pendingTooltip = new ArrayList<String>();
            pendingTooltip.add(TextFormatting.AQUA + "" + TextFormatting.BOLD + I18n.format("loomoffate.junk.title"));
            pendingTooltip.add(TextFormatting.GRAY + I18n.format("loomoffate.junk.open_tooltip"));
        } else if (mx >= hx && mx < junkBtnX && my >= y + 17 && my < y + 30 && pendingTooltip == null) {
            pendingTooltip = new ArrayList<String>();
            pendingTooltip.add(TextFormatting.BOLD + statusText);
            pendingTooltip.add(TextFormatting.GRAY + I18n.format(controller.getStatusDetailKey()));
        }

        int btnY = y + 32;
        int btnH = 17;
        boolean solving = controller.isSolveRunning();
        boolean highlightSolve = status == RngStatus.UNSYNCED || status == RngStatus.DESYNCED || status == RngStatus.NEEDS_REVERIFY;
        boolean solveHover = mx >= hx && mx < hx + innerW && my >= btnY && my < btnY + btnH;

        String solveLabel = solving ? I18n.format("loomoffate.button.cancel") : I18n.format("loomoffate.button.solve");

        int bg = solving ? GuiTheme.BTN_DANGER_BG
            : (status == RngStatus.DESYNCED ? GuiTheme.BTN_DANGER_BG
            : (status == RngStatus.NEEDS_REVERIFY ? GuiTheme.BTN_WARN_BG
            : (highlightSolve ? GuiTheme.BTN_PRIMARY_BG : GuiTheme.BTN_BG)));
        int hbg = solving ? GuiTheme.BTN_DANGER_HOVER
            : (status == RngStatus.DESYNCED ? GuiTheme.BTN_DANGER_HOVER
            : (status == RngStatus.NEEDS_REVERIFY ? GuiTheme.BTN_WARN_HOVER
            : (highlightSolve ? GuiTheme.BTN_PRIMARY_HOVER : GuiTheme.BTN_BG_HOVER)));
        int border = solving ? GuiTheme.BTN_DANGER_BORDER
            : (status == RngStatus.DESYNCED ? GuiTheme.BTN_DANGER_BORDER
            : (status == RngStatus.NEEDS_REVERIFY ? GuiTheme.BTN_WARN_BORDER
            : (highlightSolve ? GuiTheme.BTN_PRIMARY_BORDER : GuiTheme.BTN_BORDER)));

        GuiTheme.drawButton(font, hx, btnY, innerW, btnH, solveLabel, bg, hbg, border, GuiTheme.TEXT_PRIMARY,
            solveHover, true);
        hitRects.add(new HitRect(hx, btnY, innerW, btnH, "solve_or_cancel", null));
    }

    private void renderToolbar(FontRenderer font, int mx, int my, int ty) {
        int hx = x + 4;
        int innerW = width - 8;
        int gap = 3;

        int clearW = Math.min(54, innerW / 2 - 2);
        int padW = innerW - clearW - gap;
        boolean clearHover = mx >= hx && mx < hx + clearW && my >= ty + 2 && my < ty + 16;
        boolean padHover = mx >= hx + clearW + gap && mx < hx + innerW && my >= ty + 2 && my < ty + 16;

        GuiTheme.drawButton(font, hx, ty + 2, clearW, 14,
            I18n.format("loomoffate.button.clear_filter"),
            GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            clearHover, !controller.isFilterEmpty());
        hitRects.add(new HitRect(hx, ty + 2, clearW, 14, "clear_filter", null));

        boolean padOn = controller.isPadComboEnabled();
        String padLabel = I18n.format(
            "loomoffate.button.toggle_pad_combo",
            I18n.format(padOn ? "loomoffate.button.toggle_on" : "loomoffate.button.toggle_off")
        );
        GuiTheme.drawButton(font, hx + clearW + gap, ty + 2, padW, 14,
            padLabel,
            padOn ? GuiTheme.BTN_SUCCESS_BG : GuiTheme.BTN_BG,
            padOn ? GuiTheme.BTN_SUCCESS_HOVER : GuiTheme.BTN_BG_HOVER,
            padOn ? GuiTheme.BTN_SUCCESS_BORDER : GuiTheme.BTN_BORDER,
            GuiTheme.TEXT_PRIMARY,
            padHover, true);
        hitRects.add(new HitRect(hx + clearW + gap, ty + 2, padW, 14, "toggle_pad", null));
        if (padHover) {
            pendingTooltip = singleLine(I18n.format("loomoffate.filter.pad_tooltip"));
        }

        int row2Y = ty + 18;
        int slotsTotalW = 48;
        int maxBtnW = Math.max(46, innerW - slotsTotalW - gap);
        boolean maxHover = mx >= hx && mx < hx + maxBtnW && my >= row2Y && my < row2Y + 14;
        GuiTheme.drawButton(font, hx, row2Y, maxBtnW, 14,
            I18n.format("loomoffate.filter.max_drops", Integer.valueOf(controller.getMaxDrops())),
            GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            maxHover, true);
        hitRects.add(new HitRect(hx, row2Y, maxBtnW, 14, "cycle_max_drops", null));
        if (maxHover) {
            pendingTooltip = singleLine(I18n.format("loomoffate.filter.max_drops_tooltip"));
        }

        int slotStartX = x + width - 4 - slotsTotalW;
        for (int s = 0; s < 3; s++) {
            int sx = slotStartX + s * 16;
            boolean allowed = controller.isSlotAllowed(s);
            boolean sHover = mx >= sx && mx < sx + 15 && my >= row2Y && my < row2Y + 14;
            GuiTheme.drawButton(font, sx, row2Y, 15, 14,
                String.valueOf(s + 1),
                allowed ? GuiTheme.BTN_PRIMARY_BG : GuiTheme.BTN_BG,
                allowed ? GuiTheme.BTN_PRIMARY_HOVER : GuiTheme.BTN_BG_HOVER,
                allowed ? GuiTheme.BTN_PRIMARY_BORDER : GuiTheme.BTN_BORDER,
                allowed ? GuiTheme.TEXT_PRIMARY : GuiTheme.TEXT_MUTED,
                sHover, true);
            hitRects.add(new HitRect(sx, row2Y, 15, 14, "toggle_slot", Integer.valueOf(s)));
            if (sHover) {
                pendingTooltip = singleLine(I18n.format("loomoffate.filter.slot_mask_tooltip"));
            }
        }
    }

    private void renderFilterList(Minecraft mc, FontRenderer font, int mx, int my, int ly, int lh) {
        this.listX = x + 4;
        this.listY = ly;
        this.listW = width - 8;
        this.listH = lh;

        GuiTheme.drawRect(listX, listY, listW, listH, GuiTheme.PANEL_INNER_BG);
        GuiTheme.drawOutline(listX, listY, listW, listH, GuiTheme.DIVIDER);

        List<EnchantmentDef> enchants = controller.getLegalEnchantments();
        List<String> anvilOnly = controller.getAnvilOnlyEnchantments();
        if (!controller.hasEnchantableItem() || enchants.isEmpty()) {
            String msg = I18n.format("loomoffate.filter.no_item");
            String[] lines = msg.split("\\\\n|\\n");
            int startY = listY + (listH - lines.length * (font.FONT_HEIGHT + 2)) / 2;
            for (int i = 0; i < lines.length; i++) {
                GuiTheme.drawCenteredString(font, GuiTheme.truncate(font, lines[i], listW - 8),
                    listX + listW / 2, startY + i * (font.FONT_HEIGHT + 2), GuiTheme.TEXT_MUTED);
            }
            this.maxScroll = 0;
            this.scrollOffset = 0;
            return;
        }

        int rev = controller.getFilterRevision();
        if (rev != this.cachedPreviewRevision) {
            this.cachedPreviewRevision = rev;
            this.rowPreviewCache.clear();
        }

        int approxRowW = listW - 7;
        List<String> anvilWrappedLines = wrapAnvilOnlyLines(font, anvilOnly, Math.max(24, approxRowW - 6));
        int anvilBlockH = anvilOnly.isEmpty() ? 0 : (6 + (font.FONT_HEIGHT + 2) + anvilWrappedLines.size() * (font.FONT_HEIGHT + 1) + 4);

        int contentH = enchants.size() * ROW_HEIGHT + anvilBlockH;
        this.maxScroll = Math.max(0, contentH - (listH - 2));
        this.scrollOffset = GuiTheme.clampInt(this.scrollOffset, 0, this.maxScroll);

        boolean hasScrollbar = maxScroll > 0;
        int rowW = listW - 2 - (hasScrollbar ? 5 : 0);
        int innerX = listX + 1;
        int innerY = listY + 1;
        boolean insideList = mx >= listX && mx < listX + listW && my >= listY && my < listY + listH;

        GuiTheme.enableScissor(mc, innerX, innerY, listW - 2, listH - 2);
        for (int i = 0; i < enchants.size(); i++) {
            EnchantmentDef def = enchants.get(i);
            int ry = innerY + i * ROW_HEIGHT - scrollOffset;
            if (ry + ROW_HEIGHT < innerY || ry > listY + listH) {
                continue;
            }

            int reqLvl = controller.getRequiredLevel(def.id());
            boolean excluded = controller.isExcluded(def.id());
            boolean inConflict = controller.isEnchantmentInConflict(def.id());
            VanillaEnchantSimulator.FilterDiagnostic previewDiag = null;
            boolean wouldConflict = false;
            if (reqLvl == 0 && !excluded && !controller.isFilterEmpty()) {
                previewDiag = rowPreviewCache.get(def.id());
                if (previewDiag == null) {
                    previewDiag = controller.previewCandidateDiagnostic(def.id(), 1);
                    if (previewDiag != null) {
                        rowPreviewCache.put(def.id(), previewDiag);
                    }
                }
                wouldConflict = previewDiag != null && !previewDiag.isFeasible() && previewDiag.involvesEnchantment(def.id());
            }

            boolean rowHover = insideList && mx >= innerX && mx < innerX + rowW && my >= ry && my < ry + ROW_HEIGHT;

            int rowBg = inConflict ? 0x996B2B1C
                : (excluded ? GuiTheme.ROW_BG_EXCLUDE
                : (reqLvl > 0 ? GuiTheme.ROW_BG_WANT
                : (rowHover ? GuiTheme.ROW_BG_HOVER
                : (i % 2 == 0 ? GuiTheme.ROW_BG_EVEN : GuiTheme.ROW_BG_ODD))));
            GuiTheme.drawRect(innerX, ry, rowW, ROW_HEIGHT - 1, rowBg);
            if (inConflict) {
                GuiTheme.drawOutline(innerX, ry, rowW, ROW_HEIGHT - 1, 0xFFE86A42);
            }

            int exW = 14;
            int exX = innerX + rowW - exW - 1;
            int wantW = rowW >= 126 ? 26 : 20;
            int wantX = exX - wantW - 2;
            int btnY = ry + 2;
            int btnH = ROW_HEIGHT - 5;

            boolean exHover = insideList && mx >= exX && mx < exX + exW && my >= btnY && my < btnY + btnH;
            boolean wantHover = insideList && mx >= wantX && mx < wantX + wantW && my >= btnY && my < btnY + btnH;

            String wantLabel = reqLvl > 0
                ? ((inConflict ? "!" : "\u2265") + GuiTheme.toRoman(reqLvl))
                : I18n.format("loomoffate.filter.want");
            int wantBg = inConflict ? 0xFF7D331E : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_BG : GuiTheme.BTN_BG);
            int wantHoverBg = inConflict ? 0xFF9E4228 : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_HOVER : GuiTheme.BTN_BG_HOVER);
            int wantBorder = inConflict ? 0xFFFF865E
                : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_BORDER
                : (wouldConflict ? 0xFF9E5A3C : GuiTheme.BTN_BORDER));
            int wantText = inConflict ? 0xFFFFC2AB
                : (reqLvl > 0 ? GuiTheme.TEXT_GREEN
                : (wouldConflict ? 0xFFD69A80 : GuiTheme.TEXT_SECONDARY));

            GuiTheme.drawButton(font, wantX, btnY, wantW, btnH, wantLabel,
                wantBg, wantHoverBg, wantBorder, wantText, wantHover, true);

            GuiTheme.drawButton(font, exX, btnY, exW, btnH, "\u2715",
                excluded ? GuiTheme.BTN_DANGER_BG : GuiTheme.BTN_BG,
                excluded ? GuiTheme.BTN_DANGER_HOVER : GuiTheme.BTN_BG_HOVER,
                excluded ? GuiTheme.BTN_DANGER_BORDER : GuiTheme.BTN_BORDER,
                excluded ? GuiTheme.TEXT_RED : GuiTheme.TEXT_MUTED,
                exHover, true);

            String rawName = controller.getEnchantmentDisplayName(def);
            String prefix = inConflict ? "! " : "";
            int nameMaxW = Math.max(16, wantX - innerX - 4);
            String truncated = GuiTheme.truncate(font, prefix + rawName, nameMaxW);
            String renderName = excluded ? (TextFormatting.STRIKETHROUGH + truncated) : truncated;
            int nameColor = inConflict ? 0xFFFFA870
                : (excluded ? GuiTheme.TEXT_RED
                : (reqLvl > 0 ? GuiTheme.TEXT_GREEN
                : (wouldConflict ? 0xFFB09A90 : GuiTheme.TEXT_PRIMARY)));
            font.drawString(renderName, innerX + 3, ry + 4, nameColor, false);

            int hitTop = Math.max(ry, innerY);
            int hitBot = Math.min(ry + ROW_HEIGHT - 1, listY + listH - 1);
            if (hitBot > hitTop) {
                hitRects.add(new HitRect(wantX, Math.max(btnY, innerY), wantW,
                    Math.max(1, Math.min(btnY + btnH, hitBot) - Math.max(btnY, innerY)),
                    "row_want", def));
                hitRects.add(new HitRect(exX, Math.max(btnY, innerY), exW,
                    Math.max(1, Math.min(btnY + btnH, hitBot) - Math.max(btnY, innerY)),
                    "row_exclude", def));
                hitRects.add(new HitRect(innerX, hitTop, Math.max(1, wantX - innerX), hitBot - hitTop,
                    "row_body", def));
            }

            if (rowHover && pendingTooltip == null) {
                List<String> tip = new ArrayList<String>();
                tip.add(TextFormatting.AQUA + "" + TextFormatting.BOLD + rawName
                    + TextFormatting.GRAY + " (I\u2013" + GuiTheme.toRoman(def.maxLevel()) + ")");
                if (exHover) {
                    tip.add(TextFormatting.RED + I18n.format("loomoffate.filter.exclude_tooltip"));
                } else {
                    tip.add(TextFormatting.GRAY + I18n.format("loomoffate.filter.want_tooltip"));
                }
                if (inConflict) {
                    tip.addAll(controller.buildDiagnosticTooltip(controller.getCurrentDiagnostic()));
                } else if (wouldConflict && previewDiag != null) {
                    tip.add(TextFormatting.GOLD + I18n.format("loomoffate.filter.preview_conflict_hint",
                        controller.buildDiagnosticSummary(previewDiag)));
                }
                pendingTooltip = tip;
            }
        }

        if (!anvilOnly.isEmpty()) {
            int anvilY = innerY + enchants.size() * ROW_HEIGHT - scrollOffset + 3;
            int anvilEndY = anvilY + anvilBlockH - 3;
            if (anvilEndY >= innerY && anvilY <= listY + listH) {
                GuiTheme.drawHorizontalLine(innerX + 2, innerX + rowW - 3, anvilY, GuiTheme.DIVIDER);
                int textY = anvilY + 4;
                String header = I18n.format("loomoffate.filter.anvil_only_header");
                font.drawString(GuiTheme.truncate(font, header, rowW - 6), innerX + 3, textY, 0xFF8C94B0, false);
                textY += font.FONT_HEIGHT + 2;
                for (int i = 0; i < anvilWrappedLines.size(); i++) {
                    font.drawString(anvilWrappedLines.get(i), innerX + 3, textY, GuiTheme.TEXT_MUTED, false);
                    textY += font.FONT_HEIGHT + 1;
                }
                if (insideList && mx >= innerX && mx < innerX + rowW && my >= anvilY && my <= anvilEndY && pendingTooltip == null) {
                    List<String> tip = new ArrayList<String>();
                    tip.add(TextFormatting.GOLD + "" + TextFormatting.BOLD + header);
                    tip.add(TextFormatting.GRAY + I18n.format("loomoffate.filter.anvil_only_tooltip"));
                    for (int i = 0; i < anvilOnly.size(); i++) {
                        tip.add(TextFormatting.DARK_GRAY + " \u2022 " + TextFormatting.WHITE + anvilOnly.get(i));
                    }
                    pendingTooltip = tip;
                }
            }
        }

        GuiTheme.disableScissor();

        if (hasScrollbar) {
            int barX = listX + listW - 4;
            int barY = listY + 2;
            int barH = listH - 4;
            GuiTheme.drawRect(barX, barY, 2, barH, GuiTheme.SCROLL_TRACK);
            int thumbH = Math.max(14, Math.round(barH * (listH / (float) contentH)));
            int thumbY = barY + Math.round((barH - thumbH) * (scrollOffset / (float) maxScroll));
            GuiTheme.drawRect(barX, thumbY, 2, thumbH, GuiTheme.SCROLL_THUMB);
        }
    }

    private void renderJunkToolbar(FontRenderer font, int mx, int my, int ty) {
        int hx = x + 4;
        int innerW = width - 8;
        int gap = 3;
        int backW = Math.min(62, innerW / 2 - 1);
        int resetW = innerW - backW - gap;

        boolean backHover = mx >= hx && mx < hx + backW && my >= ty + 2 && my < ty + 16;
        GuiTheme.drawButton(font, hx, ty + 2, backW, 14,
            I18n.format("loomoffate.junk.back"),
            GuiTheme.BTN_PRIMARY_BG, GuiTheme.BTN_PRIMARY_HOVER, GuiTheme.BTN_PRIMARY_BORDER, GuiTheme.TEXT_PRIMARY,
            backHover, true);
        hitRects.add(new HitRect(hx, ty + 2, backW, 14, "toggle_junk_editor", null));

        boolean hasCustom = controller.hasCustomJunkRules();
        boolean resetHover = mx >= hx + backW + gap && mx < hx + innerW && my >= ty + 2 && my < ty + 16;
        GuiTheme.drawButton(font, hx + backW + gap, ty + 2, resetW, 14,
            I18n.format("loomoffate.junk.reset"),
            GuiTheme.BTN_WARN_BG, GuiTheme.BTN_WARN_HOVER, GuiTheme.BTN_WARN_BORDER, GuiTheme.TEXT_PRIMARY,
            resetHover, hasCustom);
        hitRects.add(new HitRect(hx + backW + gap, ty + 2, resetW, 14, "junk_reset_defaults", null));
        if (resetHover) {
            pendingTooltip = singleLine(I18n.format("loomoffate.junk.reset_tooltip"));
        }

        String hint = I18n.format("loomoffate.junk.hint");
        font.drawString(GuiTheme.truncate(font, hint, innerW - 2), hx + 1, ty + 21, GuiTheme.TEXT_MUTED, false);
    }

    private void renderJunkList(Minecraft mc, FontRenderer font, int mx, int my, int ly, int lh) {
        this.listX = x + 4;
        this.listY = ly;
        this.listW = width - 8;
        this.listH = lh;

        GuiTheme.drawRect(listX, listY, listW, listH, GuiTheme.PANEL_INNER_BG);
        GuiTheme.drawOutline(listX, listY, listW, listH, GuiTheme.DIVIDER);

        List<LoomOfFateGuiController.JunkListEntry> entries = controller.buildJunkEditorEntries();
        int contentH = entries.size() * JUNK_ROW_HEIGHT;
        this.junkMaxScroll = Math.max(0, contentH - (listH - 2));
        this.junkScrollOffset = GuiTheme.clampInt(this.junkScrollOffset, 0, this.junkMaxScroll);

        boolean hasScrollbar = junkMaxScroll > 0;
        int rowW = listW - 2 - (hasScrollbar ? 5 : 0);
        int innerX = listX + 1;
        int innerY = listY + 1;
        boolean insideList = mx >= listX && mx < listX + listW && my >= listY && my < listY + listH;

        GuiTheme.enableScissor(mc, innerX, innerY, listW - 2, listH - 2);
        for (int i = 0; i < entries.size(); i++) {
            LoomOfFateGuiController.JunkListEntry entry = entries.get(i);
            int ry = innerY + i * JUNK_ROW_HEIGHT - junkScrollOffset;
            if (ry + JUNK_ROW_HEIGHT < innerY || ry > listY + listH) {
                continue;
            }

            JunkItemWhitelist.JunkRuleState st = entry.state();
            boolean rowHover = insideList && mx >= innerX && mx < innerX + rowW && my >= ry && my < ry + JUNK_ROW_HEIGHT;
            int rowBg;
            switch (st) {
                case DEFAULT_ALLOWED:
                case CUSTOM_ALLOWED:
                    rowBg = rowHover ? 0x991F6944 : 0x6616472F;
                    break;
                case PROTECTED_BLOCKED:
                    rowBg = rowHover ? 0x99702833 : 0x664F1B24;
                    break;
                default:
                    rowBg = rowHover ? GuiTheme.ROW_BG_HOVER : (i % 2 == 0 ? GuiTheme.ROW_BG_EVEN : GuiTheme.ROW_BG_ODD);
                    break;
            }
            GuiTheme.drawRect(innerX, ry, rowW, JUNK_ROW_HEIGHT - 1, rowBg);

            if (!entry.iconStack().isEmpty()) {
                RenderHelper.enableGUIStandardItemLighting();
                GlStateManager.enableDepth();
                mc.getRenderItem().renderItemAndEffectIntoGUI(entry.iconStack(), innerX + 2, ry + 1);
                RenderHelper.disableStandardItemLighting();
                GlStateManager.disableLighting();
                GlStateManager.disableDepth();
                GlStateManager.enableBlend();
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            }

            int btnW = rowW >= 132 ? 32 : 26;
            int btnX = innerX + rowW - btnW - 2;
            int btnY = ry + 2;
            int btnH = JUNK_ROW_HEIGHT - 5;
            boolean btnHover = insideList && mx >= btnX && mx < btnX + btnW && my >= btnY && my < btnY + btnH;

            String btnLabel;
            int bBg;
            int bHover;
            int bBorder;
            int bText;
            switch (st) {
                case DEFAULT_ALLOWED:
                    btnLabel = I18n.format("loomoffate.junk.state.default");
                    bBg = GuiTheme.BTN_SUCCESS_BG;
                    bHover = GuiTheme.BTN_SUCCESS_HOVER;
                    bBorder = GuiTheme.BTN_SUCCESS_BORDER;
                    bText = GuiTheme.TEXT_GREEN;
                    break;
                case CUSTOM_ALLOWED:
                    btnLabel = I18n.format("loomoffate.junk.state.custom");
                    bBg = 0xFF1A5A63;
                    bHover = 0xFF237A87;
                    bBorder = 0xFF4AD0E0;
                    bText = GuiTheme.TEXT_PRIMARY;
                    break;
                case PROTECTED_BLOCKED:
                    btnLabel = I18n.format("loomoffate.junk.state.blocked");
                    bBg = GuiTheme.BTN_DANGER_BG;
                    bHover = GuiTheme.BTN_DANGER_HOVER;
                    bBorder = GuiTheme.BTN_DANGER_BORDER;
                    bText = GuiTheme.TEXT_RED;
                    break;
                default:
                    btnLabel = I18n.format("loomoffate.junk.state.add");
                    bBg = GuiTheme.BTN_BG;
                    bHover = GuiTheme.BTN_BG_HOVER;
                    bBorder = GuiTheme.BTN_BORDER;
                    bText = GuiTheme.TEXT_SECONDARY;
                    break;
            }
            GuiTheme.drawButton(font, btnX, btnY, btnW, btnH, btnLabel, bBg, bHover, bBorder, bText, btnHover, true);

            int textX = innerX + 20;
            String countStr = entry.inventoryCount() > 0 ? " \u00d7" + entry.inventoryCount() : "";
            int countW = countStr.isEmpty() ? 0 : font.getStringWidth(countStr);
            int nameMaxW = Math.max(12, btnX - textX - countW - 3);
            String fittedName = GuiTheme.truncate(font, entry.displayName(), nameMaxW);
            int nameColor = st == JunkItemWhitelist.JunkRuleState.PROTECTED_BLOCKED ? GuiTheme.TEXT_RED
                : (st == JunkItemWhitelist.JunkRuleState.NOT_ALLOWED ? GuiTheme.TEXT_SECONDARY : GuiTheme.TEXT_PRIMARY);
            font.drawString(fittedName, textX, ry + 5, nameColor, false);
            if (!countStr.isEmpty()) {
                font.drawString(countStr, btnX - countW - 2, ry + 5, GuiTheme.TEXT_MUTED, false);
            }

            int hitTop = Math.max(ry, innerY);
            int hitBot = Math.min(ry + JUNK_ROW_HEIGHT - 1, listY + listH - 1);
            if (hitBot > hitTop) {
                hitRects.add(new HitRect(innerX, hitTop, rowW, hitBot - hitTop, "junk_toggle_item", entry.itemId()));
            }

            if (rowHover && pendingTooltip == null) {
                List<String> tip = new ArrayList<String>();
                tip.add(TextFormatting.AQUA + "" + TextFormatting.BOLD + entry.displayName());
                tip.add(TextFormatting.DARK_GRAY + entry.itemId());
                String stateDescKey;
                switch (st) {
                    case DEFAULT_ALLOWED: stateDescKey = "loomoffate.junk.desc.default"; break;
                    case CUSTOM_ALLOWED: stateDescKey = "loomoffate.junk.desc.custom"; break;
                    case PROTECTED_BLOCKED: stateDescKey = "loomoffate.junk.desc.blocked"; break;
                    default: stateDescKey = "loomoffate.junk.desc.not_allowed"; break;
                }
                tip.add(TextFormatting.GRAY + I18n.format(stateDescKey));
                pendingTooltip = tip;
            }
        }
        GuiTheme.disableScissor();

        if (hasScrollbar) {
            int barX = listX + listW - 4;
            int barY = listY + 2;
            int barH = listH - 4;
            GuiTheme.drawRect(barX, barY, 2, barH, GuiTheme.SCROLL_TRACK);
            int thumbH = Math.max(14, Math.round(barH * (listH / (float) contentH)));
            int thumbY = barY + Math.round((barH - thumbH) * (junkScrollOffset / (float) junkMaxScroll));
            GuiTheme.drawRect(barX, thumbY, 2, thumbH, GuiTheme.SCROLL_THUMB);
        }
    }

    private void renderJunkFooter(FontRenderer font, int mx, int my, int fy) {
        int hx = x + 4;
        int innerW = width - 8;
        GuiTheme.drawHorizontalLine(x + 1, x + width - 2, fy, GuiTheme.DIVIDER);

        int infoY = fy + 4;
        int infoH = 26;
        GuiTheme.drawRect(hx, infoY, innerW, infoH, GuiTheme.PANEL_INNER_BG);
        GuiTheme.drawOutline(hx, infoY, innerW, infoH, GuiTheme.DIVIDER);

        int totalSafe = controller.getSafeJunkCount();
        int customAdded = controller.getCustomExtraJunkCount();
        int blocked = controller.getProtectedJunkCount();

        String line1 = I18n.format("loomoffate.junk.summary_count", Integer.valueOf(totalSafe));
        String line2 = I18n.format("loomoffate.junk.summary_rules", Integer.valueOf(customAdded), Integer.valueOf(blocked));
        font.drawString(GuiTheme.truncate(font, line1, innerW - 6), hx + 3, infoY + 4,
            totalSafe >= 3 ? GuiTheme.TEXT_GREEN : GuiTheme.TEXT_RED, false);
        font.drawString(GuiTheme.truncate(font, line2, innerW - 6), hx + 3, infoY + 15, GuiTheme.TEXT_SECONDARY, false);

        int btnY = infoY + infoH + 4;
        int btnH = 18;
        boolean doneHover = mx >= hx && mx < hx + innerW && my >= btnY && my < btnY + btnH;
        GuiTheme.drawButton(font, hx, btnY, innerW, btnH,
            I18n.format("loomoffate.junk.back"),
            GuiTheme.BTN_PRIMARY_BG, GuiTheme.BTN_PRIMARY_HOVER, GuiTheme.BTN_PRIMARY_BORDER, GuiTheme.TEXT_PRIMARY,
            doneHover, true);
        hitRects.add(new HitRect(hx, btnY, innerW, btnH, "toggle_junk_editor", null));
    }

    private void renderFooter(FontRenderer font, int mx, int my, int fy) {
        int hx = x + 4;
        int innerW = width - 8;
        GuiTheme.drawHorizontalLine(x + 1, x + width - 2, fy, GuiTheme.DIVIDER);

        int infoY = fy + 4;
        int infoH = 26;
        VanillaEnchantSimulator.FilterDiagnostic diag = controller.getCurrentDiagnostic();
        boolean filterImpossible = diag != null && !diag.isFeasible();
        int infoBorder = filterImpossible
            ? (diag.status() == VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES
                ? GuiTheme.STATUS_NEEDS_REVERIFY
                : GuiTheme.STATUS_DESYNCED)
            : GuiTheme.DIVIDER;
        GuiTheme.drawRect(hx, infoY, innerW, infoH, filterImpossible ? 0xDD28181A : GuiTheme.PANEL_INNER_BG);
        GuiTheme.drawOutline(hx, infoY, innerW, infoH, infoBorder);

        SearchProgress progress = controller.getSearchProgress();
        SearchPlan latestPlan = controller.getLatestSearchPlan();
        SearchPlan activePlan = controller.getActiveHighlightPlan();
        ActionStatusSnapshot dropStatus = controller.getDropStatus();
        ActionStatusSnapshot solveStatus = controller.getSolveStatus();

        boolean infoHover = mx >= hx && mx < hx + innerW && my >= infoY && my < infoY + infoH;

        if (progress.running()) {
            int total = Math.max(1, progress.totalSteps());
            float ratio = GuiTheme.clampFloat(progress.evaluatedSteps() / (float) total, 0.0F, 1.0F);
            String txt = I18n.format("loomoffate.plan.searching",
                Integer.valueOf(progress.evaluatedSteps()), Integer.valueOf(progress.totalSteps()));
            font.drawString(GuiTheme.truncate(font, txt, innerW - 6), hx + 3, infoY + 4, GuiTheme.TEXT_BLUE, false);
            int barY = infoY + 16;
            GuiTheme.drawRect(hx + 3, barY, innerW - 6, 5, 0xFF1A2238);
            GuiTheme.drawRect(hx + 3, barY, Math.round((innerW - 6) * ratio), 5, GuiTheme.STATUS_SOLVING);
        } else if (controller.isSolveRunning() && solveStatus != null) {
            renderActionSnapshotLine(font, hx, infoY, innerW, solveStatus, GuiTheme.TEXT_BLUE);
        } else if (controller.isDropRunning() && dropStatus != null) {
            renderActionSnapshotLine(font, hx, infoY, innerW, dropStatus, GuiTheme.TEXT_GREEN);
        } else if (filterImpossible) {
            String summary = controller.buildDiagnosticSummary(diag);
            int sumColor = diag.status() == VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES
                ? GuiTheme.STATUS_NEEDS_REVERIFY
                : GuiTheme.TEXT_RED;
            font.drawSplitString(summary, hx + 3, infoY + 3, innerW - 6, sumColor);
            if (infoHover) {
                pendingTooltip = controller.buildDiagnosticTooltip(diag);
            }
        } else if (controller.isSearchCompletedWithoutMatch()) {
            String failKey = controller.getSearchFailureKey();
            if (failKey == null || failKey.isEmpty()) {
                failKey = "loomoffate.plan.not_found";
            }
            String failText = I18n.format(failKey);
            font.drawSplitString(failText, hx + 3, infoY + 3, innerW - 6, GuiTheme.TEXT_RED);
            if (infoHover) {
                pendingTooltip = singleLine(TextFormatting.RED + failText);
            }
        } else if (activePlan != null) {
            int slotNum = activePlan.targetSlot() + 1;
            int prePads = controller.getActiveRemainingPrePads();
            int remDrops = controller.getActiveRemainingDrops();
            boolean needsRefresh = controller.isActiveNeedsFinalRefresh();

            String summary;
            int sumColor;
            if (prePads > 0) {
                summary = I18n.format("loomoffate.plan.step_pre_pad", Integer.valueOf(remDrops), Integer.valueOf(slotNum));
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (remDrops > 0 && remDrops < activePlan.dropsRequired()) {
                summary = I18n.format("loomoffate.plan.resume_drops",
                    Integer.valueOf(remDrops), Integer.valueOf(activePlan.dropsRequired()), Integer.valueOf(slotNum));
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (remDrops > 0) {
                summary = I18n.format("loomoffate.plan.drop_then_refresh", Integer.valueOf(remDrops), Integer.valueOf(slotNum));
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (needsRefresh) {
                summary = I18n.format("loomoffate.plan.step_refresh", Integer.valueOf(slotNum));
                sumColor = GuiTheme.TEXT_GOLD;
            } else {
                summary = activePlan.kind() == SearchPlan.PlanKind.CURRENT_TABLE
                    ? I18n.format("loomoffate.plan.current_hit", Integer.valueOf(slotNum))
                    : I18n.format("loomoffate.plan.ready_highlight", Integer.valueOf(slotNum));
                sumColor = GuiTheme.TEXT_GREEN;
            }

            font.drawString(GuiTheme.truncate(font, summary, innerW - 6), hx + 3, infoY + 3, sumColor, false);
            String preview = buildPlanPreviewString(activePlan);
            font.drawString(GuiTheme.truncate(font, preview, innerW - 6), hx + 3, infoY + 14, GuiTheme.TEXT_SECONDARY, false);

            if (infoHover) {
                pendingTooltip = buildPlanTooltipLines(summary, activePlan);
            }
        } else if (latestPlan != null) {
            int slotNum = latestPlan.targetSlot() + 1;
            String summary;
            switch (latestPlan.kind()) {
                case CURRENT_TABLE:
                    summary = I18n.format("loomoffate.plan.current_hit", Integer.valueOf(slotNum));
                    break;
                case DROP_THEN_REFRESH:
                    summary = I18n.format("loomoffate.plan.drop_then_refresh",
                        Integer.valueOf(latestPlan.dropsRequired()), Integer.valueOf(slotNum));
                    break;
                default:
                    summary = I18n.format("loomoffate.plan.pad_and_drop",
                        Integer.valueOf(latestPlan.dropsRequired()), Integer.valueOf(slotNum));
                    break;
            }
            int sumColor = latestPlan.kind() == SearchPlan.PlanKind.CURRENT_TABLE ? GuiTheme.TEXT_GREEN : GuiTheme.TEXT_GOLD;
            font.drawString(GuiTheme.truncate(font, summary, innerW - 6), hx + 3, infoY + 3, sumColor, false);
            String preview = buildPlanPreviewString(latestPlan);
            font.drawString(GuiTheme.truncate(font, preview, innerW - 6), hx + 3, infoY + 14, GuiTheme.TEXT_SECONDARY, false);
            if (infoHover) {
                pendingTooltip = buildPlanTooltipLines(summary, latestPlan);
            }
        } else {
            String hintKey = controller.getRngStatus() == RngStatus.SYNCED
                ? "loomoffate.plan.idle_hint"
                : "loomoffate.plan.idle_unsynced";
            String hint = I18n.format(hintKey);
            font.drawString(GuiTheme.truncate(font, hint, innerW - 6), hx + 3, infoY + 8, GuiTheme.TEXT_MUTED, false);
            if (infoHover) {
                pendingTooltip = singleLine(TextFormatting.GRAY + hint);
            }
        }

        int btnY = infoY + infoH + 4;
        int btnH = 18;
        int gap = 4;
        int searchW = (innerW - gap) / 2;
        int dropW = innerW - searchW - gap;

        boolean searching = controller.isSearching();
        boolean canSearch = searching || controller.canSearch();
        boolean searchHover = mx >= hx && mx < hx + searchW && my >= btnY && my < btnY + btnH;
        GuiTheme.drawButton(font, hx, btnY, searchW, btnH,
            I18n.format(searching ? "loomoffate.button.cancel" : "loomoffate.button.search"),
            searching ? GuiTheme.BTN_DANGER_BG : GuiTheme.BTN_PRIMARY_BG,
            searching ? GuiTheme.BTN_DANGER_HOVER : GuiTheme.BTN_PRIMARY_HOVER,
            searching ? GuiTheme.BTN_DANGER_BORDER : GuiTheme.BTN_PRIMARY_BORDER,
            GuiTheme.TEXT_PRIMARY,
            searchHover, canSearch);
        hitRects.add(new HitRect(hx, btnY, searchW, btnH, "search_or_cancel", null));
        if (searchHover && !searching && !canSearch && filterImpossible && pendingTooltip == null) {
            pendingTooltip = controller.buildDiagnosticTooltip(diag);
        }

        boolean dropping = controller.isDropRunning();
        boolean canDrop = dropping || controller.canStartAutoDrop();
        boolean resuming = !dropping && controller.isResumingPartialDrops();
        int dropX = hx + searchW + gap;
        boolean dropHover = mx >= dropX && mx < dropX + dropW && my >= btnY && my < btnY + btnH;
        String dropLabel = I18n.format(
            dropping ? "loomoffate.button.cancel"
                : (resuming ? "loomoffate.button.resume_drop" : "loomoffate.button.auto_drop")
        );
        GuiTheme.drawButton(font, dropX, btnY, dropW, btnH,
            dropLabel,
            dropping ? GuiTheme.BTN_DANGER_BG : GuiTheme.BTN_SUCCESS_BG,
            dropping ? GuiTheme.BTN_DANGER_HOVER : GuiTheme.BTN_SUCCESS_HOVER,
            dropping ? GuiTheme.BTN_DANGER_BORDER : GuiTheme.BTN_SUCCESS_BORDER,
            GuiTheme.TEXT_PRIMARY,
            dropHover, canDrop);
        hitRects.add(new HitRect(dropX, btnY, dropW, btnH, "drop_or_cancel", null));
        if (dropHover && !dropping && canDrop && pendingTooltip == null) {
            int remDrops = controller.getActionableRemainingDrops();
            int safeJunk = controller.getSafeJunkCount();
            if (safeJunk <= 0) {
                pendingTooltip = singleLine(TextFormatting.RED + I18n.format("loomoffate.button.auto_drop_no_junk_tooltip"));
            } else if (safeJunk < remDrops) {
                pendingTooltip = singleLine(TextFormatting.AQUA + I18n.format(
                    "loomoffate.button.auto_drop_batch_tooltip", Integer.valueOf(safeJunk), Integer.valueOf(remDrops)));
            } else {
                pendingTooltip = singleLine(TextFormatting.GRAY + I18n.format(
                    "loomoffate.button.auto_drop_ready_tooltip", Integer.valueOf(remDrops)));
            }
        }
    }

    private void renderActionSnapshotLine(
        FontRenderer font,
        int hx, int infoY, int innerW,
        ActionStatusSnapshot snap,
        int textColor
    ) {
        String msg = ActionMessages.sidebarText(snap);
        font.drawString(GuiTheme.truncate(font, msg, innerW - 6), hx + 3, infoY + 4, textColor, false);

        int total = Math.max(1, snap.totalCount());
        float ratio = GuiTheme.clampFloat(snap.completedCount() / (float) total, 0.0F, 1.0F);
        int barY = infoY + 16;
        GuiTheme.drawRect(hx + 3, barY, innerW - 6, 5, 0xFF1A2238);
        GuiTheme.drawRect(hx + 3, barY, Math.round((innerW - 6) * ratio), 5, textColor);
    }

    private List<String> buildPlanTooltipLines(String summary, SearchPlan plan) {
        List<String> tip = new ArrayList<String>();
        tip.add(TextFormatting.GOLD + "" + TextFormatting.BOLD + summary);
        if (plan.matchedResult() != null && plan.matchedResult().enchantments() != null) {
            for (int i = 0; i < plan.matchedResult().enchantments().size(); i++) {
                SimulatedEnchantment sim = plan.matchedResult().enchantments().get(i);
                tip.add(TextFormatting.DARK_AQUA + " \u2022 " + TextFormatting.WHITE
                    + controller.formatSimulatedEnchantment(sim));
            }
        }
        return tip;
    }

    private String buildPlanPreviewString(SearchPlan plan) {
        if (plan.matchedResult() == null || plan.matchedResult().enchantments() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plan.matchedResult().enchantments().size(); i++) {
            SimulatedEnchantment sim = plan.matchedResult().enchantments().get(i);
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(controller.formatSimulatedEnchantment(sim));
        }
        return sb.toString();
    }

    private List<String> wrapAnvilOnlyLines(FontRenderer font, List<String> names, int maxWidth) {
        if (names == null || names.isEmpty()) {
            return new ArrayList<String>();
        }
        List<String> lines = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        String sep = " / ";
        for (int i = 0; i < names.size(); i++) {
            String token = names.get(i);
            String candidate = current.length() == 0 ? token : current.toString() + sep + token;
            if (current.length() > 0 && font.getStringWidth(candidate) > maxWidth) {
                lines.add(current.toString());
                current.setLength(0);
                current.append(GuiTheme.truncate(font, token, maxWidth));
            } else {
                current.setLength(0);
                current.append(candidate);
            }
        }
        if (current.length() > 0) {
            lines.add(current.toString());
        }
        return lines;
    }

    private void flushTooltip(FontRenderer font, int mx, int my) {
        if (pendingTooltip != null && !pendingTooltip.isEmpty()) {
            ForgeGuiEvents.drawHoveringTextSafely(pendingTooltip, mx, my, screen.width, screen.height, font);
        }
    }

    public boolean mouseClicked(int mx, int my, int button) {
        if (!containsPoint(mx, my)) {
            return false;
        }
        boolean isRight = button == 1;
        boolean isLeft = button == 0;
        if (!isLeft && !isRight) {
            return true;
        }

        for (int i = hitRects.size() - 1; i >= 0; i--) {
            HitRect hr = hitRects.get(i);
            if (!hr.contains(mx, my)) {
                continue;
            }
            String id = hr.id;
            if ("toggle_collapse".equals(id)) {
                controller.toggleSidebarExpanded();
                recomputeLayout();
                GuiTheme.playClickSound();
            } else if ("toggle_junk_editor".equals(id)) {
                controller.toggleJunkEditor();
                GuiTheme.playClickSound();
            } else if ("junk_reset_defaults".equals(id)) {
                if (controller.hasCustomJunkRules()) {
                    controller.resetJunkWhitelistDefaults();
                    GuiTheme.playClickSound();
                }
            } else if ("junk_toggle_item".equals(id)) {
                controller.toggleJunkItemAllowed((String) hr.payload);
                GuiTheme.playClickSound();
            } else if ("solve_or_cancel".equals(id)) {
                controller.triggerSolveOrCancel();
                GuiTheme.playClickSound();
            } else if ("clear_filter".equals(id)) {
                if (!controller.isFilterEmpty()) {
                    controller.clearFilter();
                    GuiTheme.playClickSound();
                }
            } else if ("toggle_pad".equals(id)) {
                controller.togglePadCombo();
                GuiTheme.playClickSound();
            } else if ("cycle_max_drops".equals(id)) {
                controller.cycleMaxDrops();
                GuiTheme.playClickSound();
            } else if ("toggle_slot".equals(id)) {
                controller.toggleSlotAllowed(((Integer) hr.payload).intValue());
                GuiTheme.playClickSound();
            } else if ("row_want".equals(id)) {
                EnchantmentDef def = (EnchantmentDef) hr.payload;
                controller.cycleRequiredLevel(def.id(), def.maxLevel(), isRight ? -1 : 1);
                GuiTheme.playClickSound();
            } else if ("row_exclude".equals(id)) {
                EnchantmentDef def = (EnchantmentDef) hr.payload;
                controller.toggleExcluded(def.id());
                GuiTheme.playClickSound();
            } else if ("row_body".equals(id)) {
                EnchantmentDef def = (EnchantmentDef) hr.payload;
                if (isRight) {
                    controller.toggleExcluded(def.id());
                } else {
                    controller.cycleRequiredLevel(def.id(), def.maxLevel(), 1);
                }
                GuiTheme.playClickSound();
            } else if ("search_or_cancel".equals(id)) {
                if (controller.isSearching() || controller.canSearch()) {
                    controller.triggerSearchOrCancel();
                    GuiTheme.playClickSound();
                }
            } else if ("drop_or_cancel".equals(id)) {
                if (controller.isDropRunning() || controller.canStartAutoDrop()) {
                    controller.triggerAutoDropOrCancel();
                    GuiTheme.playClickSound();
                }
            }
            return true;
        }
        return true;
    }

    public boolean mouseScrolled(int mx, int my, int dWheel) {
        if (!controller.isSidebarExpanded() || !containsPoint(mx, my)) {
            return false;
        }
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int dir = dWheel > 0 ? -1 : 1;
            if (controller.isJunkEditorOpen()) {
                if (junkMaxScroll > 0) {
                    this.junkScrollOffset = GuiTheme.clampInt(
                        this.junkScrollOffset + dir * JUNK_ROW_HEIGHT * 2, 0, this.junkMaxScroll);
                }
            } else if (maxScroll > 0) {
                this.scrollOffset = GuiTheme.clampInt(
                    this.scrollOffset + dir * ROW_HEIGHT * 2, 0, this.maxScroll);
            }
            return true;
        }
        return false;
    }

    private static List<String> singleLine(String line) {
        List<String> list = new ArrayList<String>(1);
        list.add(line);
        return list;
    }
}
