package com.loomoffate.enchant;

/**
 * Snapshot of asynchronous search progress reported to UI callbacks and polling callers.
 */
public final class SearchProgress {
    public static final SearchProgress IDLE = new SearchProgress(0, 0, false, false);

    private final int evaluatedSteps;
    private final int totalSteps;
    private final boolean running;
    private final boolean cancelled;

    public SearchProgress(int evaluatedSteps, int totalSteps, boolean running, boolean cancelled) {
        this.evaluatedSteps = evaluatedSteps;
        this.totalSteps = totalSteps;
        this.running = running;
        this.cancelled = cancelled;
    }

    public int evaluatedSteps() {
        return evaluatedSteps;
    }

    public int totalSteps() {
        return totalSteps;
    }

    public boolean running() {
        return running;
    }

    public boolean cancelled() {
        return cancelled;
    }
}
