package com.loomoffate.action;

import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.rng.RngStatus;
import com.loomoffate.rng.ShadowRngManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;

import java.util.Optional;

/**
 * Tick 驱动的安全自动丢物推进状态机（支持多批循环丢物、原地等捡回续丢与断点续丢）。
 * <p>始终只通过 {@link net.minecraft.client.multiplayer.MultiPlayerGameMode#dropItem(LocalPlayer, boolean)}
 * （{@code dropAll = false}）丢物，保证服务端走 {@code dropRandomly == false} 精确 4 步 LCG；
 * 快捷栏用尽但主背包仍有安全杂物时，使用 {@link ContainerInput#SWAP} 自动补给。</p>
 */
public final class AutoDropExecutor {
    private static final float DOWN_PITCH_DEG = 90.0f;
    private static final int PITCH_SYNC_WAIT_TICKS = 1;
    private static final int SWAP_SYNC_WAIT_TICKS = 1;
    static final int MAX_REFILL_WAIT_TICKS = 120;
    static final int REFILL_HUD_REFRESH_INTERVAL_TICKS = 10;

    enum RefillTickResult {
        WAIT,
        RESUME,
        TIMEOUT
    }

    enum PostDropDecision {
        FINISH,
        WAIT_REFILL,
        CONTINUE
    }

    /**
     * 无头可测的多批丢物与等待捡回进度跟踪内核。
     */
    static final class BatchDropTracker {
        private int planTotalDrops;
        private int completedDrops;
        private int batchNumber;
        private int refillWaitTicks;

        boolean canStart(int availableJunk) {
            return availableJunk >= 1;
        }

        void begin(int planRequiredDrops, int dropsNeeded) {
            int safeNeeded = Math.max(0, dropsNeeded);
            this.planTotalDrops = Math.max(safeNeeded, Math.max(0, planRequiredDrops));
            this.completedDrops = Math.max(0, this.planTotalDrops - safeNeeded);
            this.batchNumber = 1;
            this.refillWaitTicks = 0;
        }

        void reset() {
            this.planTotalDrops = 0;
            this.completedDrops = 0;
            this.batchNumber = 0;
            this.refillWaitTicks = 0;
        }

        int planTotalDrops() {
            return planTotalDrops;
        }

        int completedDrops() {
            return completedDrops;
        }

        int batchNumber() {
            return batchNumber;
        }

        int refillWaitTicks() {
            return refillWaitTicks;
        }

        int remainingDrops() {
            return Math.max(0, planTotalDrops - completedDrops);
        }

        void recordOneDrop() {
            completedDrops++;
        }

        boolean isComplete(int stateRemainingDrops) {
            return stateRemainingDrops <= 0 || completedDrops >= planTotalDrops;
        }

        void enterWaitingRefill() {
            refillWaitTicks = 0;
        }

        RefillTickResult tickWaitingRefill(int availableJunk) {
            if (availableJunk > 0) {
                refillWaitTicks = 0;
                batchNumber++;
                return RefillTickResult.RESUME;
            }
            refillWaitTicks++;
            if (refillWaitTicks >= MAX_REFILL_WAIT_TICKS) {
                return RefillTickResult.TIMEOUT;
            }
            return RefillTickResult.WAIT;
        }

        boolean shouldRefreshRefillHud() {
            return refillWaitTicks > 0 && (refillWaitTicks % REFILL_HUD_REFRESH_INTERVAL_TICKS) == 0;
        }

