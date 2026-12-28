package com.loomoffate.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * LoomOfFate client configuration model (Gson-serialized, Java 8 compatible).
 */
public final class LoomOfFateConfig {
    public static final int MIN_DROP_INTERVAL_TICKS = 1;
    public static final int MAX_DROP_INTERVAL_TICKS = 10;
    public static final int MIN_DROPS_PER_TICK = 1;
    public static final int MAX_DROPS_PER_TICK = 4;
    public static final int MIN_DEFAULT_MAX_DROPS = 1;
    public static final int MAX_DEFAULT_MAX_DROPS = 200_000;
    public static final int MIN_PAD_PENALTY_DROPS = 0;
    public static final int MAX_PAD_PENALTY_DROPS = 1_000;

    public int dropIntervalTicks = 2;
    public int dropsPerTick = 1;
    public int defaultMaxDrops = 2000;
    public boolean enablePadEnchantCombo = true;
    public int padEnchantPenaltyDrops = 8;
    public boolean sidebarExpanded = true;
    public boolean showFullTooltipOnCurrent = true;
    public List<String> extraJunkItemIds = new ArrayList<String>();
    public List<String> protectedItemIds = new ArrayList<String>();

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    public void sanitize() {
        dropIntervalTicks = clamp(dropIntervalTicks, MIN_DROP_INTERVAL_TICKS, MAX_DROP_INTERVAL_TICKS);
        dropsPerTick = clamp(dropsPerTick, MIN_DROPS_PER_TICK, MAX_DROPS_PER_TICK);
        defaultMaxDrops = clamp(defaultMaxDrops, MIN_DEFAULT_MAX_DROPS, MAX_DEFAULT_MAX_DROPS);
        padEnchantPenaltyDrops = clamp(padEnchantPenaltyDrops, MIN_PAD_PENALTY_DROPS, MAX_PAD_PENALTY_DROPS);
        extraJunkItemIds = sanitizeItemIdList(extraJunkItemIds);
        protectedItemIds = sanitizeItemIdList(protectedItemIds);
    }

    public static String normalizeItemId(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.indexOf(':') >= 0 ? trimmed : "minecraft:" + trimmed;
    }

    private static List<String> sanitizeItemIdList(List<String> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<String>();
        }
        Set<String> deduped = new LinkedHashSet<String>();
        for (String entry : source) {
            String normalized = normalizeItemId(entry);
            if (!normalized.isEmpty()) {
                deduped.add(normalized);
            }
        }
        return new ArrayList<String>(deduped);
    }
}
