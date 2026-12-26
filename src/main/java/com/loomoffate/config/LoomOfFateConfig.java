package com.loomoffate.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * LoomOfFate 客户端配置模型（Gson 序列化）。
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

    public int dropIntervalTicks = 2;              // 自动丢物间隔 (1..10 ticks)
    public int dropsPerTick = 1;                   // 每触发周期丢弃数量 (1..4)
    public int defaultMaxDrops = 2000;             // 默认搜索最大丢物数 (1..200000)
    public boolean enablePadEnchantCombo = true;   // 是否启用「垫1次低级附魔+丢物」组合方案
    public int padEnchantPenaltyDrops = 8;         // 比较综合代价时 1 次垫附魔等效丢物数
    public boolean sidebarExpanded = true;         // 侧边栏折叠状态持久化
    public boolean showFullTooltipOnCurrent = true;// 即使仅还原出当前32-bit xpSeed也透视当前词条
    public List<String> extraJunkItemIds = new ArrayList<>(); // 额外允许的杂物物品 ID
    public List<String> protectedItemIds = new ArrayList<>(); // 用户手动强制禁止丢弃的物品 ID

    /**
     * 对所有配置字段执行合法区间裁剪与物品 ID 列表规范化。
     */
    public void sanitize() {
        dropIntervalTicks = Math.clamp(dropIntervalTicks, MIN_DROP_INTERVAL_TICKS, MAX_DROP_INTERVAL_TICKS);
        dropsPerTick = Math.clamp(dropsPerTick, MIN_DROPS_PER_TICK, MAX_DROPS_PER_TICK);
        defaultMaxDrops = Math.clamp(defaultMaxDrops, MIN_DEFAULT_MAX_DROPS, MAX_DEFAULT_MAX_DROPS);
        padEnchantPenaltyDrops = Math.clamp(padEnchantPenaltyDrops, MIN_PAD_PENALTY_DROPS, MAX_PAD_PENALTY_DROPS);
        extraJunkItemIds = sanitizeItemIdList(extraJunkItemIds);
        protectedItemIds = sanitizeItemIdList(protectedItemIds);
    }

    /**
     * 将物品 ID 规范化为小写且带命名空间的格式（默认补全 {@code minecraft:}）。
     */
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
            return new ArrayList<>();
        }
        Set<String> deduped = new LinkedHashSet<>();
        for (String entry : source) {
            String normalized = normalizeItemId(entry);
            if (!normalized.isEmpty()) {
                deduped.add(normalized);
            }
        }
        return new ArrayList<>(deduped);
    }
}
