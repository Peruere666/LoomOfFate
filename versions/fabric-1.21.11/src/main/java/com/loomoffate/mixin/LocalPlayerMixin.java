package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.rng.ShadowRngManager;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    @Inject(method = "drop(Z)Z", at = @At("HEAD"))
    private void loomoffate$onDrop(boolean dropAll, CallbackInfoReturnable<Boolean> cir) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (self.getInventory().getSelectedItem().isEmpty()) {
            return;
        }
        ShadowRngManager shadowRng = LoomOfFateServices.shadowRng();
        if (shadowRng != null) {
            shadowRng.onClientDropDispatched(
                self.getXRot(),
                self.getYRot(),
                self.getX(),
                self.getEyeY(),
                self.getZ()
            );
        }
    }
}
