package com.loomoffate.enchant;

/**
 * Search strategy controlling which LCG mod-4 phases are explored.
 */
public enum SearchMode {
    /** Evaluate only CURRENT_TABLE and pure drops + 1 refresh enchant (4d + 1). */
    DROP_ONLY,
    /** Also evaluate 1 pre-pad low-level enchant + drops + 1 refresh enchant (4d + 2). */
    DROP_AND_PAD_COMBO
}
