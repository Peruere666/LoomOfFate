package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.gui.LoomOfFateGuiController;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.EnchantmentMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnchantmentScreen.class)
public abstract class EnchantmentScreenMixin extends AbstractContainerScreen<EnchantmentMenu> {
    protected EnchantmentScreenMixin(EnchantmentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = "init()V", at = @At("TAIL"))
    private void loomoffate$onInit(CallbackInfo ci) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui == null) {
            return;
        }
        EnchantmentScreen self = (EnchantmentScreen) (Object) this;
        gui.onScreenInit(self, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        this.addRenderableWidget(gui.createSidebarWidget(self, this.leftPos, this.topPos, this.imageWidth, this.imageHeight));
    }

    // 紧凑布局可能覆盖附魔选项。先交给父类的侧边栏拦截器，跳过原版附魔按钮。
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void loomoffate$beforeEnchantClick(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (LoomOfFateServices.gui().isPointInsideSidebar(x, y)) {
            cir.setReturnValue(super.mouseClicked(x, y, button));
        }
    }

    @Inject(method = "containerTick()V", at = @At("HEAD"))
    private void loomoffate$onContainerTick(CallbackInfo ci) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui != null) {
            gui.onScreenTick((EnchantmentScreen) (Object) this);
        }
    }

    @Inject(method = "renderBg(Lnet/minecraft/client/gui/GuiGraphics;FII)V", at = @At("TAIL"))
    private void loomoffate$renderSlotHighlight(GuiGraphics graphics, float partialTick, int mouseX, int mouseY, CallbackInfo ci) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui != null) {
            gui.renderSlotHighlight((EnchantmentScreen) (Object) this, graphics);
        }
    }

    @Redirect(
        method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;renderComponentTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V"
        )
    )
    private void loomoffate$augmentSlotTooltip(
        GuiGraphics graphics,
        Font font,
        List<Component> tooltipLines,
        int mouseX,
        int mouseY
    ) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        List<Component> linesToShow = tooltipLines;
        if (gui != null) {
            int slotIndex = resolveHoveredSlot(mouseX, mouseY);
            if (slotIndex >= 0 && slotIndex <= 2) {
                linesToShow = gui.augmentSlotTooltipLines((EnchantmentScreen) (Object) this, slotIndex, tooltipLines);
            }
        }
        graphics.renderComponentTooltip(font, linesToShow, mouseX, mouseY);
    }

    private int resolveHoveredSlot(int mouseX, int mouseY) {
        for (int i = 0; i < 3; i++) {
            if (this.isHovering(60, 14 + 19 * i, 108, 17, mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }
}
