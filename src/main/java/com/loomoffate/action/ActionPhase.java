package com.loomoffate.action;

/**
 * 自动求解与自动丢物执行阶段。
 */
public enum ActionPhase {
    IDLE,
    SOLVE_ALIGNING_PITCH,  // 低头 90° 并等待 Rot 包同步服务端
    SOLVE_DROPPING,        // 丢 3~5 个杂物等待速度回包
    SOLVE_COMPUTING,       // 后台 LLL 求解中
    DROP_ALIGNING,         // 推进任务：初始化安全锚点与低头
    DROP_RUNNING,          // Tick 驱动定时安全丢物推进
    DROP_WAITING_REFILL,   // 当前可用杂物已丢尽，保持低头原地等待捡回续丢
    WAITING_PAD_ENCHANT    // 推进完成，等待用户按指引完成刷新/目标附魔
}
