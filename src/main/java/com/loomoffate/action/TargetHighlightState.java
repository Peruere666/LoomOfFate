package com.loomoffate.action;

import com.loomoffate.enchant.SearchPlan;

/**
 * 持久化当前附魔搜索计划、剩余丢物/垫附魔步骤以及目标槽位高亮状态（线程安全）。
 */
public final class TargetHighlightState {
    private SearchPlan activePlan;
    private int remainingDrops;
    private int remainingPrePads;
    private boolean needsFinalRefresh;

    public synchronized void setActivePlan(SearchPlan plan) {
        if (plan == null) {
            clear();
            return;
        }
        this.activePlan = plan;
        this.remainingDrops = Math.max(0, plan.dropsRequired());
        this.remainingPrePads = Math.max(0, plan.prePadEnchants());
        this.needsFinalRefresh = plan.needsFinalRefresh();
    }

    public synchronized SearchPlan getActivePlan() {
        return activePlan;
    }

    public synchronized int getRemainingDrops() {
        return remainingDrops;
    }

    public synchronized void decrementRemainingDrops() {
        if (remainingDrops > 0) {
            remainingDrops--;
        }
    }

    public synchronized int getRemainingPrePads() {
        return remainingPrePads;
    }

    public synchronized boolean isNeedsFinalRefresh() {
        return needsFinalRefresh;
    }

    /**
     * 在玩家确认完成 1 次附魔并同步出新 32-bit xpSeed 后推进计划阶段。
     */
    public synchronized void onPlayerEnchanted(int newConfirmedXpSeed) {
        if (activePlan == null) {
            return;
        }
        if (remainingPrePads > 0) {
            remainingPrePads--;
            if (remainingDrops == 0 && needsFinalRefresh && newConfirmedXpSeed == activePlan.targetXpSeed()) {
                needsFinalRefresh = false;
            }
            return;
        }
        if (remainingDrops > 0) {
            if (newConfirmedXpSeed == activePlan.targetXpSeed()) {
                remainingDrops = 0;
                needsFinalRefresh = false;
            } else {
                clear();
            }
            return;
        }
        if (needsFinalRefresh) {
            if (newConfirmedXpSeed == activePlan.targetXpSeed()) {
                needsFinalRefresh = false;
            } else {
                clear();
            }
            return;
        }
        // 已处于最终目标附魔阶段，执行完毕后自动清除高亮。
        clear();
    }

    /**
     * 返回应高亮的目标附魔槽位索引 (0/1/2)，条件不满足时返回 -1。
     */
    public synchronized int getHighlightedSlotOrNegativeOne(int currentXpSeed) {
        if (activePlan == null) {
            return -1;
        }
        if (remainingPrePads == 0 && remainingDrops == 0 && !needsFinalRefresh
            && currentXpSeed == activePlan.targetXpSeed()) {
            return activePlan.targetSlot();
        }
        return -1;
    }

    public synchronized void clear() {
        this.activePlan = null;
        this.remainingDrops = 0;
        this.remainingPrePads = 0;
        this.needsFinalRefresh = false;
    }
}
