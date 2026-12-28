package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.gui.LoomOfFateGuiController;
import com.loomoffate.gui.LoomOfFateSidebarWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/**
 * 防止玩家手持物品点击附魔台外部的 LoomOfFate 侧边栏时被原版判定为“点击容器外部”而误丢出物品。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
    @Shadow private SlotWidget lastClickSlotWidget;
    @Unique private final Set<Integer> loomoffate$sidebarButtons = new HashSet<>();

    // 26.4.1 在子控件返回 true 后仍会按实时鼠标位置查找槽位。
    // 侧边栏可能同步关屏并将鼠标移到中央，必须在容器处理前消费这次点击。
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof EnchantmentScreen screen)) {
            return;
        }
        loomoffate$sidebarButtons.remove(event.button());
        for (var child : screen.children()) {
            if (child instanceof LoomOfFateSidebarWidget sidebar && sidebar.mouseClicked(event, doubleClick)) {
                // 点击侧边栏会打断连续两次槽位点击，避免下一次放回物品被判为双击收集。
                lastClickSlotWidget = null;
                loomoffate$sidebarButtons.add(event.button());
                if (Minecraft.getInstance().gui.screen() == screen) {
                    screen.setFocused(sidebar);
                }
                cir.setReturnValue(true);
                return;
            }
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onDrag(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        if (loomoffate$sidebarButtons.contains(event.button())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (loomoffate$sidebarButtons.remove(event.button())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasClickedOutside(DD)Z", at = @At("RETURN"), cancellable = true)
    private void loomoffate$protectSidebarClicks(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            return;
        }
        if ((Object) this instanceof EnchantmentScreen) {
            LoomOfFateGuiController gui = LoomOfFateServices.gui();
            if (gui != null && gui.isPointInsideSidebar(mouseX, mouseY)) {
                cir.setReturnValue(false);
            }
        }
    }
}
