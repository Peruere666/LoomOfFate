package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.rng.ShadowRngManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.EnchantmentMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(
        method = "handleInventoryButtonClick(II)V",
        at = @At("HEAD")
    )
    private void loomoffate$onHandleInventoryButtonClick(int containerId, int buttonId, CallbackInfo ci) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        if (player.containerMenu instanceof EnchantmentMenu menu
                && menu.containerId == containerId
                && buttonId >= 0 && buttonId < 3
                && menu.costs[buttonId] > 0
                && (player.getAbilities().instabuild
                    || (player.experienceLevel >= menu.costs[buttonId] && menu.getGoldCount() >= buttonId + 1))) {
            ShadowRngManager shadowRng = LoomOfFateServices.shadowRng();
            if (shadowRng != null) {
                shadowRng.onEnchantButtonClicked(buttonId);
            }
        }
    }
}
