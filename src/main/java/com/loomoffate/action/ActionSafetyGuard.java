package com.loomoffate.action;

import com.loomoffate.rng.RngStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.Optional;

/**
 * 自动执行安全护栏：检测位移、开屏（含 ESC 暂停菜单）、受伤、疾跑、涉水、进食、杂物耗尽与 RNG 失步。
 */
public final class ActionSafetyGuard {
    public static final double MAX_ALLOWED_DISPLACEMENT = 0.05d;

    public static final String ABORT_MOVED = "loomoffate.action.abort.moved";
    public static final String ABORT_SCREEN_OPENED = "loomoffate.action.abort.screen_opened";
    public static final String ABORT_NO_JUNK = "loomoffate.action.abort.no_junk";
    public static final String ABORT_NO_JUNK_DROP = "loomoffate.action.abort.no_junk_drop";
    public static final String ABORT_DESYNC = "loomoffate.action.abort.desync";
    public static final String ABORT_HAZARD = "loomoffate.action.abort.hazard";
    public static final String ABORT_USER_CANCEL = "loomoffate.action.abort.user_cancel";
    public static final String ABORT_TIMEOUT = "loomoffate.action.abort.timeout";
    public static final String ABORT_SOLVE_FAILED = "loomoffate.action.abort.solve_failed";

    private boolean anchored;
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private float anchorHealth;

    public void captureAnchor(double x, double y, double z, float health) {
        this.anchorX = x;
        this.anchorY = y;
        this.anchorZ = z;
        this.anchorHealth = health;
        this.anchored = true;
    }

    public void captureAnchor(LocalPlayer player) {
        if (player == null) {
            reset();
            return;
        }
        captureAnchor(player.getX(), player.getY(), player.getZ(), player.getHealth());
    }

    public void reset() {
        this.anchored = false;
        this.anchorX = 0.0d;
        this.anchorY = 0.0d;
        this.anchorZ = 0.0d;
        this.anchorHealth = 0.0f;
    }

    public boolean isAnchored() {
        return anchored;
    }

    public Optional<String> check(Minecraft mc, RngStatus rngStatus, boolean allowNonSyncedRng, boolean hasJunk) {
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            return Optional.of(ABORT_HAZARD);
        }
        LocalPlayer player = mc.player;
        if (!anchored) {
            captureAnchor(player);
        }
        boolean screenOpen = mc.gui != null && mc.gui.screen() != null;
        return evaluateState(
            anchorX,
            anchorY,
            anchorZ,
            anchorHealth,
            player.getX(),
            player.getY(),
            player.getZ(),
            player.getHealth(),
            player.hurtTime,
            player.isAlive(),
            screenOpen,
            player.isSprinting(),
            player.isInWater(),
            player.isUsingItem(),
            rngStatus,
            allowNonSyncedRng,
            hasJunk
        );
    }

    public static boolean hasExceededDisplacement(
        double anchorX,
        double anchorY,
        double anchorZ,
        double curX,
        double curY,
        double curZ,
        double maxDisplacement
    ) {
        double dx = curX - anchorX;
        double dy = curY - anchorY;
        double dz = curZ - anchorZ;
        return (dx * dx + dy * dy + dz * dz) > (maxDisplacement * maxDisplacement);
    }

    /**
     * 纯 Java 安全判定函数，供无头单元测试直接覆盖所有中止分支。
     */
    public static Optional<String> evaluateState(
        double anchorX,
        double anchorY,
        double anchorZ,
        float anchorHealth,
        double curX,
        double curY,
        double curZ,
        float curHealth,
        int hurtTime,
        boolean alive,
        boolean screenOpen,
        boolean sprinting,
        boolean inWater,
        boolean usingItem,
        RngStatus rngStatus,
        boolean allowNonSyncedRng,
        boolean hasJunk
    ) {
        if (!alive || curHealth < anchorHealth - 1.0e-4f || hurtTime > 0) {
            return Optional.of(ABORT_HAZARD);
        }
        if (screenOpen) {
            return Optional.of(ABORT_SCREEN_OPENED);
        }
        if (!allowNonSyncedRng && rngStatus == RngStatus.DESYNCED) {
            return Optional.of(ABORT_DESYNC);
        }
        if (hasExceededDisplacement(anchorX, anchorY, anchorZ, curX, curY, curZ, MAX_ALLOWED_DISPLACEMENT)) {
            return Optional.of(ABORT_MOVED);
        }
        if (sprinting || inWater || usingItem) {
            return Optional.of(ABORT_HAZARD);
        }
        if (!hasJunk) {
            return Optional.of(ABORT_NO_JUNK);
        }
        return Optional.empty();
    }
}
