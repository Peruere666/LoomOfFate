package com.loomoffate;

import com.loomoffate.action.ActionSafetyGuard;
import com.loomoffate.action.LoomOfFateCommands;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoomOfFateClient implements ClientModInitializer {
    public static final String MOD_ID = "loomoffate";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final double XP_ORB_RISK_EXPAND_XZ = 1.25d;
    private static final double XP_ORB_RISK_EXPAND_Y = 0.75d;

    @Override
    public void onInitializeClient() {
        LoomOfFateServices.init();

        ClientTickEvents.END_CLIENT_TICK.register(LoomOfFateClient::onEndClientTick);
        ClientCommandRegistrationCallback.EVENT.register(LoomOfFateCommands::register);

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
            resetTransientState(client, false)
        );
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
            resetTransientState(client, true)
        );

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof EnchantmentScreen enchScreen) {
                ScreenEvents.afterRender(screen).register((s, graphics, mouseX, mouseY, tickDelta) ->
                    LoomOfFateServices.gui().renderSlotHighlight(enchScreen, graphics)
                );
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            LoomOfFateServices.searcher().shutdown();
            LoomOfFateServices.config().save();
        });

        LOGGER.info("LoomOfFate (MC 1.21.11) client initialized.");
    }

    private static void onEndClientTick(Minecraft mc) {
        LoomOfFateServices.autoSolve().onClientTick(mc);
        LoomOfFateServices.autoDrop().onClientTick(mc);

        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            return;
        }

        boolean sprinting = player.isSprinting();
        boolean usingConsumable = player.isUsingItem() && player.getUseItem().has(DataComponents.CONSUMABLE);
        boolean inWater = player.isInWater();
        boolean hurtRecently = player.hurtTime > 0;
        boolean nearXpOrb = !level.getEntitiesOfClass(
            ExperienceOrb.class,
            player.getBoundingBox().inflate(XP_ORB_RISK_EXPAND_XZ, XP_ORB_RISK_EXPAND_Y, XP_ORB_RISK_EXPAND_XZ)
        ).isEmpty();

        LoomOfFateServices.shadowRng().onClientTickRiskScan(
            sprinting,
            usingConsumable,
            inWater,
            hurtRecently,
            nearXpOrb
        );
    }

    private static void resetTransientState(Minecraft mc, boolean disconnect) {
        LoomOfFateServices.autoSolve().cancel(mc, ActionSafetyGuard.ABORT_USER_CANCEL);
        LoomOfFateServices.autoDrop().cancel(mc, ActionSafetyGuard.ABORT_USER_CANCEL);
        LoomOfFateServices.searcher().cancelCurrent();
        LoomOfFateServices.targetHighlight().clear();
        if (disconnect) {
            LoomOfFateServices.shadowRng().resetOnDisconnect();
        }
    }
}
