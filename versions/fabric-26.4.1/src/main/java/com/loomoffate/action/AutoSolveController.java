package com.loomoffate.action;

import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.rng.DropObservation;
import com.loomoffate.rng.DropVelocitySolver;
import com.loomoffate.rng.SeedSolveResult;
import com.loomoffate.rng.ShadowRngManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static com.loomoffate.action.ActionMessages.notifyBoth;
import static com.loomoffate.action.ActionMessages.notifyOverlay;

/**
 * 一键自动低头 90° -> 同步视角 -> 安全丢弃 3~5 个杂物 -> 后台 LLL 求解玩家 48-bit LCG 种子的控制器。
 */
public final class AutoSolveController {
    private static final float DOWN_PITCH_DEG = 90.0f;
    private static final int INITIAL_TARGET_DROPS = 3;
    private static final int MAX_AUTO_DROPS = 5;
    private static final int PITCH_SYNC_WAIT_TICKS = 1;
    private static final int SWAP_SYNC_WAIT_TICKS = 1;
    private static final int VELOCITY_WAIT_TIMEOUT_TICKS = 40;

    private final ShadowRngManager rngManager;
    private final ConfigManager configManager;
    private final ActionSafetyGuard safetyGuard = new ActionSafetyGuard();
    private final List<DropObservation> observations = new ArrayList<>();

    private ActionPhase phase = ActionPhase.IDLE;
    private int targetDropCount = INITIAL_TARGET_DROPS;
    private int waitTicks;
    private int swapWaitTicks;
    private boolean waitingForVelocity;
    private int velocityTimeoutTicks;
    private float lastDropXRot = DOWN_PITCH_DEG;
    private float lastDropYRot;
    private boolean hasSavedPlayerState;
    private float savedXRot;
    private int savedSelectedSlot;
    private CompletableFuture<SeedSolveResult> solveFuture;
    private ActionStatusSnapshot status = ActionStatusSnapshot.idle();

    public AutoSolveController(ShadowRngManager rngManager, ConfigManager configManager) {
        this.rngManager = rngManager;
        this.configManager = configManager;
    }

