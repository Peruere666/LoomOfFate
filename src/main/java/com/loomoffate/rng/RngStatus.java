package com.loomoffate.rng;

/**
 * Synchronization state of the client-side shadow copy of {@code ServerPlayer.random}.
 */
public enum RngStatus {
    UNSYNCED,
    SOLVING,
    SYNCED,
    NEEDS_REVERIFY,
    DESYNCED
}
