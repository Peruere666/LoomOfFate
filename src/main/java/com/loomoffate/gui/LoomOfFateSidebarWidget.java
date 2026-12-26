package com.loomoffate.gui;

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
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 附魔台右侧（空间不足时自动切换左侧/紧凑宽度）的可折叠自适应侧边栏。
 * 实现 MC 26.4.1 的 {@link Renderable}, {@link GuiEventListener}, {@link NarratableEntry}。
 */
public final class LoomOfFateSidebarWidget implements Renderable, GuiEventListener, NarratableEntry {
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
    private final EnchantmentScreen screen;
    private final int leftPos;
    private final int topPos;
    private final int imageWidth;
    private final int imageHeight;

    private int x;
    private int y;
    private int width;
    private int height;

    // 滚动状态
    private int scrollOffset;
    private int maxScroll;
    private int junkScrollOffset;
    private int junkMaxScroll;

    // 区域矩形缓存（每次绘制/布局计算更新，避免点击错位）
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    // 逐行兼容性预判缓存（仅在筛选/书架/物品变化时失效重算，零帧开销）
    private int cachedPreviewRevision = -1;
    private final Map<String, VanillaEnchantSimulator.FilterDiagnostic> rowPreviewCache = new HashMap<>();

    private final List<HitRect> hitRects = new ArrayList<>();
    private List<Component> pendingTooltip;
    private boolean focused;