    public boolean startAutoSolve(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            return false;
        }
        if (isRunning()) {
            return false;
        }
        LocalPlayer player = mc.player;
        LoomOfFateConfig config = configManager.get();
        int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), config);
        if (availableJunk < INITIAL_TARGET_DROPS) {
            notifyBoth(player, ActionSafetyGuard.ABORT_NO_JUNK);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, INITIAL_TARGET_DROPS,
                ActionSafetyGuard.ABORT_NO_JUNK, new Object[0]);
            return false;
        }

        // closeContainer 同时关闭界面并切回主背包，不要再关闭切换期间新打开的界面。
        player.closeContainer();
        if (!InventoryContext.isReady(mc, player)) {
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, INITIAL_TARGET_DROPS,
                ActionSafetyGuard.ABORT_SCREEN_OPENED, new Object[0]);
            notifyBoth(player, status.messageKey());
            return false;
        }

        observations.clear();
        solveFuture = null;
        targetDropCount = INITIAL_TARGET_DROPS;
        waitingForVelocity = false;
        velocityTimeoutTicks = 0;
        swapWaitTicks = 0;
        waitTicks = PITCH_SYNC_WAIT_TICKS;
        safetyGuard.captureAnchor(player.getX(), player.getY(), player.getZ(), player.getHealth());
        capturePlayerState(player);

        sendLookDownPacket(player);
        rngManager.setSolving(true);
        phase = ActionPhase.SOLVE_ALIGNING_PITCH;
        status = new ActionStatusSnapshot(phase, 0, targetDropCount,
            "loomoffate.hud.solving_progress", new Object[]{0, targetDropCount});
        notifyOverlay(player, status.messageKey(), status.messageArgs());
        return true;
    }

    public void cancel(Minecraft mc, String reasonKey) {
        if (phase == ActionPhase.IDLE) {
            return;
        }
        if (solveFuture != null) {
            solveFuture.cancel(true);
            solveFuture = null;
        }
        observations.clear();
        waitingForVelocity = false;
        velocityTimeoutTicks = 0;
        swapWaitTicks = 0;
        waitTicks = 0;
        safetyGuard.reset();
        phase = ActionPhase.IDLE;
        rngManager.setSolving(false);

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
        }
    }

    public void onClientTick(Minecraft mc) {
        if (!isRunning()) {
            return;
        }
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            cancel(mc, ActionSafetyGuard.ABORT_HAZARD);
            return;
        }
        LocalPlayer player = mc.player;
        LoomOfFateConfig config = configManager.get();

        boolean needsJunk = phase != ActionPhase.SOLVE_COMPUTING;
        boolean hasJunk = !needsJunk
            || waitingForVelocity
            || JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), config) > 0;
        boolean screenOpen = !InventoryContext.isReady(mc, player);
        Optional<String> abortReason = safetyGuard.checkState(
            player.getX(), player.getY(), player.getZ(), player.getHealth(),
            player.hurtTime, player.isAlive(), screenOpen,
            player.isSprinting(), player.isInWater(), player.isUsingItem(),
            rngManager.getStatus(), true, hasJunk
        );
        if (abortReason.isPresent()) {
            cancel(mc, abortReason.get());
            return;
        }

        if (phase == ActionPhase.SOLVE_ALIGNING_PITCH) {
            player.setXRot(DOWN_PITCH_DEG);
            if (waitTicks > 0) {
                waitTicks--;
                return;
            }
            phase = ActionPhase.SOLVE_DROPPING;
            updateSolvingStatus(player);
            return;
        }

        if (phase == ActionPhase.SOLVE_DROPPING) {
            if (Math.abs(player.getXRot() - DOWN_PITCH_DEG) > 1.0e-4f) {
                sendLookDownPacket(player);
                waitTicks = PITCH_SYNC_WAIT_TICKS;
                phase = ActionPhase.SOLVE_ALIGNING_PITCH;
                return;
            }
            player.setXRot(DOWN_PITCH_DEG);

            if (waitingForVelocity) {
                velocityTimeoutTicks--;
                if (velocityTimeoutTicks <= 0) {
                    cancel(mc, ActionSafetyGuard.ABORT_TIMEOUT);
                }
                return;
            }

            if (observations.size() >= targetDropCount) {
                startAsyncSolve(player);
                return;
            }

            if (swapWaitTicks > 0) {
                swapWaitTicks--;
                return;
            }

            Inventory inv = player.getInventory();
            int hotbarSlot = JunkItemWhitelist.findNextHotbarJunkSlot(inv, config);
            if (hotbarSlot < 0) {
                int backpackSlot = JunkItemWhitelist.findNextBackpackJunkSlot(inv, config);
                if (backpackSlot < 0) {
                    cancel(mc, ActionSafetyGuard.ABORT_NO_JUNK);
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
                return;
            }

            if (inv.getSelectedSlot() != hotbarSlot) {
                inv.setSelectedSlot(hotbarSlot);
            }

            lastDropXRot = DOWN_PITCH_DEG;
            lastDropYRot = player.getYRot();
            waitingForVelocity = true;
            velocityTimeoutTicks = VELOCITY_WAIT_TIMEOUT_TICKS;
            // 始终使用 dropItem(player, false) 确保服务端走 dropRandomly == false（精确 4 步 LCG）。
            mc.gameMode.dropItem(player, false);
            updateSolvingStatus(player);
            return;
        }

        if (phase == ActionPhase.SOLVE_COMPUTING) {
            if (solveFuture == null || !solveFuture.isDone()) {
                return;
            }
            SeedSolveResult result;
            try {
                result = solveFuture.join();
            } catch (Exception ex) {
                result = new SeedSolveResult(
                    SeedSolveResult.Status.NO_SOLUTION, 0L, 0L, 0, new int[0], 0L
                );
            }
            solveFuture = null;
            handleSolveResult(player, config, result);
        }
    }

    /**
     * 消费来自 {@code ClientboundAddEntityPacket} 的掉落物原始 {@code LpVec3} 解码速度。
     */
    public boolean onCandidateItemVelocity(double x, double y, double z, double vx, double vy, double vz) {
        if (phase != ActionPhase.SOLVE_DROPPING || !waitingForVelocity) {
            return false;
        }
        // 仅匹配低头丢物物理包络内的速度样本，排除远处/他人掉落物干扰。
        double horizSq = vx * vx + vz * vz;
        if (horizSq > 0.05d * 0.05d || vy < -0.35d || vy > -0.05d) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            double dx = x - mc.player.getX();
            double dy = y - mc.player.getEyeY();
            double dz = z - mc.player.getZ();
            if (dx * dx + dy * dy + dz * dz > 3.0d * 3.0d) {
                return false;
            }
        }

        observations.add(DropObservation.fromDecodedVelocity(vx, vy, vz, lastDropXRot, lastDropYRot));
        waitingForVelocity = false;
        velocityTimeoutTicks = 0;

        if (observations.size() >= targetDropCount && mc != null && mc.player != null) {
            startAsyncSolve(mc.player);
        } else {
            status = new ActionStatusSnapshot(
                ActionPhase.SOLVE_DROPPING,
                observations.size(),
                targetDropCount,
                "loomoffate.hud.solving_progress",
                new Object[]{observations.size(), targetDropCount}
            );
        }
        return true;
    }

    public ActionStatusSnapshot getStatus() {
        return status;
    }

    public boolean isRunning() {
        return phase != ActionPhase.IDLE;
    }

    private void startAsyncSolve(LocalPlayer player) {
        phase = ActionPhase.SOLVE_COMPUTING;
        List<DropObservation> snapshot = List.copyOf(observations);
        status = new ActionStatusSnapshot(
            phase,
            snapshot.size(),
            targetDropCount,
            "loomoffate.hud.solving_progress",
            new Object[]{snapshot.size(), targetDropCount}
        );
        notifyOverlay(player, status.messageKey(), status.messageArgs());
        solveFuture = CompletableFuture.supplyAsync(() -> DropVelocitySolver.solve(snapshot));
    }

    private void handleSolveResult(LocalPlayer player, LoomOfFateConfig config, SeedSolveResult result) {
        if (result != null && result.status() == SeedSolveResult.Status.UNIQUE) {
            rngManager.setSolving(false);
            rngManager.setSyncedState(result.internalStateAfterLastDrop(), "loomoffate.status.detail.solved_drop");
            safetyGuard.reset();
            observations.clear();
            phase = ActionPhase.IDLE;
            restorePlayerState(player);
            status = new ActionStatusSnapshot(
                ActionPhase.IDLE,
                targetDropCount,
                targetDropCount,
                "loomoffate.status.detail.solved_drop",
                new Object[0]
            );
            notifyBoth(player, "loomoffate.status.detail.solved_drop");
            return;
        }

        // 若返回多解或无解，自动补丢第 4 件、最多第 5 件杂物复算。
        if (observations.size() < MAX_AUTO_DROPS
            && JunkItemWhitelist.countAvailableInventoryJunk(player.getInventory(), config) > 0) {
            targetDropCount = observations.size() + 1;
            phase = ActionPhase.SOLVE_DROPPING;
            updateSolvingStatus(player);
            return;
        }

        rngManager.setSolving(false);
        rngManager.markDesynced("loomoffate.status.detail.velocity_mismatch");
        safetyGuard.reset();
        observations.clear();
        phase = ActionPhase.IDLE;
        restorePlayerState(player);
        status = new ActionStatusSnapshot(
            ActionPhase.IDLE,
            0,
            0,
            ActionSafetyGuard.ABORT_SOLVE_FAILED,
            new Object[0]
        );
        notifyBoth(player, ActionSafetyGuard.ABORT_SOLVE_FAILED);
    }

    private void updateSolvingStatus(LocalPlayer player) {
        status = new ActionStatusSnapshot(
            phase,
            observations.size(),
            targetDropCount,
            "loomoffate.hud.solving_progress",
            new Object[]{observations.size(), targetDropCount}
        );
        notifyOverlay(player, status.messageKey(), status.messageArgs());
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
}
