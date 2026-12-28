package com.loomoffate.action;

import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.network.NettyPacketSniffer;
import com.loomoffate.rng.RngStatus;
import com.loomoffate.rng.ShadowRngManager;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.network.play.client.CPacketPlayer;

import static com.loomoffate.action.ActionMessages.notifyBoth;
import static com.loomoffate.action.ActionMessages.notifyOverlay;

/**
 * MC 1.12.2 Forge tick-driven safe auto-drop executor.
 */
public final class AutoDropExecutor {
    private static final float DOWN_PITCH_DEG = 90.0F;
    private static final int PITCH_SYNC_WAIT_TICKS = 1;
    private static final int SWAP_SYNC_WAIT_TICKS = 1;

    private final ShadowRngManager rngManager;
    private final ConfigManager configManager;
    private final TargetHighlightState highlightState;
    private final ActionSafetyGuard safetyGuard = new ActionSafetyGuard();
    private final BatchDropTracker tracker = new BatchDropTracker();

    private ActionPhase phase = ActionPhase.IDLE;
    private SearchPlan currentPlan;
    private int tickCounter;
    private int alignWaitTicks;
    private int swapWaitTicks;
    private boolean hasSavedPlayerState;
    private float savedXRot;
    private int savedSelectedSlot;
    private ActionStatusSnapshot status = ActionStatusSnapshot.idle();

    public AutoDropExecutor(
        ShadowRngManager rngManager,
        ConfigManager configManager,
        TargetHighlightState highlightState
    ) {
        this.rngManager = rngManager;
        this.configManager = configManager;
        this.highlightState = highlightState;
    }

    public boolean startDropPlan(Minecraft mc, SearchPlan plan) {
        if (mc == null || mc.player == null || mc.playerController == null || mc.world == null || plan == null) {
            return false;
        }
        EntityPlayerSP player = mc.player;
        RngStatus rngStatus = rngManager.getStatus();
        if (rngStatus == RngStatus.UNSYNCED || rngStatus == RngStatus.DESYNCED || rngStatus == RngStatus.SOLVING) {
            notifyBoth(player, ActionSafetyGuard.ABORT_DESYNC);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, ActionSafetyGuard.ABORT_DESYNC, new Object[0]);
            return false;
        }

        boolean samePlan = currentPlan == plan || plan.equals(highlightState.getActivePlan());
        if (!samePlan) {
            highlightState.setActivePlan(plan);
        }
        currentPlan = plan;

        if (highlightState.getRemainingPrePads() > 0) {
            phase = ActionPhase.WAITING_PAD_ENCHANT;
            int remaining = highlightState.getRemainingDrops();
            status = new ActionStatusSnapshot(phase, 0, remaining, "loomoffate.hud.pre_pad_needed", new Object[0]);
            notifyBoth(player, status.messageKey());
            return true;
        }

        int dropsNeeded = highlightState.getRemainingDrops();
        if (dropsNeeded <= 0) {
            finishDrops(mc, player, plan);
            return true;
        }