    private record HitRect(int x, int y, int w, int h, String id, Object payload) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public LoomOfFateSidebarWidget(
        LoomOfFateGuiController controller,
        EnchantmentScreen screen,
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

    public boolean containsPoint(double mx, double my) {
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
            this.y = Math.clamp(topPos, 2, Math.max(2, sh - COLLAPSED_HEIGHT - 2));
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
        this.height = Math.clamp(desiredH, 152, Math.max(152, sh - 8));
        this.y = Math.clamp(topPos - 4, 4, Math.max(4, sh - this.height - 4));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        recomputeLayout();
        hitRects.clear();
        pendingTooltip = null;

        Font font = screen.getFont();
        int mx = graphics.mouseX();
        int my = graphics.mouseY();

        if (!controller.isSidebarExpanded()) {
            renderCollapsed(graphics, font, mx, my);
            flushTooltip(graphics, font, mx, my);
            return;
        }

        RngStatus status = controller.getRngStatus();
        int accentBorder = switch (status) {
            case DESYNCED -> GuiTheme.STATUS_DESYNCED;
            case NEEDS_REVERIFY -> GuiTheme.STATUS_NEEDS_REVERIFY;
            case SYNCED -> GuiTheme.PANEL_BORDER_ACCENT;
            case SOLVING -> GuiTheme.STATUS_SOLVING;
            default -> GuiTheme.PANEL_BORDER;
        };
        GuiTheme.drawPanel(graphics, x, y, width, height, accentBorder);

        renderHeader(graphics, font, mx, my, status);
        int cursorY = y + HEADER_HEIGHT;

        int footerY = y + height - FOOTER_HEIGHT;
        if (controller.isJunkEditorOpen()) {
            renderJunkToolbar(graphics, font, mx, my, cursorY);
            cursorY += TOOLBAR_HEIGHT;
            renderJunkList(graphics, font, mx, my, cursorY, Math.max(18, footerY - cursorY - 2));
            renderJunkFooter(graphics, font, mx, my, footerY);
        } else {
            renderToolbar(graphics, font, mx, my, cursorY);
            cursorY += TOOLBAR_HEIGHT;
            renderFilterList(graphics, font, mx, my, cursorY, Math.max(18, footerY - cursorY - 2));
            renderFooter(graphics, font, mx, my, footerY);
        }
        flushTooltip(graphics, font, mx, my);
    }

    private void renderCollapsed(GuiGraphicsExtractor graphics, Font font, int mx, int my) {
        boolean hovered = containsPoint(mx, my);
        RngStatus status = controller.getRngStatus();
        int dotColor = GuiTheme.colorForStatus(status);
        int bg = hovered ? GuiTheme.BTN_BG_HOVER : GuiTheme.PANEL_BG;
        int border = hovered ? GuiTheme.BTN_BORDER_HOVER : GuiTheme.PANEL_BORDER_ACCENT;

        graphics.fill(x, y, x + width, y + height, bg);
        graphics.outline(x, y, width, height, border);
        GuiTheme.drawStatusDot(graphics, x + 6, y + 7, 6, dotColor, status == RngStatus.SOLVING);
        graphics.text(font, "LoF", x + 16, y + 6, GuiTheme.TEXT_PRIMARY, true);
        graphics.text(font, "+", x + width - 11, y + 6, GuiTheme.TEXT_SECONDARY, true);

        hitRects.add(new HitRect(x, y, width, height, "toggle_collapse", null));
        if (hovered) {
            pendingTooltip = List.of(
                Component.translatable("loomoffate.ui.title").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                Component.translatable("loomoffate.ui.expand").withStyle(ChatFormatting.GRAY),
                Component.translatable(GuiTheme.statusTranslationKey(status))
                    .withStyle(ChatFormatting.YELLOW)
            );
        }
    }

    private void renderHeader(GuiGraphicsExtractor graphics, Font font, int mx, int my, RngStatus status) {
        int innerW = width - 8;
        int hx = x + 4;

        graphics.fill(x + 1, y + 1, x + width - 1, y + HEADER_HEIGHT - 1, GuiTheme.PANEL_HEADER_BG);
        graphics.horizontalLine(x + 1, x + width - 2, y + HEADER_HEIGHT - 1, GuiTheme.DIVIDER);

        // 第 1 行：状态灯 + 标题 + 折叠按钮
        int dotColor = GuiTheme.colorForStatus(status);
        GuiTheme.drawStatusDot(graphics, hx + 1, y + 7, 6, dotColor, status == RngStatus.SOLVING);

        int collapseW = 14;
        int collapseX = x + width - collapseW - 3;
        int collapseY = y + 3;
        boolean collapseHover = mx >= collapseX && mx < collapseX + collapseW && my >= collapseY && my < collapseY + 13;
        GuiTheme.drawButton(graphics, font, collapseX, collapseY, collapseW, 13,
            Component.literal("−"), GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            collapseHover, true);
        hitRects.add(new HitRect(collapseX, collapseY, collapseW, 13, "toggle_collapse", null));
        if (collapseHover) {
            pendingTooltip = List.of(Component.translatable("loomoffate.ui.collapse"));
        }

        String titleText = GuiTheme.truncate(font, Component.translatable("loomoffate.ui.title").getString(),
            Math.max(20, collapseX - (hx + 11) - 2));
        graphics.text(font, titleText, hx + 10, y + 6, GuiTheme.TEXT_PRIMARY, true);

        // 第 2 行：状态文字 + 可点击「安全杂物: XX」管理按钮
        Component statusText = Component.translatable(GuiTheme.statusTranslationKey(status));
        int junkCount = controller.getSafeJunkCount();
        String junkStr = Component.translatable("loomoffate.ui.junk_count", junkCount).getString();
        int junkBtnW = font.width(junkStr) + 8;
        int junkBtnX = x + width - 4 - junkBtnW;
        int junkBtnY = y + 17;
        int junkBtnH = 13;
        boolean junkOpen = controller.isJunkEditorOpen();
        boolean junkHover = mx >= junkBtnX && mx < junkBtnX + junkBtnW && my >= junkBtnY && my < junkBtnY + junkBtnH;

        graphics.text(font, GuiTheme.truncate(font, statusText.getString(), Math.max(24, junkBtnX - hx - 4)),
            hx, y + 19, dotColor, true);

        int junkFill = junkOpen ? GuiTheme.BTN_PRIMARY_BG : (junkHover ? GuiTheme.BTN_BG_HOVER : GuiTheme.BTN_BG);
        int junkBorder = junkOpen ? GuiTheme.BTN_PRIMARY_BORDER : (junkHover ? GuiTheme.BTN_BORDER_HOVER : GuiTheme.DIVIDER);
        int junkTextColor = junkOpen ? GuiTheme.TEXT_PRIMARY : (junkCount >= 3 ? GuiTheme.TEXT_SECONDARY : GuiTheme.TEXT_RED);
        graphics.fill(junkBtnX, junkBtnY, junkBtnX + junkBtnW, junkBtnY + junkBtnH, junkFill);
        graphics.outline(junkBtnX, junkBtnY, junkBtnW, junkBtnH, junkBorder);
        graphics.text(font, junkStr, junkBtnX + 4, junkBtnY + 3, junkTextColor, false);
        hitRects.add(new HitRect(junkBtnX, junkBtnY, junkBtnW, junkBtnH, "toggle_junk_editor", null));

        if (junkHover && pendingTooltip == null) {
            pendingTooltip = List.of(
                Component.translatable("loomoffate.junk.title").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                Component.translatable("loomoffate.junk.open_tooltip").withStyle(ChatFormatting.GRAY)
            );
        } else if (mx >= hx && mx < junkBtnX && my >= y + 17 && my < y + 30 && pendingTooltip == null) {
            pendingTooltip = List.of(
                statusText.copy().withStyle(ChatFormatting.BOLD),
                Component.translatable(controller.getStatusDetailKey()).withStyle(ChatFormatting.GRAY)
            );
        }

        // 第 3 行：一键求解种子 / 取消
        int btnY = y + 32;
        int btnH = 17;
        boolean solving = controller.isSolveRunning();
        boolean highlightSolve = status == RngStatus.UNSYNCED
            || status == RngStatus.DESYNCED
            || status == RngStatus.NEEDS_REVERIFY;
        boolean solveHover = mx >= hx && mx < hx + innerW && my >= btnY && my < btnY + btnH;

        Component solveLabel = solving
            ? Component.translatable("loomoffate.button.cancel")
            : Component.translatable("loomoffate.button.solve");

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

        GuiTheme.drawButton(graphics, font, hx, btnY, innerW, btnH, solveLabel, bg, hbg, border, GuiTheme.TEXT_PRIMARY,
            solveHover, true);
        hitRects.add(new HitRect(hx, btnY, innerW, btnH, "solve_or_cancel", null));
    }

    private void renderToolbar(GuiGraphicsExtractor graphics, Font font, int mx, int my, int ty) {
        int hx = x + 4;
        int innerW = width - 8;
        int gap = 3;

        // 行 1：清空筛选 + 垫附魔开关
        int clearW = Math.min(54, innerW / 2 - 2);
        int padW = innerW - clearW - gap;
        boolean clearHover = mx >= hx && mx < hx + clearW && my >= ty + 2 && my < ty + 16;
        boolean padHover = mx >= hx + clearW + gap && mx < hx + innerW && my >= ty + 2 && my < ty + 16;

        GuiTheme.drawButton(graphics, font, hx, ty + 2, clearW, 14,
            Component.translatable("loomoffate.button.clear_filter"),
            GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            clearHover, !controller.isFilterEmpty());
        hitRects.add(new HitRect(hx, ty + 2, clearW, 14, "clear_filter", null));

        boolean padOn = controller.isPadComboEnabled();
        Component padLabel = Component.translatable(
            "loomoffate.button.toggle_pad_combo",
            Component.translatable(padOn ? "loomoffate.button.toggle_on" : "loomoffate.button.toggle_off")
        );
        GuiTheme.drawButton(graphics, font, hx + clearW + gap, ty + 2, padW, 14,
            padLabel,
            padOn ? GuiTheme.BTN_SUCCESS_BG : GuiTheme.BTN_BG,
            padOn ? GuiTheme.BTN_SUCCESS_HOVER : GuiTheme.BTN_BG_HOVER,
            padOn ? GuiTheme.BTN_SUCCESS_BORDER : GuiTheme.BTN_BORDER,
            GuiTheme.TEXT_PRIMARY,
            padHover, true);
        hitRects.add(new HitRect(hx + clearW + gap, ty + 2, padW, 14, "toggle_pad", null));
        if (padHover) {
            pendingTooltip = List.of(Component.translatable("loomoffate.filter.pad_tooltip"));
        }

        // 行 2：最大步数上限循环按钮 + 槽位掩码 1/2/3 开关
        int row2Y = ty + 18;
        int slotsTotalW = 48; // 3 个 15px 按钮 + 间隔
        int maxBtnW = Math.max(46, innerW - slotsTotalW - gap);
        boolean maxHover = mx >= hx && mx < hx + maxBtnW && my >= row2Y && my < row2Y + 14;
        GuiTheme.drawButton(graphics, font, hx, row2Y, maxBtnW, 14,
            Component.translatable("loomoffate.filter.max_drops", controller.getMaxDrops()),
            GuiTheme.BTN_BG, GuiTheme.BTN_BG_HOVER, GuiTheme.BTN_BORDER, GuiTheme.TEXT_SECONDARY,
            maxHover, true);
        hitRects.add(new HitRect(hx, row2Y, maxBtnW, 14, "cycle_max_drops", null));
        if (maxHover) {
            pendingTooltip = List.of(Component.translatable("loomoffate.filter.max_drops_tooltip"));
        }

        int slotStartX = x + width - 4 - slotsTotalW;
        for (int s = 0; s < 3; s++) {
            int sx = slotStartX + s * 16;
            boolean allowed = controller.isSlotAllowed(s);
            boolean sHover = mx >= sx && mx < sx + 15 && my >= row2Y && my < row2Y + 14;
            GuiTheme.drawButton(graphics, font, sx, row2Y, 15, 14,
                Component.literal(String.valueOf(s + 1)),
                allowed ? GuiTheme.BTN_PRIMARY_BG : GuiTheme.BTN_BG,
                allowed ? GuiTheme.BTN_PRIMARY_HOVER : GuiTheme.BTN_BG_HOVER,
                allowed ? GuiTheme.BTN_PRIMARY_BORDER : GuiTheme.BTN_BORDER,
                allowed ? GuiTheme.TEXT_PRIMARY : GuiTheme.TEXT_MUTED,
                sHover, true);
            hitRects.add(new HitRect(sx, row2Y, 15, 14, "toggle_slot", s));
            if (sHover) {
                pendingTooltip = List.of(Component.translatable("loomoffate.filter.slot_mask_tooltip"));
            }
        }
    }

    private void renderFilterList(GuiGraphicsExtractor graphics, Font font, int mx, int my, int ly, int lh) {
        this.listX = x + 4;
        this.listY = ly;
        this.listW = width - 8;
        this.listH = lh;

        graphics.fill(listX, listY, listX + listW, listY + listH, GuiTheme.PANEL_INNER_BG);
        graphics.outline(listX, listY, listW, listH, GuiTheme.DIVIDER);

        List<EnchantmentDef> enchants = controller.getLegalEnchantments();
        List<Component> anvilOnly = controller.getAnvilOnlyEnchantments();
        if (!controller.hasEnchantableItem() || enchants.isEmpty()) {
            String msg = Component.translatable("loomoffate.filter.no_item").getString();
            String[] lines = msg.split("\n");
            int startY = listY + (listH - lines.length * (font.lineHeight + 2)) / 2;
            for (int i = 0; i < lines.length; i++) {
                graphics.centeredText(font, GuiTheme.truncate(font, lines[i], listW - 8),
                    listX + listW / 2, startY + i * (font.lineHeight + 2), GuiTheme.TEXT_MUTED);
            }
            this.maxScroll = 0;
            this.scrollOffset = 0;
            return;
        }

        // 筛选/书架/物品变动时清空逐行预判缓存
        int rev = controller.getFilterRevision();
        if (rev != this.cachedPreviewRevision) {
            this.cachedPreviewRevision = rev;
            this.rowPreviewCache.clear();
        }

        int approxRowW = listW - 7;
        List<String> anvilWrappedLines = wrapAnvilOnlyLines(font, anvilOnly, Math.max(24, approxRowW - 6));
        int anvilBlockH = anvilOnly.isEmpty() ? 0 : (6 + (font.lineHeight + 2) + anvilWrappedLines.size() * (font.lineHeight + 1) + 4);

        int contentH = enchants.size() * ROW_HEIGHT + anvilBlockH;
        this.maxScroll = Math.max(0, contentH - (listH - 2));
        this.scrollOffset = Math.clamp(this.scrollOffset, 0, this.maxScroll);

        boolean hasScrollbar = maxScroll > 0;
        int rowW = listW - 2 - (hasScrollbar ? 5 : 0);
        int innerX = listX + 1;
        int innerY = listY + 1;
        boolean insideList = mx >= listX && mx < listX + listW && my >= listY && my < listY + listH;

        graphics.enableScissor(innerX, innerY, listX + listW - 1, listY + listH - 1);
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
                previewDiag = rowPreviewCache.computeIfAbsent(def.id(), id -> controller.previewCandidateDiagnostic(id, 1));
                wouldConflict = previewDiag != null && !previewDiag.isFeasible() && previewDiag.involvesEnchantment(def.id());
            }

            boolean rowHover = insideList && mx >= innerX && mx < innerX + rowW && my >= ry && my < ry + ROW_HEIGHT;

            int rowBg = inConflict ? 0x996B2B1C
                : (excluded ? GuiTheme.ROW_BG_EXCLUDE
                : (reqLvl > 0 ? GuiTheme.ROW_BG_WANT
                : (rowHover ? GuiTheme.ROW_BG_HOVER
                : (i % 2 == 0 ? GuiTheme.ROW_BG_EVEN : GuiTheme.ROW_BG_ODD))));
            graphics.fill(innerX, ry, innerX + rowW, ry + ROW_HEIGHT - 1, rowBg);
            if (inConflict) {
                graphics.outline(innerX, ry, rowW, ROW_HEIGHT - 1, 0xFFE86A42);
            }

            // 右侧两个直观小控件：[想要/≥I] 与 [✕]
            int exW = 14;
            int exX = innerX + rowW - exW - 1;
            int wantW = rowW >= 126 ? 26 : 20;
            int wantX = exX - wantW - 2;
            int btnY = ry + 2;
            int btnH = ROW_HEIGHT - 5;

            boolean exHover = insideList && mx >= exX && mx < exX + exW && my >= btnY && my < btnY + btnH;
            boolean wantHover = insideList && mx >= wantX && mx < wantX + wantW && my >= btnY && my < btnY + btnH;

            Component wantLabel = reqLvl > 0
                ? Component.literal((inConflict ? "!" : "≥") + GuiTheme.toRoman(reqLvl))
                : Component.translatable("loomoffate.filter.want");
            int wantBg = inConflict ? 0xFF7D331E : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_BG : GuiTheme.BTN_BG);
            int wantHoverBg = inConflict ? 0xFF9E4228 : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_HOVER : GuiTheme.BTN_BG_HOVER);
            int wantBorder = inConflict ? 0xFFFF865E
                : (reqLvl > 0 ? GuiTheme.BTN_SUCCESS_BORDER
                : (wouldConflict ? 0xFF9E5A3C : GuiTheme.BTN_BORDER));
            int wantText = inConflict ? 0xFFFFC2AB
                : (reqLvl > 0 ? GuiTheme.TEXT_GREEN
                : (wouldConflict ? 0xFFD69A80 : GuiTheme.TEXT_SECONDARY));

            GuiTheme.drawButton(graphics, font, wantX, btnY, wantW, btnH, wantLabel,
                wantBg, wantHoverBg, wantBorder, wantText, wantHover, true);

            GuiTheme.drawButton(graphics, font, exX, btnY, exW, btnH, Component.literal("✕"),
                excluded ? GuiTheme.BTN_DANGER_BG : GuiTheme.BTN_BG,
                excluded ? GuiTheme.BTN_DANGER_HOVER : GuiTheme.BTN_BG_HOVER,
                excluded ? GuiTheme.BTN_DANGER_BORDER : GuiTheme.BTN_BORDER,
                excluded ? GuiTheme.TEXT_RED : GuiTheme.TEXT_MUTED,
                exHover, true);

            // 附魔原版名称（冲突加 ! 标记，排除使用删除线样式）
            Component rawName = controller.getEnchantmentDisplayName(def);
            String prefix = inConflict ? "! " : "";
            String baseDisplay = prefix + rawName.getString();
            Component styledName = inConflict
                ? Component.literal(baseDisplay).withStyle(ChatFormatting.GOLD)
                : (excluded
                    ? rawName.copy().withStyle(ChatFormatting.STRIKETHROUGH, ChatFormatting.RED)
                    : (reqLvl > 0 ? rawName.copy().withStyle(ChatFormatting.GREEN)
                    : (wouldConflict ? Component.literal(baseDisplay).withStyle(ChatFormatting.GRAY) : rawName)));

            int nameMaxW = Math.max(16, wantX - innerX - 4);
            String truncated = GuiTheme.truncate(font, styledName.getString(), nameMaxW);
            Component renderName = Component.literal(truncated).withStyle(styledName.getStyle());
            int nameColor = inConflict ? 0xFFFFA870
                : (excluded ? GuiTheme.TEXT_RED
                : (reqLvl > 0 ? GuiTheme.TEXT_GREEN
                : (wouldConflict ? 0xFFB09A90 : GuiTheme.TEXT_PRIMARY)));
            graphics.text(font, renderName, innerX + 3, ry + 4, nameColor, false);

            // 仅在可见裁剪区域内登记 hitRect，防止滚出去的行吞掉点击
            int hitTop = Math.max(ry, innerY);
            int hitBot = Math.min(ry + ROW_HEIGHT - 1, listY + listH - 1);
            if (hitBot > hitTop) {
                hitRects.add(new HitRect(wantX, Math.max(btnY, innerY), wantW, Math.max(1, Math.min(btnY + btnH, hitBot) - Math.max(btnY, innerY)),
                    "row_want", def));
                hitRects.add(new HitRect(exX, Math.max(btnY, innerY), exW, Math.max(1, Math.min(btnY + btnH, hitBot) - Math.max(btnY, innerY)),
                    "row_exclude", def));
                hitRects.add(new HitRect(innerX, hitTop, Math.max(1, wantX - innerX), hitBot - hitTop,
                    "row_body", def));
            }

            if (rowHover && pendingTooltip == null) {
                List<Component> tip = new ArrayList<>();
                tip.add(rawName.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                    .append(Component.literal(" (I–" + GuiTheme.toRoman(def.maxLevel()) + ")").withStyle(ChatFormatting.GRAY)));
                if (exHover) {
                    tip.add(Component.translatable("loomoffate.filter.exclude_tooltip").withStyle(ChatFormatting.RED));
                } else {
                    tip.add(Component.translatable("loomoffate.filter.want_tooltip").withStyle(ChatFormatting.GRAY));
                }
                if (inConflict) {
                    tip.addAll(controller.buildDiagnosticTooltip(controller.getCurrentDiagnostic()));
                } else if (wouldConflict && previewDiag != null) {
                    tip.add(Component.translatable("loomoffate.filter.preview_conflict_hint",
                        controller.buildDiagnosticSummary(previewDiag)).withStyle(ChatFormatting.GOLD));
                }
                pendingTooltip = tip;
            }
        }

        // 可滚动列表底部：柔和提示「仅铁砧 / 宝藏（原版附魔台不可直出）」
        if (!anvilOnly.isEmpty()) {
            int anvilY = innerY + enchants.size() * ROW_HEIGHT - scrollOffset + 3;
            int anvilEndY = anvilY + anvilBlockH - 3;
            if (anvilEndY >= innerY && anvilY <= listY + listH) {
                graphics.horizontalLine(innerX + 2, innerX + rowW - 3, anvilY, GuiTheme.DIVIDER);
                int textY = anvilY + 4;
                Component header = Component.translatable("loomoffate.filter.anvil_only_header");
                graphics.text(font, GuiTheme.truncate(font, header.getString(), rowW - 6),
                    innerX + 3, textY, 0xFF8C94B0, false);
                textY += font.lineHeight + 2;
                for (String line : anvilWrappedLines) {
                    graphics.text(font, line, innerX + 3, textY, GuiTheme.TEXT_MUTED, false);
                    textY += font.lineHeight + 1;
                }
                if (insideList && mx >= innerX && mx < innerX + rowW && my >= anvilY && my <= anvilEndY && pendingTooltip == null) {
                    List<Component> tip = new ArrayList<>();
                    tip.add(Component.translatable("loomoffate.filter.anvil_only_header")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                    tip.add(Component.translatable("loomoffate.filter.anvil_only_tooltip")
                        .withStyle(ChatFormatting.GRAY));
                    for (Component name : anvilOnly) {
                        tip.add(Component.literal(" • ").withStyle(ChatFormatting.DARK_GRAY)
                            .append(name.copy().withStyle(ChatFormatting.WHITE)));
                    }
                    pendingTooltip = tip;
                }
            }
        }

        graphics.disableScissor();

        // 右侧细滚动条
        if (hasScrollbar) {
            int barX = listX + listW - 4;
            int barY = listY + 2;
            int barH = listH - 4;
            graphics.fill(barX, barY, barX + 2, barY + barH, GuiTheme.SCROLL_TRACK);
            int thumbH = Math.max(14, Math.round(barH * (listH / (float) contentH)));
            int thumbY = barY + Math.round((barH - thumbH) * (scrollOffset / (float) maxScroll));
            graphics.fill(barX, thumbY, barX + 2, thumbY + thumbH, GuiTheme.SCROLL_THUMB);
        }
    }

    private void renderJunkToolbar(GuiGraphicsExtractor graphics, Font font, int mx, int my, int ty) {
        int hx = x + 4;
        int innerW = width - 8;
        int gap = 3;
        int backW = Math.min(62, innerW / 2 - 1);
        int resetW = innerW - backW - gap;

        boolean backHover = mx >= hx && mx < hx + backW && my >= ty + 2 && my < ty + 16;
        GuiTheme.drawButton(graphics, font, hx, ty + 2, backW, 14,
            Component.translatable("loomoffate.junk.back"),
            GuiTheme.BTN_PRIMARY_BG, GuiTheme.BTN_PRIMARY_HOVER, GuiTheme.BTN_PRIMARY_BORDER, GuiTheme.TEXT_PRIMARY,
            backHover, true);
        hitRects.add(new HitRect(hx, ty + 2, backW, 14, "toggle_junk_editor", null));

        boolean hasCustom = controller.hasCustomJunkRules();
        boolean resetHover = mx >= hx + backW + gap && mx < hx + innerW && my >= ty + 2 && my < ty + 16;
        GuiTheme.drawButton(graphics, font, hx + backW + gap, ty + 2, resetW, 14,
            Component.translatable("loomoffate.junk.reset"),
            GuiTheme.BTN_WARN_BG, GuiTheme.BTN_WARN_HOVER, GuiTheme.BTN_WARN_BORDER, GuiTheme.TEXT_PRIMARY,
            resetHover, hasCustom);
        hitRects.add(new HitRect(hx + backW + gap, ty + 2, resetW, 14, "junk_reset_defaults", null));
        if (resetHover) {
            pendingTooltip = List.of(Component.translatable("loomoffate.junk.reset_tooltip"));
        }

        String hint = Component.translatable("loomoffate.junk.hint").getString();
        graphics.text(font, GuiTheme.truncate(font, hint, innerW - 2), hx + 1, ty + 21, GuiTheme.TEXT_MUTED, false);
    }

    private void renderJunkList(GuiGraphicsExtractor graphics, Font font, int mx, int my, int ly, int lh) {
        this.listX = x + 4;
        this.listY = ly;
        this.listW = width - 8;
        this.listH = lh;

        graphics.fill(listX, listY, listX + listW, listY + listH, GuiTheme.PANEL_INNER_BG);
        graphics.outline(listX, listY, listW, listH, GuiTheme.DIVIDER);

        List<LoomOfFateGuiController.JunkListEntry> entries = controller.buildJunkEditorEntries();
        int contentH = entries.size() * JUNK_ROW_HEIGHT;
        this.junkMaxScroll = Math.max(0, contentH - (listH - 2));
        this.junkScrollOffset = Math.clamp(this.junkScrollOffset, 0, this.junkMaxScroll);

        boolean hasScrollbar = junkMaxScroll > 0;
        int rowW = listW - 2 - (hasScrollbar ? 5 : 0);
        int innerX = listX + 1;
        int innerY = listY + 1;
        boolean insideList = mx >= listX && mx < listX + listW && my >= listY && my < listY + listH;

        graphics.enableScissor(innerX, innerY, listX + listW - 1, listY + listH - 1);
        for (int i = 0; i < entries.size(); i++) {
            LoomOfFateGuiController.JunkListEntry entry = entries.get(i);
            int ry = innerY + i * JUNK_ROW_HEIGHT - junkScrollOffset;
            if (ry + JUNK_ROW_HEIGHT < innerY || ry > listY + listH) {
                continue;
            }

            JunkItemWhitelist.JunkRuleState st = entry.state();
            boolean rowHover = insideList && mx >= innerX && mx < innerX + rowW && my >= ry && my < ry + JUNK_ROW_HEIGHT;
            int rowBg = switch (st) {
                case DEFAULT_ALLOWED, CUSTOM_ALLOWED -> rowHover ? 0x991F6944 : 0x6616472F;
                case PROTECTED_BLOCKED -> rowHover ? 0x99702833 : 0x664F1B24;
                case NOT_ALLOWED -> rowHover ? GuiTheme.ROW_BG_HOVER : (i % 2 == 0 ? GuiTheme.ROW_BG_EVEN : GuiTheme.ROW_BG_ODD);
            };
            graphics.fill(innerX, ry, innerX + rowW, ry + JUNK_ROW_HEIGHT - 1, rowBg);

            if (!entry.iconStack().isEmpty()) {
                graphics.fakeItem(entry.iconStack(), innerX + 2, ry + 1);
            }

            int btnW = rowW >= 132 ? 32 : 26;
            int btnX = innerX + rowW - btnW - 2;
            int btnY = ry + 2;
            int btnH = JUNK_ROW_HEIGHT - 5;
            boolean btnHover = insideList && mx >= btnX && mx < btnX + btnW && my >= btnY && my < btnY + btnH;

            Component btnLabel;
            int bBg;
            int bHover;
            int bBorder;
            int bText;
            switch (st) {
                case DEFAULT_ALLOWED -> {
                    btnLabel = Component.translatable("loomoffate.junk.state.default");
                    bBg = GuiTheme.BTN_SUCCESS_BG;
                    bHover = GuiTheme.BTN_SUCCESS_HOVER;
                    bBorder = GuiTheme.BTN_SUCCESS_BORDER;
                    bText = GuiTheme.TEXT_GREEN;
                }
                case CUSTOM_ALLOWED -> {
                    btnLabel = Component.translatable("loomoffate.junk.state.custom");
                    bBg = 0xFF1A5A63;
                    bHover = 0xFF237A87;
                    bBorder = 0xFF4AD0E0;
                    bText = GuiTheme.TEXT_PRIMARY;
                }
                case PROTECTED_BLOCKED -> {
                    btnLabel = Component.translatable("loomoffate.junk.state.blocked");
                    bBg = GuiTheme.BTN_DANGER_BG;
                    bHover = GuiTheme.BTN_DANGER_HOVER;
                    bBorder = GuiTheme.BTN_DANGER_BORDER;
                    bText = GuiTheme.TEXT_RED;
                }
                default -> {
                    btnLabel = Component.translatable("loomoffate.junk.state.add");
                    bBg = GuiTheme.BTN_BG;
                    bHover = GuiTheme.BTN_BG_HOVER;
                    bBorder = GuiTheme.BTN_BORDER;
                    bText = GuiTheme.TEXT_SECONDARY;
                }
            }
            GuiTheme.drawButton(graphics, font, btnX, btnY, btnW, btnH, btnLabel, bBg, bHover, bBorder, bText, btnHover, true);

            int textX = innerX + 20;
            String countStr = entry.inventoryCount() > 0 ? " ×" + entry.inventoryCount() : "";
            int countW = countStr.isEmpty() ? 0 : font.width(countStr);
            int nameMaxW = Math.max(12, btnX - textX - countW - 3);
            String fittedName = GuiTheme.truncate(font, entry.displayName().getString(), nameMaxW);
            int nameColor = st == JunkItemWhitelist.JunkRuleState.PROTECTED_BLOCKED ? GuiTheme.TEXT_RED
                : (st == JunkItemWhitelist.JunkRuleState.NOT_ALLOWED ? GuiTheme.TEXT_SECONDARY : GuiTheme.TEXT_PRIMARY);
            graphics.text(font, fittedName, textX, ry + 5, nameColor, false);
            if (!countStr.isEmpty()) {
                graphics.text(font, countStr, btnX - countW - 2, ry + 5, GuiTheme.TEXT_MUTED, false);
            }

            int hitTop = Math.max(ry, innerY);
            int hitBot = Math.min(ry + JUNK_ROW_HEIGHT - 1, listY + listH - 1);
            if (hitBot > hitTop) {
                hitRects.add(new HitRect(innerX, hitTop, rowW, hitBot - hitTop, "junk_toggle_item", entry.itemId()));
            }

            if (rowHover && pendingTooltip == null) {
                List<Component> tip = new ArrayList<>();
                tip.add(entry.displayName().copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
                tip.add(Component.literal(entry.itemId()).withStyle(ChatFormatting.DARK_GRAY));
                String stateDescKey = switch (st) {
                    case DEFAULT_ALLOWED -> "loomoffate.junk.desc.default";
                    case CUSTOM_ALLOWED -> "loomoffate.junk.desc.custom";
                    case PROTECTED_BLOCKED -> "loomoffate.junk.desc.blocked";
                    case NOT_ALLOWED -> "loomoffate.junk.desc.not_allowed";
                };
                tip.add(Component.translatable(stateDescKey).withStyle(ChatFormatting.GRAY));
                pendingTooltip = tip;
            }
        }
        graphics.disableScissor();

        if (hasScrollbar) {
            int barX = listX + listW - 4;
            int barY = listY + 2;
            int barH = listH - 4;
            graphics.fill(barX, barY, barX + 2, barY + barH, GuiTheme.SCROLL_TRACK);
            int thumbH = Math.max(14, Math.round(barH * (listH / (float) contentH)));
            int thumbY = barY + Math.round((barH - thumbH) * (junkScrollOffset / (float) junkMaxScroll));
            graphics.fill(barX, thumbY, barX + 2, thumbY + thumbH, GuiTheme.SCROLL_THUMB);
        }
    }

    private void renderJunkFooter(GuiGraphicsExtractor graphics, Font font, int mx, int my, int fy) {
        int hx = x + 4;
        int innerW = width - 8;
        graphics.horizontalLine(x + 1, x + width - 2, fy, GuiTheme.DIVIDER);

        int infoY = fy + 4;
        int infoH = 26;
        graphics.fill(hx, infoY, hx + innerW, infoY + infoH, GuiTheme.PANEL_INNER_BG);
        graphics.outline(hx, infoY, innerW, infoH, GuiTheme.DIVIDER);

        int totalSafe = controller.getSafeJunkCount();
        int customAdded = controller.getCustomExtraJunkCount();
        int blocked = controller.getProtectedJunkCount();

        String line1 = Component.translatable("loomoffate.junk.summary_count", totalSafe).getString();
        String line2 = Component.translatable("loomoffate.junk.summary_rules", customAdded, blocked).getString();
        graphics.text(font, GuiTheme.truncate(font, line1, innerW - 6), hx + 3, infoY + 4,
            totalSafe >= 3 ? GuiTheme.TEXT_GREEN : GuiTheme.TEXT_RED, false);
        graphics.text(font, GuiTheme.truncate(font, line2, innerW - 6), hx + 3, infoY + 15, GuiTheme.TEXT_SECONDARY, false);

        int btnY = infoY + infoH + 4;
        int btnH = 18;
        boolean doneHover = mx >= hx && mx < hx + innerW && my >= btnY && my < btnY + btnH;
        GuiTheme.drawButton(graphics, font, hx, btnY, innerW, btnH,
            Component.translatable("loomoffate.junk.back"),
            GuiTheme.BTN_PRIMARY_BG, GuiTheme.BTN_PRIMARY_HOVER, GuiTheme.BTN_PRIMARY_BORDER, GuiTheme.TEXT_PRIMARY,
            doneHover, true);
        hitRects.add(new HitRect(hx, btnY, innerW, btnH, "toggle_junk_editor", null));
    }

    private void renderFooter(GuiGraphicsExtractor graphics, Font font, int mx, int my, int fy) {
        int hx = x + 4;
        int innerW = width - 8;
        graphics.horizontalLine(x + 1, x + width - 2, fy, GuiTheme.DIVIDER);

        int infoY = fy + 4;
        int infoH = 26;
        VanillaEnchantSimulator.FilterDiagnostic diag = controller.getCurrentDiagnostic();
        boolean filterImpossible = diag != null && !diag.isFeasible();
        int infoBorder = filterImpossible
            ? (diag.status() == VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES
                ? GuiTheme.STATUS_NEEDS_REVERIFY
                : GuiTheme.STATUS_DESYNCED)
            : GuiTheme.DIVIDER;
        graphics.fill(hx, infoY, hx + innerW, infoY + infoH, filterImpossible ? 0xDD28181A : GuiTheme.PANEL_INNER_BG);
        graphics.outline(hx, infoY, innerW, infoH, infoBorder);

        SearchProgress progress = controller.getSearchProgress();
        SearchPlan latestPlan = controller.getLatestSearchPlan();
        SearchPlan activePlan = controller.getActiveHighlightPlan();
        ActionStatusSnapshot dropStatus = controller.getDropStatus();
        ActionStatusSnapshot solveStatus = controller.getSolveStatus();

        boolean infoHover = mx >= hx && mx < hx + innerW && my >= infoY && my < infoY + infoH;

        if (progress.running()) {
            int total = Math.max(1, progress.totalSteps());
            float ratio = Math.clamp(progress.evaluatedSteps() / (float) total, 0.0f, 1.0f);
            String txt = Component.translatable("loomoffate.plan.searching",
                progress.evaluatedSteps(), progress.totalSteps()).getString();
            graphics.text(font, GuiTheme.truncate(font, txt, innerW - 6), hx + 3, infoY + 4, GuiTheme.TEXT_BLUE, false);
            int barY = infoY + 16;
            graphics.fill(hx + 3, barY, hx + innerW - 3, barY + 5, 0xFF1A2238);
            graphics.fill(hx + 3, barY, hx + 3 + Math.round((innerW - 6) * ratio), barY + 5, GuiTheme.STATUS_SOLVING);
        } else if (controller.isSolveRunning() && solveStatus != null) {
            renderActionSnapshotLine(graphics, font, hx, infoY, innerW, solveStatus, GuiTheme.TEXT_BLUE);
        } else if (controller.isDropRunning() && dropStatus != null) {
            renderActionSnapshotLine(graphics, font, hx, infoY, innerW, dropStatus, GuiTheme.TEXT_GREEN);
        } else if (filterImpossible) {
            Component summary = controller.buildDiagnosticSummary(diag);
            int sumColor = diag.status() == VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES
                ? GuiTheme.STATUS_NEEDS_REVERIFY
                : GuiTheme.TEXT_RED;
            graphics.textWithWordWrap(font, Component.literal(summary.getString()),
                hx + 3, infoY + 3, innerW - 6, sumColor, false);
            if (infoHover) {
                pendingTooltip = controller.buildDiagnosticTooltip(diag);
            }
        } else if (controller.isSearchCompletedWithoutMatch()) {
            String failKey = controller.getSearchFailureKey();
            if (failKey == null || failKey.isEmpty()) {
                failKey = "loomoffate.plan.not_found";
            }
            Component failComp = Component.translatable(failKey);
            graphics.textWithWordWrap(font, Component.literal(failComp.getString()), hx + 3, infoY + 3, innerW - 6, GuiTheme.TEXT_RED, false);
            if (infoHover) {
                pendingTooltip = List.of(failComp.copy().withStyle(ChatFormatting.RED));
            }
        } else if (activePlan != null) {
            int slotNum = activePlan.targetSlot() + 1;
            int prePads = controller.getActiveRemainingPrePads();
            int remDrops = controller.getActiveRemainingDrops();
            boolean needsRefresh = controller.isActiveNeedsFinalRefresh();

            Component summary;
            int sumColor;
            if (prePads > 0) {
                summary = Component.translatable("loomoffate.plan.step_pre_pad", remDrops, slotNum);
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (remDrops > 0 && remDrops < activePlan.dropsRequired()) {
                summary = Component.translatable("loomoffate.plan.resume_drops", remDrops, activePlan.dropsRequired(), slotNum);
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (remDrops > 0) {
                summary = Component.translatable("loomoffate.plan.drop_then_refresh", remDrops, slotNum);
                sumColor = GuiTheme.TEXT_GOLD;
            } else if (needsRefresh) {
                summary = Component.translatable("loomoffate.plan.step_refresh", slotNum);
                sumColor = GuiTheme.TEXT_GOLD;
            } else {
                summary = activePlan.kind() == SearchPlan.PlanKind.CURRENT_TABLE
                    ? Component.translatable("loomoffate.plan.current_hit", slotNum)
                    : Component.translatable("loomoffate.plan.ready_highlight", slotNum);
                sumColor = GuiTheme.TEXT_GREEN;
            }

            graphics.text(font, GuiTheme.truncate(font, summary.getString(), innerW - 6), hx + 3, infoY + 3, sumColor, false);
            String preview = buildPlanPreviewString(activePlan);
            graphics.text(font, GuiTheme.truncate(font, preview, innerW - 6), hx + 3, infoY + 14, GuiTheme.TEXT_SECONDARY, false);

            if (infoHover) {
                pendingTooltip = buildPlanTooltipLines(summary, activePlan);
            }
        } else if (latestPlan != null) {
            int slotNum = latestPlan.targetSlot() + 1;
            Component summary = switch (latestPlan.kind()) {
                case CURRENT_TABLE -> Component.translatable("loomoffate.plan.current_hit", slotNum);
                case DROP_THEN_REFRESH -> Component.translatable("loomoffate.plan.drop_then_refresh", latestPlan.dropsRequired(), slotNum);
                case PAD_AND_DROP -> Component.translatable("loomoffate.plan.pad_and_drop", latestPlan.dropsRequired(), slotNum);
            };
            int sumColor = latestPlan.kind() == SearchPlan.PlanKind.CURRENT_TABLE ? GuiTheme.TEXT_GREEN : GuiTheme.TEXT_GOLD;
            graphics.text(font, GuiTheme.truncate(font, summary.getString(), innerW - 6), hx + 3, infoY + 3, sumColor, false);

            String preview = buildPlanPreviewString(latestPlan);
            graphics.text(font, GuiTheme.truncate(font, preview, innerW - 6), hx + 3, infoY + 14, GuiTheme.TEXT_SECONDARY, false);

            if (infoHover) {
                pendingTooltip = buildPlanTooltipLines(summary, latestPlan);
            }
        } else {
            String hintKey = controller.getRngStatus() == RngStatus.SYNCED
                ? "loomoffate.plan.idle_hint"
                : "loomoffate.plan.idle_unsynced";
            Component hint = Component.translatable(hintKey);
            graphics.text(font, GuiTheme.truncate(font, hint.getString(), innerW - 6), hx + 3, infoY + 8, GuiTheme.TEXT_MUTED, false);
            if (infoHover) {
                pendingTooltip = List.of(hint.copy().withStyle(ChatFormatting.GRAY));
            }
        }

        // 底部双按钮：搜索目标 + 自动丢物推进
        int btnY = infoY + infoH + 4;
        int btnH = 18;
        int gap = 4;
        int searchW = (innerW - gap) / 2;
        int dropW = innerW - searchW - gap;

        boolean searching = controller.isSearching();
        boolean canSearch = searching || controller.canSearch();
        boolean searchHover = mx >= hx && mx < hx + searchW && my >= btnY && my < btnY + btnH;
        GuiTheme.drawButton(graphics, font, hx, btnY, searchW, btnH,
            Component.translatable(searching ? "loomoffate.button.cancel" : "loomoffate.button.search"),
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
        Component dropLabel = Component.translatable(
            dropping ? "loomoffate.button.cancel"
                : (resuming ? "loomoffate.button.resume_drop" : "loomoffate.button.auto_drop")
        );
        GuiTheme.drawButton(graphics, font, dropX, btnY, dropW, btnH,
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
                pendingTooltip = List.of(Component.translatable("loomoffate.button.auto_drop_no_junk_tooltip")
                    .withStyle(ChatFormatting.RED));
            } else if (safeJunk < remDrops) {
                pendingTooltip = List.of(Component.translatable("loomoffate.button.auto_drop_batch_tooltip", safeJunk, remDrops)
                    .withStyle(ChatFormatting.AQUA));
            } else {
                pendingTooltip = List.of(Component.translatable("loomoffate.button.auto_drop_ready_tooltip", remDrops)
                    .withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private void renderActionSnapshotLine(
        GuiGraphicsExtractor graphics,
        Font font,
        int hx, int infoY, int innerW,
        ActionStatusSnapshot snap,
        int textColor
    ) {
        String msg = snap.messageKey() != null
            ? Component.translatable(snap.messageKey(), snap.messageArgs() != null ? snap.messageArgs() : new Object[0]).getString()
            : snap.phase().name();
        graphics.text(font, GuiTheme.truncate(font, msg, innerW - 6), hx + 3, infoY + 4, textColor, false);

        int total = Math.max(1, snap.totalCount());
        float ratio = Math.clamp(snap.completedCount() / (float) total, 0.0f, 1.0f);
        int barY = infoY + 16;
        graphics.fill(hx + 3, barY, hx + innerW - 3, barY + 5, 0xFF1A2238);
        graphics.fill(hx + 3, barY, hx + 3 + Math.round((innerW - 6) * ratio), barY + 5, textColor);
    }

    private List<Component> buildPlanTooltipLines(Component summary, SearchPlan plan) {
        List<Component> tip = new ArrayList<>();
        tip.add(summary.copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        if (plan.matchedResult() != null && plan.matchedResult().enchantments() != null) {
            for (SimulatedEnchantment sim : plan.matchedResult().enchantments()) {
                tip.add(Component.literal(" • ").withStyle(ChatFormatting.DARK_AQUA)
                    .append(controller.formatSimulatedEnchantment(sim).copy().withStyle(ChatFormatting.WHITE)));
            }
        }
        return tip;
    }

    private String buildPlanPreviewString(SearchPlan plan) {
        if (plan.matchedResult() == null || plan.matchedResult().enchantments() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (SimulatedEnchantment sim : plan.matchedResult().enchantments()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(controller.formatSimulatedEnchantment(sim).getString());
        }
        return sb.toString();
    }

    private List<String> wrapAnvilOnlyLines(Font font, List<Component> names, int maxWidth) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String sep = " / ";
        for (Component comp : names) {
            String token = comp.getString();
            String candidate = current.isEmpty() ? token : current + sep + token;
            if (!current.isEmpty() && font.width(candidate) > maxWidth) {
                lines.add(current.toString());
                current.setLength(0);
                current.append(GuiTheme.truncate(font, token, maxWidth));
            } else {
                current.setLength(0);
                current.append(candidate);
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private void flushTooltip(GuiGraphicsExtractor graphics, Font font, int mx, int my) {
        if (pendingTooltip != null && !pendingTooltip.isEmpty()) {
            graphics.setComponentTooltipForNextFrame(font, pendingTooltip, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (!containsPoint(mx, my)) {
            return false;
        }
        boolean isRight = event.isRightMouse();
        boolean isLeft = event.isLeftMouse();
        if (!isLeft && !isRight) {
            return true;
        }

        // 从后往前检查（优先命中具体小按钮）
        for (int i = hitRects.size() - 1; i >= 0; i--) {
            HitRect hr = hitRects.get(i);
            if (!hr.contains(mx, my)) {
                continue;
            }
            switch (hr.id()) {
                case "toggle_collapse" -> {
                    controller.toggleSidebarExpanded();
                    recomputeLayout();
                    GuiTheme.playClickSound();
                }
                case "toggle_junk_editor" -> {
                    controller.toggleJunkEditor();
                    GuiTheme.playClickSound();
                }
                case "junk_reset_defaults" -> {
                    if (controller.hasCustomJunkRules()) {
                        controller.resetJunkWhitelistDefaults();
                        GuiTheme.playClickSound();
                    }
                }
                case "junk_toggle_item" -> {
                    controller.toggleJunkItemAllowed((String) hr.payload());
                    GuiTheme.playClickSound();
                }
                case "solve_or_cancel" -> {
                    controller.triggerSolveOrCancel();
                    GuiTheme.playClickSound();
                }
                case "clear_filter" -> {
                    if (!controller.isFilterEmpty()) {
                        controller.clearFilter();
                        GuiTheme.playClickSound();
                    }
                }
                case "toggle_pad" -> {
                    controller.togglePadCombo();
                    GuiTheme.playClickSound();
                }
                case "cycle_max_drops" -> {
                    controller.cycleMaxDrops();
                    GuiTheme.playClickSound();
                }
                case "toggle_slot" -> {
                    controller.toggleSlotAllowed((Integer) hr.payload());
                    GuiTheme.playClickSound();
                }
                case "row_want" -> {
                    EnchantmentDef def = (EnchantmentDef) hr.payload();
                    controller.cycleRequiredLevel(def.id(), def.maxLevel(), isRight ? -1 : 1);
                    GuiTheme.playClickSound();
                }
                case "row_exclude" -> {
                    EnchantmentDef def = (EnchantmentDef) hr.payload();
                    controller.toggleExcluded(def.id());
                    GuiTheme.playClickSound();
                }
                case "row_body" -> {
                    EnchantmentDef def = (EnchantmentDef) hr.payload();
                    if (isRight) {
                        controller.toggleExcluded(def.id());
                    } else {
                        controller.cycleRequiredLevel(def.id(), def.maxLevel(), 1);
                    }
                    GuiTheme.playClickSound();
                }
                case "search_or_cancel" -> {
                    if (controller.isSearching() || controller.canSearch()) {
                        controller.triggerSearchOrCancel();
                        GuiTheme.playClickSound();
                    }
                }
                case "drop_or_cancel" -> {
                    if (controller.isDropRunning() || controller.canStartAutoDrop()) {
                        controller.triggerAutoDropOrCancel();
                        GuiTheme.playClickSound();
                    }
                }
                default -> {}
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!controller.isSidebarExpanded() || !containsPoint(mouseX, mouseY)) {
            return false;
        }
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            if (controller.isJunkEditorOpen()) {
                if (junkMaxScroll > 0) {
                    int step = (int) Math.round(-scrollY * JUNK_ROW_HEIGHT * 2);
                    this.junkScrollOffset = Math.clamp(this.junkScrollOffset + step, 0, this.junkMaxScroll);
                }
            } else if (maxScroll > 0) {
                int step = (int) Math.round(-scrollY * ROW_HEIGHT * 2);
                this.scrollOffset = Math.clamp(this.scrollOffset + step, 0, this.maxScroll);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return false;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return containsPoint(mouseX, mouseY);
    }

    @Override
    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    @Override
    public boolean isFocused() {
        return focused;
    }

    @Override
    public ScreenRectangle getRectangle() {
        return new ScreenRectangle(x, y, width, height);
    }

    @Override
    public NarrationPriority narrationPriority(NarrationTrigger trigger) {
        return focused ? NarrationPriority.FOCUSED : NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("loomoffate.ui.title"));
    }
}
