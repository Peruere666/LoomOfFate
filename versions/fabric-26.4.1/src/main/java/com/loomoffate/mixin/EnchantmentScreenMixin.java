package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.gui.LoomOfFateGuiController;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.EnchantmentMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 附魔台界面极薄 Mixin 钩子：挂载自适应侧边栏、驱动当前 32-bit xpSeed 透视缓存与增强全词条 Tooltip。
 */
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

    @Inject(method = "containerTick()V", at = @At("HEAD"))
    private void loomoffate$onContainerTick(CallbackInfo ci) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui != null) {
            gui.onScreenTick((EnchantmentScreen) (Object) this);
        }
    }

    @Inject(
        method = "getTooltip(ILnet/minecraft/network/chat/Component;)Lnet/minecraft/client/gui/components/Tooltip;",
        at = @At("RETURN"),
        cancellable = true
    )
    private void loomoffate$augmentSlotTooltip(int slotIndex, Component clue, CallbackInfoReturnable<Tooltip> cir) {
        LoomOfFateGuiController gui = LoomOfFateServices.gui();
        if (gui == null) {
            return;
        }
        Tooltip vanilla = cir.getReturnValue();
        Tooltip augmented = gui.augmentSlotTooltip((EnchantmentScreen) (Object) this, slotIndex, clue, vanilla);
        if (augmented != null && augmented != vanilla) {
            cir.setReturnValue(augmented);
        }
    }
}
