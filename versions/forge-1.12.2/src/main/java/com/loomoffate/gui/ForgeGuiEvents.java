package com.loomoffate.gui;

import com.loomoffate.LoomOfFateServices;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiEnchantment;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.client.event.GuiContainerEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Mouse;

/**
 * Zero-Mixin Forge 1.12.2 GUI event bridge for sidebar rendering, input, slot highlights, and tooltip augmentation.
 */
public final class ForgeGuiEvents {
    private static boolean drawingAugmentedTooltip;

    private LoomOfFateSidebarWidget activeSidebar;
    private final Set<Integer> sidebarButtons = new HashSet<>();

    public static void drawHoveringTextSafely(
        List<String> lines,
        int mouseX,
        int mouseY,
        int screenWidth,
        int screenHeight,
        FontRenderer font
    ) {
        if (lines == null || lines.isEmpty() || font == null) {
            return;
        }
        drawingAugmentedTooltip = true;
        try {
            GuiUtils.drawHoveringText(lines, mouseX, mouseY, screenWidth, screenHeight, -1, font);
        } finally {
            drawingAugmentedTooltip = false;
        }
    }

    @SubscribeEvent
    public void onInitGui(GuiScreenEvent.InitGuiEvent.Post event) {
        sidebarButtons.clear();
        if (!(event.getGui() instanceof GuiEnchantment)) {
            this.activeSidebar = null;
            return;
        }
        GuiEnchantment screen = (GuiEnchantment) event.getGui();
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui == null) {
            return;
        }
        int left = screen.getGuiLeft();
        int top = screen.getGuiTop();
        int w = screen.getXSize();
        int h = screen.getYSize();
        gui.onScreenInit(screen, left, top, w, h);
        this.activeSidebar = gui.createSidebarWidget(screen, left, top, w, h);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen instanceof GuiEnchantment) {
            LoomOfFateGuiController gui = LoomOfFateServices.gui();
            if (gui != null) {
                gui.onScreenTick((GuiEnchantment) mc.currentScreen);
            }
        }
    }

    @SubscribeEvent
    public void onDrawForeground(GuiContainerEvent.DrawForeground event) {
        if (!(event.getGuiContainer() instanceof GuiEnchantment)) {
            return;
        }
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui != null) {
            gui.renderSlotHighlight((GuiEnchantment) event.getGuiContainer());
        }
    }

    @SubscribeEvent
    public void onDrawScreenPost(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.getGui() instanceof GuiEnchantment)) {
            return;
        }
        GuiEnchantment screen = (GuiEnchantment) event.getGui();
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui == null) {
            return;
        }
        if (this.activeSidebar == null) {
            this.activeSidebar = gui.createSidebarWidget(
                screen, screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()
            );
        }
        this.activeSidebar.render(event.getMouseX(), event.getMouseY(), event.getRenderPartialTicks());
    }

    @SubscribeEvent
    public void onMouseInputPre(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (!(event.getGui() instanceof GuiEnchantment)) {
            return;
        }
        GuiEnchantment screen = (GuiEnchantment) event.getGui();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return;
        }
        // GuiScreen.handleInput can drain more queued events after a button closes the window.
        if (mc.currentScreen != screen || mc.player == null || mc.player.openContainer != screen.inventorySlots) {
            event.setCanceled(true);
            return;
        }
        if (activeSidebar == null) {
            return;
        }
        int mx = Mouse.getEventX() * screen.width / mc.displayWidth;
        int my = screen.height - Mouse.getEventY() * screen.height / mc.displayHeight - 1;
        boolean inside = activeSidebar.containsPoint(mx, my);
        int button = Mouse.getEventButton();
        if (button >= 0) {
            if (Mouse.getEventButtonState()) {
                sidebarButtons.remove(button);
                if (inside) {
                    sidebarButtons.add(button);
                    event.setCanceled(true);
                    activeSidebar.mouseClicked(mx, my, button);
                }
            } else if (sidebarButtons.remove(button) || inside) {
                event.setCanceled(true);
            }
            return;
        }

        int dWheel = Mouse.getEventDWheel();
        if (!sidebarButtons.isEmpty() || (inside && dWheel != 0 && activeSidebar.mouseScrolled(mx, my, dWheel))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
        if (drawingAugmentedTooltip) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !(mc.currentScreen instanceof GuiEnchantment)) {
            return;
        }
        if (!event.getStack().isEmpty()) {
            return;
        }
        GuiEnchantment screen = (GuiEnchantment) mc.currentScreen;
        int mx = event.getX();
        int my = event.getY();
        if (this.activeSidebar != null && this.activeSidebar.containsPoint(mx, my)) {
            return;
        }

        int slotIndex = resolveHoveredSlot(screen, mx, my);
        if (slotIndex < 0 || slotIndex > 2) {
            return;
        }

        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui == null) {
            return;
        }
        List<String> vanillaLines = event.getLines();
        List<String> augmented = gui.augmentSlotTooltipLines(screen, slotIndex, vanillaLines);
        if (augmented == null || augmented == vanillaLines) {
            return;
        }

        event.setCanceled(true);
        ScaledResolution sr = new ScaledResolution(mc);
        int sw = event.getScreenWidth() > 0 ? event.getScreenWidth() : sr.getScaledWidth();
        int sh = event.getScreenHeight() > 0 ? event.getScreenHeight() : sr.getScaledHeight();
        FontRenderer font = event.getFontRenderer() != null ? event.getFontRenderer() : mc.fontRenderer;
        drawingAugmentedTooltip = true;
        try {
            GuiUtils.drawHoveringText(augmented, mx, my, sw, sh, event.getMaxWidth(), font);
        } finally {
            drawingAugmentedTooltip = false;
        }
    }

    private static int resolveHoveredSlot(GuiEnchantment screen, int mx, int my) {
        int left = screen.getGuiLeft();
        int top = screen.getGuiTop();
        for (int i = 0; i < 3; i++) {
            int sx = left + 60;
            int sy = top + 14 + 19 * i;
            if (mx >= sx && mx < sx + 108 && my >= sy && my < sy + 17) {
                return i;
            }
        }
        return -1;
    }
}