        /**
         * 单批丢物循环结束后判定下一步阶段（严格先判完成，再判进入等待）。
         */
        PostDropDecision evaluateAfterDropBatch(int stateRemainingDrops, boolean waitingSwap, int availableJunk) {
            if (isComplete(stateRemainingDrops)) {
                return PostDropDecision.FINISH;
            }
            if (!waitingSwap && availableJunk <= 0) {
                return PostDropDecision.WAIT_REFILL;
            }
            return PostDropDecision.CONTINUE;
        }
    }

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
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null || plan == null) {
            return false;
        }
        LocalPlayer player = mc.player;
        RngStatus rngStatus = rngManager.getStatus();
        if (rngStatus == RngStatus.UNSYNCED || rngStatus == RngStatus.DESYNCED || rngStatus == RngStatus.SOLVING) {
            notifyBoth(player, ActionSafetyGuard.ABORT_DESYNC);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0,
                ActionSafetyGuard.ABORT_DESYNC, new Object[0]);
            return false;
        }

        // 若是同一份包含前置垫附魔的计划且尚未完成前置垫附魔，先提示用户完成垫附魔。
        boolean samePlan = currentPlan == plan || plan.equals(highlightState.getActivePlan());
        if (!samePlan) {
            highlightState.setActivePlan(plan);
        }
        currentPlan = plan;

        if (highlightState.getRemainingPrePads() > 0) {
            phase = ActionPhase.WAITING_PAD_ENCHANT;
            int remaining = highlightState.getRemainingDrops();
            status = new ActionStatusSnapshot(phase, 0, remaining,
                "loomoffate.hud.pre_pad_needed", new Object[0]);
            notifyBoth(player, status.messageKey());
            return true;
        }

        int dropsNeeded = highlightState.getRemainingDrops();
        if (dropsNeeded <= 0) {
            finishDrops(player, plan);
            return true;
        }

        LoomOfFateConfig config = configManager.get();
        int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), config);
        if (!tracker.canStart(availableJunk)) {
            notifyBoth(player, ActionSafetyGuard.ABORT_NO_JUNK_DROP);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, dropsNeeded,
                ActionSafetyGuard.ABORT_NO_JUNK_DROP, new Object[0]);
            return false;
        }

        if (availableJunk < dropsNeeded) {
            player.sendSystemMessage(Component.translatable(
                "loomoffate.hud.multi_batch_started", availableJunk, dropsNeeded));
        }

        player.closeContainer();
        if (mc.gui != null && mc.gui.screen() != null) {
            mc.gui.setScreen(null);
        }

        tracker.begin(plan.dropsRequired(), dropsNeeded);
        tickCounter = 0;
        swapWaitTicks = 0;
        alignWaitTicks = PITCH_SYNC_WAIT_TICKS;
        safetyGuard.captureAnchor(player);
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
        tracker.reset();
        tickCounter = 0;
        alignWaitTicks = 0;
        swapWaitTicks = 0;
        safetyGuard.reset();

        if (mc != null && mc.player != null) {
            restorePlayerState(mc.player);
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
                mc.player.sendSystemMessage(Component.translatable(
                    "loomoffate.hud.drop_paused_remaining", highlightState.getRemainingDrops()));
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
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            cancel(mc, ActionSafetyGuard.ABORT_HAZARD);
            return;
        }

        LocalPlayer player = mc.player;
        if (highlightState.getRemainingDrops() <= 0) {
            finishDrops(player, currentPlan);
            return;
        }

        // 缺杂物统一由 AutoDropExecutor 转入 DROP_WAITING_REFILL，绝不被 ABORT_NO_JUNK 误杀；
        // 位移/开屏/ESC/受伤/疾跑/涉水/进食/失步依然立即安全中止。
        Optional<String> abortReason = safetyGuard.check(mc, rngManager.getStatus(), false, true);
        if (abortReason.isPresent()) {
            cancel(mc, abortReason.get());
            return;
        }

        LoomOfFateConfig config = configManager.get();
        int intervalTicks = Math.clamp(
            config.dropIntervalTicks,
            LoomOfFateConfig.MIN_DROP_INTERVAL_TICKS,
            LoomOfFateConfig.MAX_DROP_INTERVAL_TICKS
        );

        if (phase == ActionPhase.DROP_ALIGNING) {
            player.setXRot(DOWN_PITCH_DEG);
            if (alignWaitTicks > 0) {
                alignWaitTicks--;
                return;
            }
            phase = ActionPhase.DROP_RUNNING;
            return;
        }

        if (phase == ActionPhase.DROP_WAITING_REFILL) {
            boolean pitchDrifted = Math.abs(player.getXRot() - DOWN_PITCH_DEG) > 1.0e-4f;
            if (pitchDrifted) {
                sendLookDownPacket(player);
            }
            player.setXRot(DOWN_PITCH_DEG);

            int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), config);
            RefillTickResult refillResult = tracker.tickWaitingRefill(availableJunk);
            if (refillResult == RefillTickResult.RESUME) {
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
            if (refillResult == RefillTickResult.TIMEOUT) {
                pauseForRefillTimeout(player);
                return;
            }
            if (tracker.shouldRefreshRefillHud()) {
                updateWaitingRefillStatus(player);
            }
            return;
        }

        if (phase == ActionPhase.DROP_RUNNING) {
            if (Math.abs(player.getXRot() - DOWN_PITCH_DEG) > 1.0e-4f) {
                sendLookDownPacket(player);
                alignWaitTicks = PITCH_SYNC_WAIT_TICKS;
                phase = ActionPhase.DROP_ALIGNING;
                return;
            }
            player.setXRot(DOWN_PITCH_DEG);

            if (swapWaitTicks > 0) {
                swapWaitTicks--;
                return;
            }

            Inventory inv = player.getInventory();
            if (JunkItemWhitelist.countAvailableInventoryJunk(inv, config) <= 0) {
                enterWaitingRefill(player);
                return;
            }

            int dropsPerCycle = Math.clamp(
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
                    if (player.containerMenu.containerId != player.inventoryMenu.containerId) {
                        cancel(mc, ActionSafetyGuard.ABORT_SCREEN_OPENED);
                        return;
                    }
                    int targetHotbar = JunkItemWhitelist.chooseSwapTargetHotbarSlot(inv, config);
                    mc.gameMode.handleContainerInput(
                        player.inventoryMenu.containerId,
                        backpackSlot,
                        targetHotbar,
                        ContainerInput.SWAP,
                        player
                    );
                    swapWaitTicks = SWAP_SYNC_WAIT_TICKS;
                    break;
                }

                if (inv.getSelectedSlot() != hotbarSlot) {
                    inv.setSelectedSlot(hotbarSlot);
                }
                // 严格走 dropItem(player, false) -> 精确 4 步 LCG，严禁对背包槽直接发 ContainerInput.THROW！
                mc.gameMode.dropItem(player, false);
                tracker.recordOneDrop();
                highlightState.decrementRemainingDrops();
            }

            PostDropDecision decision = tracker.evaluateAfterDropBatch(
                highlightState.getRemainingDrops(),
                swapWaitTicks > 0,
                JunkItemWhitelist.countAvailableInventoryJunk(inv, config)
            );
            if (decision == PostDropDecision.FINISH) {
                finishDrops(player, currentPlan);
                return;
            }
            if (decision == PostDropDecision.WAIT_REFILL) {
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

    private void enterWaitingRefill(LocalPlayer player) {
        tracker.enterWaitingRefill();
        swapWaitTicks = 0;
        tickCounter = 0;
        phase = ActionPhase.DROP_WAITING_REFILL;
        updateWaitingRefillStatus(player);
    }

    private void pauseForRefillTimeout(LocalPlayer player) {
        int completed = tracker.completedDrops();
        int total = tracker.planTotalDrops();
        int remaining = highlightState.getRemainingDrops();
        tracker.reset();
        tickCounter = 0;
        alignWaitTicks = 0;
        swapWaitTicks = 0;
        safetyGuard.reset();
        restorePlayerState(player);
        phase = ActionPhase.IDLE;
        status = new ActionStatusSnapshot(
            ActionPhase.IDLE,
            completed,
            total,
            "loomoffate.hud.drop_paused_refill_timeout",
            new Object[]{completed, total, remaining}
        );
        notifyBoth(player, status.messageKey(), status.messageArgs());
    }

    private void finishDrops(LocalPlayer player, SearchPlan plan) {
        int total = Math.max(tracker.planTotalDrops(), plan != null ? plan.dropsRequired() : 0);
        tracker.reset();
        safetyGuard.reset();
        restorePlayerState(player);
        int targetDisplaySlot = plan != null ? plan.targetSlot() + 1 : 1;
        if (plan != null && plan.needsFinalRefresh()) {
            phase = ActionPhase.WAITING_PAD_ENCHANT;
            status = new ActionStatusSnapshot(
                phase,
                total,
                total,
                "loomoffate.hud.refresh_needed",
                new Object[]{targetDisplaySlot}
            );
            notifyBoth(player, "loomoffate.hud.refresh_needed", targetDisplaySlot);
        } else {
            phase = ActionPhase.IDLE;
            status = new ActionStatusSnapshot(
                phase,
                total,
                total,
                "loomoffate.hud.ready_to_enchant",
                new Object[]{targetDisplaySlot}
            );
            notifyBoth(player, "loomoffate.hud.ready_to_enchant", targetDisplaySlot);
        }
    }

    private void updateProgressStatus(LocalPlayer player) {
        status = new ActionStatusSnapshot(
            phase,
            tracker.completedDrops(),
            tracker.planTotalDrops(),
            "loomoffate.hud.dropping_progress",
            new Object[]{tracker.completedDrops(), tracker.planTotalDrops()}
        );
        player.sendOverlayMessage(Component.translatable(status.messageKey(), status.messageArgs()));
    }

    private void updateWaitingRefillStatus(LocalPlayer player) {
        int remaining = highlightState.getRemainingDrops();
        status = new ActionStatusSnapshot(
            phase,
            tracker.completedDrops(),
            tracker.planTotalDrops(),
            "loomoffate.hud.dropping_waiting_refill",
            new Object[]{tracker.completedDrops(), tracker.planTotalDrops(), remaining, tracker.batchNumber()}
        );
        player.sendOverlayMessage(Component.translatable(status.messageKey(), status.messageArgs()));
    }

    private void capturePlayerState(LocalPlayer player) {
        this.savedXRot = player.getXRot();
        this.savedSelectedSlot = player.getInventory().getSelectedSlot();
        this.hasSavedPlayerState = true;
    }

    private void restorePlayerState(LocalPlayer player) {
        if (!hasSavedPlayerState || player == null) {
            clearSavedPlayerState();
            return;
        }
        float pitchToRestore = savedXRot;
        int slotToRestore = savedSelectedSlot;
        clearSavedPlayerState();

        player.setXRot(pitchToRestore);
        if (player.connection != null) {
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                player.getYRot(),
                pitchToRestore,
                player.onGround(),
                player.horizontalCollision
            ));
        }
        if (slotToRestore >= 0 && slotToRestore < JunkItemWhitelist.HOTBAR_SIZE) {
            player.getInventory().setSelectedSlot(slotToRestore);
        }
    }

    private void clearSavedPlayerState() {
        this.hasSavedPlayerState = false;
        this.savedXRot = 0.0f;
        this.savedSelectedSlot = 0;
    }

    private static void sendLookDownPacket(LocalPlayer player) {
        player.setXRot(DOWN_PITCH_DEG);
        if (player.connection != null) {
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                player.getYRot(),
                DOWN_PITCH_DEG,
                player.onGround(),
                player.horizontalCollision
            ));
        }
    }

    private static void notifyBoth(LocalPlayer player, String key, Object... args) {
        if (player != null) {
            Component msg = Component.translatable(key, args);
            player.sendOverlayMessage(msg);
            player.sendSystemMessage(msg);
        }
    }
}
