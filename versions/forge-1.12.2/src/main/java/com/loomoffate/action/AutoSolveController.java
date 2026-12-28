package com.loomoffate.action;

import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.rng.DropObservation;
import com.loomoffate.rng.DropVelocitySolver;
import com.loomoffate.rng.SeedSolveResult;
import com.loomoffate.rng.ShadowRngManager;
import com.loomoffate.rng.TrigTableMode;
import com.loomoffate.rng.VelocityEncoding;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.network.play.client.CPacketPlayer;

import static com.loomoffate.action.ActionMessages.notifyBoth;
import static com.loomoffate.action.ActionMessages.notifyOverlay;

/**
 * MC 1.12.2 Forge auto look-down 90° drop solver controller (short/8000 + CLASSIC_FLOAT_TRUNC).
 */
public final class AutoSolveController {
    private static final float DOWN_PITCH_DEG = 90.0F;
    private static final int INITIAL_TARGET_DROPS = 4;
    private static final int MAX_AUTO_DROPS = 6;
    private static final int PITCH_SYNC_WAIT_TICKS = 1;
    private static final int SWAP_SYNC_WAIT_TICKS = 1;
    private static final int VELOCITY_WAIT_TIMEOUT_TICKS = 40;

    private final ShadowRngManager rngManager;
    private final ConfigManager configManager;
    private final ActionSafetyGuard safetyGuard = new ActionSafetyGuard();
    private final List<DropObservation> observations = new ArrayList<DropObservation>();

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
        if (mc == null || mc.player == null || mc.playerController == null || mc.world == null) {
            return false;
        }
        if (isRunning()) {
            return false;
        }
        EntityPlayerSP player = mc.player;
        LoomOfFateConfig config = configManager.get();
        int availableJunk = JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, config);
        if (availableJunk < INITIAL_TARGET_DROPS) {
            notifyBoth(player, ActionSafetyGuard.ABORT_NO_JUNK);
            status = new ActionStatusSnapshot(ActionPhase.IDLE, 0, INITIAL_TARGET_DROPS,
                ActionSafetyGuard.ABORT_NO_JUNK, new Object[0]);
            return false;
        }

        player.closeScreen();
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
        safetyGuard.captureAnchor(player.posX, player.posY, player.posZ, player.getHealth());
        capturePlayerState(player);

        sendLookDownPacket(player);
        rngManager.setSolving(true);
        phase = ActionPhase.SOLVE_ALIGNING_PITCH;
        status = new ActionStatusSnapshot(phase, 0, targetDropCount,
            "loomoffate.hud.solving_progress", new Object[]{Integer.valueOf(0), Integer.valueOf(targetDropCount)});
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
        }
    }

    public void onClientTick(Minecraft mc) {
        if (!isRunning()) {
            return;
        }
        if (mc == null || mc.player == null || mc.playerController == null || mc.world == null) {
            cancel(mc, ActionSafetyGuard.ABORT_HAZARD);
            return;
        }
        EntityPlayerSP player = mc.player;
        LoomOfFateConfig config = configManager.get();

        boolean needsJunk = phase != ActionPhase.SOLVE_COMPUTING;
        boolean hasJunk = !needsJunk
            || waitingForVelocity
            || JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, config) > 0;
        boolean screenOpen = !InventoryContext.isReady(mc, player);
        Optional<String> abortReason = safetyGuard.checkState(
            player.posX, player.posY, player.posZ, player.getHealth(),
            player.hurtTime, player.isEntityAlive(), screenOpen,
            player.isSprinting(), player.isInWater(), player.isHandActive(),
            rngManager.getStatus(), true, hasJunk
        );
        if (abortReason.isPresent()) {
            cancel(mc, abortReason.get());
            return;
        }

        if (phase == ActionPhase.SOLVE_ALIGNING_PITCH) {
            player.rotationPitch = DOWN_PITCH_DEG;
            if (waitTicks > 0) {
                waitTicks--;
                return;
            }
            phase = ActionPhase.SOLVE_DROPPING;
            updateSolvingStatus(player);
            return;
        }

        if (phase == ActionPhase.SOLVE_DROPPING) {
            if (Math.abs(player.rotationPitch - DOWN_PITCH_DEG) > 1.0e-4F) {
                sendLookDownPacket(player);
                waitTicks = PITCH_SYNC_WAIT_TICKS;
                phase = ActionPhase.SOLVE_ALIGNING_PITCH;
                return;
            }
            player.rotationPitch = DOWN_PITCH_DEG;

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

            InventoryPlayer inv = player.inventory;
            int hotbarSlot = JunkItemWhitelist.findNextHotbarJunkSlot(inv, config);
            if (hotbarSlot < 0) {
                int backpackSlot = JunkItemWhitelist.findNextBackpackJunkSlot(inv, config);
                if (backpackSlot < 0) {
                    cancel(mc, ActionSafetyGuard.ABORT_NO_JUNK);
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
                return;
            }

            if (inv.currentItem != hotbarSlot) {
                inv.currentItem = hotbarSlot;
                mc.playerController.updateController();
            }

            lastDropXRot = DOWN_PITCH_DEG;
            lastDropYRot = player.rotationYaw;
            waitingForVelocity = true;
            velocityTimeoutTicks = VELOCITY_WAIT_TIMEOUT_TICKS;
            player.dropItem(false);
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
            handleSolveResult(mc, player, config, result);
        }
    }

    public boolean onCandidateItemVelocity(double x, double y, double z, double vx, double vy, double vz) {
        if (phase != ActionPhase.SOLVE_DROPPING || !waitingForVelocity) {
            return false;
        }
        double horizSq = vx * vx + vz * vz;
        if (horizSq > 0.05D * 0.05D || vy < -0.35D || vy > -0.05D) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.player != null) {
            double dx = x - mc.player.posX;
            double dy = y - (mc.player.posY + mc.player.getEyeHeight());
            double dz = z - mc.player.posZ;
            if (dx * dx + dy * dy + dz * dz > 3.0D * 3.0D) {
                return false;
            }
        }

        observations.add(DropObservation.fromDecodedVelocity(
            vx, vy, vz, lastDropXRot, lastDropYRot,
            VelocityEncoding.SHORT_8000, TrigTableMode.CLASSIC_FLOAT_TRUNC
        ));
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
                new Object[]{Integer.valueOf(observations.size()), Integer.valueOf(targetDropCount)}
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

    private void startAsyncSolve(EntityPlayerSP player) {
        phase = ActionPhase.SOLVE_COMPUTING;
        final List<DropObservation> snapshot = new ArrayList<DropObservation>(observations);
        status = new ActionStatusSnapshot(
            phase,
            snapshot.size(),
            targetDropCount,
            "loomoffate.hud.solving_progress",
            new Object[]{Integer.valueOf(snapshot.size()), Integer.valueOf(targetDropCount)}
        );
        notifyOverlay(player, status.messageKey(), status.messageArgs());
        solveFuture = CompletableFuture.supplyAsync(new Supplier<SeedSolveResult>() {
            @Override
            public SeedSolveResult get() {
                return DropVelocitySolver.solve(snapshot);
            }
        });
    }

    private void handleSolveResult(Minecraft mc, EntityPlayerSP player, LoomOfFateConfig config, SeedSolveResult result) {
        if (result != null && result.status() == SeedSolveResult.Status.UNIQUE) {
            rngManager.setSolving(false);
            rngManager.setSyncedState(result.internalStateAfterLastDrop(), "loomoffate.status.detail.solved_drop");
            safetyGuard.reset();
            observations.clear();
            phase = ActionPhase.IDLE;
            restorePlayerState(mc, player);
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

        if (observations.size() < MAX_AUTO_DROPS
            && JunkItemWhitelist.countAvailableInventoryJunk(player.inventory, config) > 0) {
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
        restorePlayerState(mc, player);
        status = new ActionStatusSnapshot(
            ActionPhase.IDLE,
            0,
            0,
            ActionSafetyGuard.ABORT_SOLVE_FAILED,
            new Object[0]
        );
        notifyBoth(player, ActionSafetyGuard.ABORT_SOLVE_FAILED);
    }

    private void updateSolvingStatus(EntityPlayerSP player) {
        status = new ActionStatusSnapshot(
            phase,
            observations.size(),
            targetDropCount,
            "loomoffate.hud.solving_progress",
            new Object[]{Integer.valueOf(observations.size()), Integer.valueOf(targetDropCount)}
        );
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
                player.rotationYaw,
                pitchToRestore,
                player.onGround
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
                player.rotationYaw,
                DOWN_PITCH_DEG,
                player.onGround
            ));
        }
    }
}
