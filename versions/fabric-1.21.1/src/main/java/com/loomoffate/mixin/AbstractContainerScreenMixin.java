package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.gui.LoomOfFateGuiController;
import com.loomoffate.gui.LoomOfFateSidebarWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.Slot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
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
    @Shadow private Slot lastClickSlot;
    @Unique private final Set<Integer> loomoffate$sidebarButtons = new HashSet<>();

    // 在容器逻辑前消费侧边栏按下事件，拖出侧边栏后仍按原按键拦截拖动和释放。
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onClick(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof EnchantmentScreen screen)) {
            return;
        }
        loomoffate$sidebarButtons.remove(button);
        for (var child : screen.children()) {
            if (child instanceof LoomOfFateSidebarWidget sidebar && sidebar.mouseClicked(x, y, button)) {
                // 点击侧边栏会打断连续两次槽位点击，避免下一次放回物品被判为双击收集。
                lastClickSlot = null;
                loomoffate$sidebarButtons.add(button);
                if (Minecraft.getInstance().screen == screen) {
                    screen.setFocused(sidebar);
                }
                cir.setReturnValue(true);
                return;
            }
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onDrag(double x, double y, int button, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        if (loomoffate$sidebarButtons.contains(button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void loomoffate$onRelease(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (loomoffate$sidebarButtons.remove(button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasClickedOutside(DDIII)Z", at = @At("RETURN"), cancellable = true)
    private void loomoffate$protectSidebarClicks(double mouseX, double mouseY, int leftPos, int topPos, int button, CallbackInfoReturnable<Boolean> cir) {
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