        LoomOfFateConfig config = configManager.get();
        int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, config);
        if (!tracker.canStart(availableJunk)) {
            notifyBoth(player, ActionSafetyGuard.ABORT_NO_JUNK_DROP);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, dropsNeeded, ActionSafetyGuard.ABORT_NO_JUNK_DROP, new Object[0]);
            return false;
        }

        player.closeScreen();
        if (!InventoryContext.isReady(mc, player)) {
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, dropsNeeded,
                ActionSafetyGuard.ABORT_SCREEN_OPENED, new Object[0]);
            notifyBoth(player, status.messageKey());
            return false;
        }
        if (availableJunk < dropsNeeded) {
            player.sendMessage(ActionMessages.notification(
                "loomoffate.hud.multi_batch_started",
                Integer.valueOf(availableJunk),
                Integer.valueOf(dropsNeeded)
            ));
        }

        NettyPacketSniffer.clearExactDropPoses();
        tracker.begin(plan.dropsRequired(), dropsNeeded);
        tickCounter = 0;
        swapWaitTicks = 0;
        alignWaitTicks = PITCH_SYNC_WAIT_TICKS;
        safetyGuard.captureAnchor(player.posX, player.posY, player.posZ, player.getHealth());
        capturePlayerState(player);

        sendLookDownPacket(player);
        phase = ActionPhase.DROP_ALIGNING;
        updateProgressStatus(player);
        return true;
    }

    public void cancel(Minecraft mc, String reasonKey) {
        if (phase == ActionPhase.IDLE) {
            return;
        }
        phase = ActionPhase.IDLE;
        NettyPacketSniffer.clearExactDropPoses();
        tracker.reset();
        tickCounter = 0;
        alignWaitTicks = 0;
        swapWaitTicks = 0;
        safetyGuard.reset();

        if (mc != null && mc.player != null) {
            restorePlayerState(mc, mc.player);
        } else {
            clearSavedPlayerState();
        }

        String resolvedKey = (reasonKey == null || reasonKey.isEmpty())
            ? ActionSafetyGuard.ABORT_USER_CANCEL
            : reasonKey;
        status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, resolvedKey, new Object[0]);
        if (mc != null && mc.player != null) {
            notifyBoth(mc.player, resolvedKey);
            if (!ActionSafetyGuard.ABORT_DESYNC.equals(resolvedKey) && highlightState.getRemainingDrops() > 0) {
                mc.player.sendMessage(ActionMessages.notification(
                    "loomoffate.hud.drop_paused_remaining",
                    Integer.valueOf(highlightState.getRemainingDrops())
                ));
            }
        }
    }

    public void onClientTick(Minecraft mc) {
        if (phase == ActionPhase.IDLE) {
            return;
        }
        if (phase == ActionPhase.WAITING_PAD_ENCHANT) {
            if (highlightState.getActivePlan() == null) {
                phase = ActionPhase.IDLE;
                status = ActionStatusSnapshot.idle();
            }
            return;
        }
        if (mc == null || mc.player == null || mc.playerController == null || mc.world == null) {
            cancel(mc, ActionSafetyGuard.ABORT_HAZARD);
            return;
        }

        EntityPlayerSP player = mc.player;
        if (highlightState.getRemainingDrops() <= 0) {
            finishDrops(mc, player, currentPlan);
            return;
        }

        boolean screenOpen = !InventoryContext.isReady(mc, player);
        Optional<String> abortReason = safetyGuard.checkState(
            player.posX, player.posY, player.posZ, player.getHealth(),
            player.hurtTime, player.isEntityAlive(), screenOpen,
            player.isSprinting(), player.isInWater(), player.isHandActive(),
            rngManager.getStatus(), false, true
        );
        if (abortReason.isPresent()) {
            cancel(mc, abortReason.get());
            return;
        }

        LoomOfFateConfig config = configManager.get();
        int intervalTicks = clampInt(
            config.dropIntervalTicks,
            LoomOfFateConfig.MIN_DROP_INTERVAL_TICKS,
            LoomOfFateConfig.MAX_DROP_INTERVAL_TICKS
        );

        if (phase == ActionPhase.DROP_ALIGNING) {
            player.rotationPitch = DOWN_PITCH_DEG;
            if (alignWaitTicks > 0) {
                alignWaitTicks--;
                return;
            }
            phase = ActionPhase.DROP_RUNNING;
            return;
        }

        if (phase == ActionPhase.DROP_WAITING_REFILL) {
            boolean pitchDrifted = Math.abs(player.rotationPitch - DOWN_PITCH_DEG) > 1.0e-4F;
            if (pitchDrifted) {
                sendLookDownPacket(player);
            }
            player.rotationPitch = DOWN_PITCH_DEG;

            int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, config);
            BatchDropTracker.RefillTickResult refillResult = tracker.tickWaitingRefill(availableJunk);
            if (refillResult == BatchDropTracker.RefillTickResult.RESUME) {
                swapWaitTicks = 0;
                tickCounter = Math.max(0, intervalTicks - 1);
                if (pitchDrifted) {
                    alignWaitTicks = PITCH_SYNC_WAIT_TICKS;
                    phase = ActionPhase.DROP_ALIGNING;
                } else {
                    phase = ActionPhase.DROP_RUNNING;
                }
                updateProgressStatus(player);
                return;
            }
            if (refillResult == BatchDropTracker.RefillTickResult.TIMEOUT) {
                pauseForRefillTimeout(mc, player);
                return;
            }
            if (tracker.shouldRefreshRefillHud()) {
                updateWaitingRefillStatus(player);
            }
            return;
        }

        if (phase == ActionPhase.DROP_RUNNING) {
            if (Math.abs(player.rotationPitch - DOWN_PITCH_DEG) > 1.0e-4F) {
                sendLookDownPacket(player);
                alignWaitTicks = PITCH_SYNC_WAIT_TICKS;
                phase = ActionPhase.DROP_ALIGNING;
                return;
            }
            player.rotationPitch = DOWN_PITCH_DEG;

            if (swapWaitTicks > 0) {
                swapWaitTicks--;
                return;
            }

            InventoryPlayer inv = player.inventory;
            if (JunkItemWhitelist.countAvailableInventoryJunk(inv, config) <= 0) {
                enterWaitingRefill(player);
                return;
            }

            int dropsPerCycle = clampInt(
                config.dropsPerTick,
                LoomOfFateConfig.MIN_DROPS_PER_TICK,
                LoomOfFateConfig.MAX_DROPS_PER_TICK
            );

            tickCounter++;
            if (tickCounter < intervalTicks) {
                return;
            }
            tickCounter = 0;

            for (int i = 0; i < dropsPerCycle && highlightState.getRemainingDrops() > 0; i++) {
                int hotbarSlot = JunkItemWhitelist.findNextHotbarJunkSlot(inv, config);
                if (hotbarSlot < 0) {
                    int backpackSlot = JunkItemWhitelist.findNextBackpackJunkSlot(inv, config);
                    if (backpackSlot < 0) {
                        enterWaitingRefill(player);
                        return;
                    }
                    if (player.openContainer.windowId != player.inventoryContainer.windowId) {
                        cancel(mc, ActionSafetyGuard.ABORT_SCREEN_OPENED);
                        return;
                    }
                    int targetHotbar = JunkItemWhitelist.chooseSwapTargetHotbarSlot(inv, config);
                    mc.playerController.windowClick(
                        player.inventoryContainer.windowId,
                        backpackSlot,
                        targetHotbar,
                        ClickType.SWAP,
                        player
                    );
                    swapWaitTicks = SWAP_SYNC_WAIT_TICKS;
                    break;
                }

                if (inv.currentItem != hotbarSlot) {
                    inv.currentItem = hotbarSlot;
                    mc.playerController.updateController();
                }
                NettyPacketSniffer.enqueueExactDropPose(
                    DOWN_PITCH_DEG,
                    player.rotationYaw,
                    player.posX,
                    player.posY + player.getEyeHeight(),
                    player.posZ
                );
                player.dropItem(false);
                tracker.recordOneDrop();
                highlightState.decrementRemainingDrops();
            }

            BatchDropTracker.PostDropDecision decision = tracker.evaluateAfterDropBatch(
                highlightState.getRemainingDrops(),
                swapWaitTicks > 0,
                JunkItemWhitelist.countAvailableInventoryJunk(inv, config)
            );
            if (decision == BatchDropTracker.PostDropDecision.FINISH) {
                finishDrops(mc, player, currentPlan);
                return;
            }
            if (decision == BatchDropTracker.PostDropDecision.WAIT_REFILL) {
                enterWaitingRefill(player);
                return;
            }
            updateProgressStatus(player);
        }
    }

    public ActionStatusSnapshot getStatus() {
        return status;
    }

    public boolean isRunning() {
        return phase == ActionPhase.DROP_ALIGNING
            || phase == ActionPhase.DROP_RUNNING
            || phase == ActionPhase.DROP_WAITING_REFILL;
    }

    private void enterWaitingRefill(EntityPlayerSP player) {
        tracker.enterWaitingRefill();
        swapWaitTicks = 0;
        tickCounter = 0;
        phase = ActionPhase.DROP_WAITING_REFILL;
        updateWaitingRefillStatus(player);
    }

    private void pauseForRefillTimeout(Minecraft mc, EntityPlayerSP player) {
        int completed = tracker.completedDrops();
        int total = tracker.planTotalDrops();
        int remaining = highlightState.getRemainingDrops();
        NettyPacketSniffer.clearExactDropPoses();
        tracker.reset();
        tickCounter = 0;
        alignWaitTicks = 0;
        swapWaitTicks = 0;
        safetyGuard.reset();
        restorePlayerState(mc, player);
        phase = ActionPhase.IDLE;
        status = new ActionStatusSnapshot(
            ActionPhase.IDLE, completed, total,
            "loomoffate.hud.drop_paused_refill_timeout",
            new Object[]{Integer.valueOf(completed), Integer.valueOf(total), Integer.valueOf(remaining)}
        );
        notifyBoth(player, status.messageKey(), status.messageArgs());
    }

    private void finishDrops(Minecraft mc, EntityPlayerSP player, SearchPlan plan) {
        int total = Math.max(tracker.planTotalDrops(), plan != null ? plan.dropsRequired() : 0);
        NettyPacketSniffer.clearExactDropPoses();
        tracker.reset();
        safetyGuard.reset();
        restorePlayerState(mc, player);
        int targetDisplaySlot = plan != null ? plan.targetSlot() + 1 : 1;
        if (plan != null && plan.needsFinalRefresh()) {
            phase = ActionPhase.WAITING_PAD_ENCHANT;
            status = new ActionStatusSnapshot(phase, total, total,
                "loomoffate.hud.refresh_needed", new Object[]{Integer.valueOf(targetDisplaySlot)});
            notifyBoth(player, "loomoffate.hud.refresh_needed", Integer.valueOf(targetDisplaySlot));
        } else {
            phase = ActionPhase.IDLE;
            status = new ActionStatusSnapshot(phase, total, total,
                "loomoffate.hud.ready_to_enchant", new Object[]{Integer.valueOf(targetDisplaySlot)});
            notifyBoth(player, "loomoffate.hud.ready_to_enchant", Integer.valueOf(targetDisplaySlot));
        }
    }

    private void updateProgressStatus(EntityPlayerSP player) {
        status = new ActionStatusSnapshot(phase, tracker.completedDrops(), tracker.planTotalDrops(),
            "loomoffate.hud.dropping_progress",
            new Object[]{Integer.valueOf(tracker.completedDrops()), Integer.valueOf(tracker.planTotalDrops())});
        notifyOverlay(player, status.messageKey(), status.messageArgs());
    }

    private void updateWaitingRefillStatus(EntityPlayerSP player) {
        int remaining = highlightState.getRemainingDrops();
        status = new ActionStatusSnapshot(phase, tracker.completedDrops(), tracker.planTotalDrops(),
            "loomoffate.hud.dropping_waiting_refill",
            new Object[]{
                Integer.valueOf(tracker.completedDrops()),
                Integer.valueOf(tracker.planTotalDrops()),
                Integer.valueOf(remaining),
                Integer.valueOf(tracker.batchNumber())
            });
        notifyOverlay(player, status.messageKey(), status.messageArgs());
    }

    private void capturePlayerState(EntityPlayerSP player) {
        this.savedXRot = player.rotationPitch;
        this.savedSelectedSlot = player.inventory.currentItem;
        this.hasSavedPlayerState = true;
    }

    private void restorePlayerState(Minecraft mc, EntityPlayerSP player) {
        if (!hasSavedPlayerState || player == null) {
            clearSavedPlayerState();
            return;
        }
        float pitchToRestore = savedXRot;
        int slotToRestore = savedSelectedSlot;
        clearSavedPlayerState();

        player.rotationPitch = pitchToRestore;
        if (player.connection != null) {
            player.connection.sendPacket(new CPacketPlayer.Rotation(
                player.rotationYaw, pitchToRestore, player.onGround
            ));
        }
        if (slotToRestore >= 0 && slotToRestore < JunkItemWhitelist.HOTBAR_SIZE) {
            player.inventory.currentItem = slotToRestore;
            if (mc != null && mc.playerController != null) {
                mc.playerController.updateController();
            }
        }
    }

    private void clearSavedPlayerState() {
        this.hasSavedPlayerState = false;
        this.savedXRot = 0.0F;
        this.savedSelectedSlot = 0;
    }

    private static void sendLookDownPacket(EntityPlayerSP player) {
        player.rotationPitch = DOWN_PITCH_DEG;
        if (player.connection != null) {
            player.connection.sendPacket(new CPacketPlayer.Rotation(
                player.rotationYaw, DOWN_PITCH_DEG, player.onGround
            ));
        }
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
