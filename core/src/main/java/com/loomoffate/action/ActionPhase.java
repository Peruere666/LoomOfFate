package com.loomoffate.action;

/**
 * Execution phases for auto-solve and multi-batch auto-drop controllers.
 */
public enum ActionPhase {
    IDLE,
    SOLVE_ALIGNING_PITCH,
    SOLVE_DROPPING,
    SOLVE_COMPUTING,
    DROP_ALIGNING,
    DROP_RUNNING,
    DROP_WAITING_REFILL,
    WAITING_PAD_ENCHANT
}
