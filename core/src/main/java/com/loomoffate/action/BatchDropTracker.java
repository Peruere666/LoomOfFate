package com.loomoffate.action;

/**
 * Headless state tracker for multi-batch auto-dropping with automatic pickup refill wait and resume.
 */
public final class BatchDropTracker {
    public static final int MAX_REFILL_WAIT_TICKS = 120;
    public static final int REFILL_HUD_REFRESH_INTERVAL_TICKS = 10;

    public enum RefillTickResult {
        WAIT,
        RESUME,
        TIMEOUT
    }

    public enum PostDropDecision {
        FINISH,
        WAIT_REFILL,
        CONTINUE
    }

    private int planTotalDrops;
    private int completedDrops;
    private int batchNumber;
    private int refillWaitTicks;

    public boolean canStart(int availableJunk) {
        return availableJunk >= 1;
    }

    public void begin(int planRequiredDrops, int dropsNeeded) {
        int safeNeeded = Math.max(0, dropsNeeded);
        this.planTotalDrops = Math.max(safeNeeded, Math.max(0, planRequiredDrops));
        this.completedDrops = Math.max(0, this.planTotalDrops - safeNeeded);
        this.batchNumber = 1;
        this.refillWaitTicks = 0;
    }

    public void reset() {
        this.planTotalDrops = 0;
        this.completedDrops = 0;
        this.batchNumber = 0;
        this.refillWaitTicks = 0;
    }

    public int planTotalDrops() {
        return planTotalDrops;
    }

    public int completedDrops() {
        return completedDrops;
    }

    public int batchNumber() {
        return batchNumber;
    }

    public int refillWaitTicks() {
        return refillWaitTicks;
    }

    public int remainingDrops() {
        return Math.max(0, planTotalDrops - completedDrops);
    }

    public void recordOneDrop() {
        completedDrops++;
    }

    public boolean isComplete(int stateRemainingDrops) {
        return stateRemainingDrops <= 0 || completedDrops >= planTotalDrops;
    }

    public void enterWaitingRefill() {
        refillWaitTicks = 0;
    }

    public RefillTickResult tickWaitingRefill(int availableJunk) {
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

    public boolean shouldRefreshRefillHud() {
        return refillWaitTicks > 0 && (refillWaitTicks % REFILL_HUD_REFRESH_INTERVAL_TICKS) == 0;
    }

    public PostDropDecision evaluateAfterDropBatch(int stateRemainingDrops, boolean waitingSwap, int availableJunk) {
        if (isComplete(stateRemainingDrops)) {
            return PostDropDecision.FINISH;
        }
        if (!waitingSwap && availableJunk <= 0) {
            return PostDropDecision.WAIT_REFILL;
        }
        return PostDropDecision.CONTINUE;
    }
}
