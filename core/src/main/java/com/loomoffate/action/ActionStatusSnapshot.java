package com.loomoffate.action;

/**
 * Immutable snapshot of controller execution progress and status message (Java 8 compatible).
 */
public final class ActionStatusSnapshot {
    private static final ActionStatusSnapshot IDLE =
        new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, "", new Object[0]);

    private final ActionPhase phase;
    private final int completedCount;
    private final int totalCount;
    private final String messageKey;
    private final Object[] messageArgs;

    public ActionStatusSnapshot(
        ActionPhase phase,
        int completedCount,
        int totalCount,
        String messageKey,
        Object[] messageArgs
    ) {
        this.phase = phase == null ? ActionPhase.IDLE : phase;
        this.completedCount = completedCount;
        this.totalCount = totalCount;
        this.messageKey = messageKey == null ? "" : messageKey;
        this.messageArgs = (messageArgs == null || messageArgs.length == 0) ? new Object[0] : messageArgs.clone();
    }

    public static ActionStatusSnapshot idle() {
        return IDLE;
    }

    public ActionPhase phase() {
        return phase;
    }

    public int completedCount() {
        return completedCount;
    }

    public int totalCount() {
        return totalCount;
    }

    public String messageKey() {
        return messageKey;
    }

    public Object[] messageArgs() {
        return messageArgs.length == 0 ? new Object[0] : messageArgs.clone();
    }
}
