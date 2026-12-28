package com.loomoffate.network;

import com.loomoffate.LoomOfFateServices;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.rng.ShadowRngManager;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.concurrent.ConcurrentLinkedDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.client.CPacketEnchantItem;
import net.minecraft.network.play.client.CPacketPlayerDigging;
import net.minecraft.network.play.server.SPacketRespawn;
import net.minecraft.network.play.server.SPacketSpawnObject;
import net.minecraft.network.play.server.SPacketWindowProperty;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

/**
 * Zero-Mixin Netty pipeline packet sniffer for MC 1.12.2 Forge.
 */
public final class NettyPacketSniffer {
    private static final String HANDLER_NAME = "loomoffate_sniffer";
    private static final int SPAWN_TYPE_ITEM = 2;

    private static final ConcurrentLinkedDeque<DropPose> EXACT_DROP_POSES = new ConcurrentLinkedDeque<DropPose>();

    private static final class DropPose {
        final float pitch;
        final float yaw;
        final double x;
        final double eyeY;
        final double z;

        DropPose(float pitch, float yaw, double x, double eyeY, double z) {
            this.pitch = pitch;
            this.yaw = yaw;
            this.x = x;
            this.eyeY = eyeY;
            this.z = z;
        }
    }

    public static void enqueueExactDropPose(float pitch, float yaw, double x, double eyeY, double z) {
        EXACT_DROP_POSES.addLast(new DropPose(pitch, yaw, x, eyeY, z));
    }

    public static void clearExactDropPoses() {
        EXACT_DROP_POSES.clear();
    }

    @SubscribeEvent
    public void onClientConnected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        clearExactDropPoses();
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) {
            mc.addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    LoomOfFateServices.resetTransientState(mc, false);
                }
            });
        }
        NetworkManager manager = event.getManager();
        if (manager == null) {
            return;
        }
        Channel channel = manager.channel();
        if (channel == null || channel.pipeline() == null) {
            return;
        }
        if (channel.pipeline().get(HANDLER_NAME) == null && channel.pipeline().get("packet_handler") != null) {
            channel.pipeline().addBefore("packet_handler", HANDLER_NAME, new PacketDuplexHandler());
        }
    }

    @SubscribeEvent
    public void onClientDisconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        clearExactDropPoses();
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) {
            mc.addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    LoomOfFateServices.resetTransientState(mc, true);
                }
            });
        }
    }

    private static final class PacketDuplexHandler extends ChannelDuplexHandler {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (msg instanceof SPacketSpawnObject) {
                SPacketSpawnObject pkt = (SPacketSpawnObject) msg;
                if (pkt.getType() == SPAWN_TYPE_ITEM) {
                    final double x = pkt.getX();
                    final double y = pkt.getY();
                    final double z = pkt.getZ();
                    final double vx = pkt.getSpeedX() / 8000.0D;
                    final double vy = pkt.getSpeedY() / 8000.0D;
                    final double vz = pkt.getSpeedZ() / 8000.0D;
                    final Minecraft mc = Minecraft.getMinecraft();
                    if (mc != null) {
                        mc.addScheduledTask(new Runnable() {
                            @Override
                            public void run() {
                                AutoSolveController solve = LoomOfFateServices.autoSolve();
                                if (solve != null) {
                                    solve.onCandidateItemVelocity(x, y, z, vx, vy, vz);
                                }
                                ShadowRngManager rng = LoomOfFateServices.shadowRng();
                                if (rng != null) {
                                    rng.onItemEntitySpawnPacket(x, y, z, vx, vy, vz);
                                }
                            }
                        });
                    }
                }
            } else if (msg instanceof SPacketWindowProperty) {
                SPacketWindowProperty pkt = (SPacketWindowProperty) msg;
                if (pkt.getProperty() == 3) {
                    final int windowId = pkt.getWindowId();
                    final short val = (short) pkt.getValue();
                    final Minecraft mc = Minecraft.getMinecraft();
                    if (mc != null) {
                        mc.addScheduledTask(new Runnable() {
                            @Override
                            public void run() {
                                EntityPlayerSP player = mc.player;
                                if (player != null
                                        && player.openContainer instanceof ContainerEnchantment
                                        && player.openContainer.windowId == windowId) {
                                    ShadowRngManager rng = LoomOfFateServices.shadowRng();
                                    if (rng != null) {
                                        rng.onEnchantmentSeedDataSlot(val);
                                    }
                                }
                            }
                        });
                    }
                }
            } else if (msg instanceof SPacketRespawn) {
                final Minecraft mc = Minecraft.getMinecraft();
                if (mc != null) {
                    mc.addScheduledTask(new Runnable() {
                        @Override
                        public void run() {
                            ShadowRngManager rng = LoomOfFateServices.shadowRng();
                            if (rng != null) {
                                rng.onRespawnPacket(false);
                            }
                        }
                    });
                }
            }
            super.channelRead(ctx, msg);
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof CPacketPlayerDigging) {
                CPacketPlayerDigging pkt = (CPacketPlayerDigging) msg;
                CPacketPlayerDigging.Action action = pkt.getAction();
                if (action == CPacketPlayerDigging.Action.DROP_ITEM
                        || action == CPacketPlayerDigging.Action.DROP_ALL_ITEMS) {
                    DropPose exact = EXACT_DROP_POSES.pollFirst();
                    if (exact != null) {
                        ShadowRngManager rng = LoomOfFateServices.shadowRng();
                        if (rng != null) {
                            rng.onClientDropDispatched(exact.pitch, exact.yaw, exact.x, exact.eyeY, exact.z);
                        }
                    } else {
                        final Minecraft mc = Minecraft.getMinecraft();
                        if (mc != null) {
                            mc.addScheduledTask(new Runnable() {
                                @Override
                                public void run() {
                                    EntityPlayerSP p = mc.player;
                                    if (p != null && !p.getHeldItemMainhand().isEmpty()) {
                                        ShadowRngManager rng = LoomOfFateServices.shadowRng();
                                        if (rng != null) {
                                            rng.onClientDropDispatched(
                                                p.rotationPitch,
                                                p.rotationYaw,
                                                p.posX,
                                                p.posY + p.getEyeHeight(),
                                                p.posZ
                                            );
                                        }
                                    }
                                }
                            });
                        }
                    }
                }
            } else if (msg instanceof CPacketEnchantItem) {
                CPacketEnchantItem pkt = (CPacketEnchantItem) msg;
                final int windowId = pkt.getWindowId();
                final int buttonId = pkt.getButton();
                final Minecraft mc = Minecraft.getMinecraft();
                if (mc != null) {
                    mc.addScheduledTask(new Runnable() {
                        @Override
                        public void run() {
                            EntityPlayerSP p = mc.player;
                            if (p != null
                                    && p.openContainer instanceof ContainerEnchantment
                                    && p.openContainer.windowId == windowId) {
                                ShadowRngManager rng = LoomOfFateServices.shadowRng();
                                if (rng != null) {
                                    rng.onEnchantButtonClicked(buttonId);
                                }
                            }
                        }
                    });
                }
            }
            super.write(ctx, msg, promise);
        }
    }
}
