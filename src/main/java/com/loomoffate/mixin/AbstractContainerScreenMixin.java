package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.gui.LoomOfFateGuiController;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 防止玩家手持物品点击附魔台外部的 LoomOfFate 侧边栏时被原版判定为“点击容器外部”而误丢出物品。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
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
