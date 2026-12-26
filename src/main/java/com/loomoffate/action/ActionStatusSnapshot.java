package com.loomoffate.action;

/**
 * 自动执行器的实时只读状态快照，供 HUD 与侧边栏展示。
 */
public record ActionStatusSnapshot(
    ActionPhase phase,
    int completedCount,
    int totalCount,
    String messageKey,
    Object[] messageArgs
) {
    public ActionStatusSnapshot {
        phase = phase == null ? ActionPhase.IDLE : phase;
        messageKey = messageKey == null ? "" : messageKey;
        messageArgs = messageArgs == null ? new Object[0] : messageArgs.clone();
    }

    public static ActionStatusSnapshot idle() {
        return new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, "", new Object[0]);
    }
}
