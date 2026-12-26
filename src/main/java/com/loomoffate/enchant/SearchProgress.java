package com.loomoffate.enchant;

/**
 * Snapshot of asynchronous search progress reported to UI callbacks and polling callers.
 */
public record SearchProgress(int evaluatedSteps, int totalSteps, boolean running, boolean cancelled) {
    public static final SearchProgress IDLE = new SearchProgress(0, 0, false, false);
}
