package com.loomoffate.mixin;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.rng.ShadowRngManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Thin client-side network hooks for capturing un-decayed {@code LpVec3} item velocities,
 * {@code EnchantmentMenu} data slot updates, and respawn RNG resets.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(
        method = "handleAddEntity(Lnet/minecraft/network/protocol/game/ClientboundAddEntityPacket;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
            shift = At.Shift.AFTER
        )
    )
    private void loomoffate$onHandleAddEntity(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (packet.getType() != EntityTypes.ITEM) {
            return;
        }
        Vec3 movement = packet.getMovement();
        double x = packet.getX();
        double y = packet.getY();
        double z = packet.getZ();
        double vx = movement.x();
        double vy = movement.y();
        double vz = movement.z();

        AutoSolveController autoSolve = LoomOfFateServices.autoSolve();
        if (autoSolve != null) {
            autoSolve.onCandidateItemVelocity(x, y, z, vx, vy, vz);
        }
        ShadowRngManager shadowRng = LoomOfFateServices.shadowRng();
        if (shadowRng != null) {
            shadowRng.onItemEntitySpawnPacket(x, y, z, vx, vy, vz);
        }
    }

    @Inject(
        method = "handleContainerSetData(Lnet/minecraft/network/protocol/game/ClientboundContainerSetDataPacket;)V",
        at = @At("TAIL")
    )
    private void loomoffate$onHandleContainerSetData(ClientboundContainerSetDataPacket packet, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (player.containerMenu instanceof EnchantmentMenu menu
                && menu.containerId == packet.getContainerId()
                && packet.getId() == 3) {
            ShadowRngManager shadowRng = LoomOfFateServices.shadowRng();
            if (shadowRng != null) {
                shadowRng.onEnchantmentSeedDataSlot((short) packet.getValue());
            }
        }
    }

    @Inject(
        method = "handleRespawn(Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;)V",
        at = @At("TAIL")
    )
    private void loomoffate$onHandleRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        ShadowRngManager shadowRng = LoomOfFateServices.shadowRng();
        if (shadowRng != null) {
            boolean keepAllData = packet.shouldKeep(ClientboundRespawnPacket.KEEP_ALL_DATA);
            shadowRng.onRespawnPacket(keepAllData);
        }
    }
}
