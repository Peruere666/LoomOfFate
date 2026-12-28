package com.loomoffate;

import com.loomoffate.action.LoomOfFateCommand;
import com.loomoffate.gui.ForgeGuiEvents;
import com.loomoffate.network.NettyPacketSniffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * LoomOfFate Forge 1.12.2 pure client-side entry point (0 Mixin, Java 8).
 */
@Mod(
    modid = LoomOfFateForgeMod.MOD_ID,
    name = LoomOfFateForgeMod.MOD_NAME,
    version = LoomOfFateForgeMod.VERSION,
    clientSideOnly = true,
    acceptableRemoteVersions = "*"
)
public class LoomOfFateForgeMod {
    public static final String MOD_ID = "loomoffate";
    public static final String MOD_NAME = "LoomOfFate";
    public static final String VERSION = "0.2.0+mc1.12.2-forge";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    private static final double XP_ORB_RISK_EXPAND_XZ = 1.25D;
    private static final double XP_ORB_RISK_EXPAND_Y = 0.75D;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LoomOfFateServices.init(event.getModConfigurationDirectory().toPath());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new NettyPacketSniffer());
        MinecraftForge.EVENT_BUS.register(new ForgeGuiEvents());
        ClientCommandHandler.instance.registerCommand(new LoomOfFateCommand());

        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    LoomOfFateServices.searcher().shutdown();
                    LoomOfFateServices.config().save();
                } catch (Throwable ignored) {
                }
            }
        }, "LoomOfFate-Shutdown"));

        LOGGER.info("LoomOfFate (MC 1.12.2 Forge, 0-Mixin) client initialized.");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        LoomOfFateServices.autoSolve().onClientTick(mc);
        LoomOfFateServices.autoDrop().onClientTick(mc);

        if (mc == null) {
            return;
        }
        EntityPlayerSP player = mc.player;
        World world = mc.world;
        if (player == null || world == null) {
            return;
        }

        boolean sprinting = player.isSprinting();
        boolean usingConsumable = false;
        if (player.isHandActive()) {
            ItemStack active = player.getActiveItemStack();
            if (!active.isEmpty()) {
                EnumAction action = active.getItemUseAction();
                usingConsumable = (active.getItem() instanceof ItemFood)
                    || action == EnumAction.EAT
                    || action == EnumAction.DRINK;
            }
        }
        boolean inWater = player.isInWater();
        boolean hurtRecently = player.hurtTime > 0;
        boolean nearXpOrb = !world.getEntitiesWithinAABB(
            EntityXPOrb.class,
            player.getEntityBoundingBox().grow(XP_ORB_RISK_EXPAND_XZ, XP_ORB_RISK_EXPAND_Y, XP_ORB_RISK_EXPAND_XZ)
        ).isEmpty();

        LoomOfFateServices.shadowRng().onClientTickRiskScan(
            sprinting,
            usingConsumable,
            inWater,
            hurtRecently,
            nearXpOrb
        );
    }
}
