package com.loomoffate;

import com.loomoffate.action.AutoDropExecutor;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.action.TargetHighlightState;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.enchant.AsyncEnchantSearcher;
import com.loomoffate.gui.LoomOfFateGuiController;
import com.loomoffate.rng.ShadowRngManager;
import com.loomoffate.rng.TrigTableMode;
import com.loomoffate.rng.VelocityEncoding;
import com.loomoffate.rng.XpSeedSyncMode;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * LoomOfFate MC 1.21.4 客户端单例服务容器（short/8000 + CLASSIC_FLOAT_TRUNC）。
 */
public final class LoomOfFateServices {
    private static final Logger LOGGER = LoggerFactory.getLogger("LoomOfFate/Config");
    private static final Object LOCK = new Object();

    private static volatile boolean initialized;
    private static ConfigManager configManager;
    private static ShadowRngManager shadowRngManager;
    private static AsyncEnchantSearcher enchantSearcher;
    private static TargetHighlightState targetHighlightState;
    private static AutoSolveController autoSolveController;
    private static AutoDropExecutor autoDropExecutor;
    private static LoomOfFateGuiController guiController;

    private LoomOfFateServices() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            ConfigManager cfg = new ConfigManager(
                FabricLoader.getInstance().getConfigDir().resolve(ConfigManager.CONFIG_FILE_NAME),
                LOGGER::warn
            );
            cfg.load();
            ShadowRngManager rng = new ShadowRngManager(
                VelocityEncoding.SHORT_8000,
                TrigTableMode.CLASSIC_FLOAT_TRUNC,
                XpSeedSyncMode.LOW_16_BITS
            );
            AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
            TargetHighlightState highlight = new TargetHighlightState();
            rng.setEnchantConfirmedListener(highlight::onPlayerEnchanted);
            AutoSolveController solve = new AutoSolveController(rng, cfg);
            AutoDropExecutor drop = new AutoDropExecutor(rng, cfg, highlight);
            LoomOfFateGuiController gui = new LoomOfFateGuiController(
                cfg, rng, searcher, solve, drop, highlight
            );

            configManager = cfg;
            shadowRngManager = rng;
            enchantSearcher = searcher;
            targetHighlightState = highlight;
            autoSolveController = solve;
            autoDropExecutor = drop;
            guiController = gui;
            initialized = true;
        }
    }

    private static void ensureInit() {
        if (!initialized) {
            init();
        }
    }

    public static ConfigManager config() {
        ensureInit();
        return configManager;
    }

    public static ShadowRngManager shadowRng() {
        ensureInit();
        return shadowRngManager;
    }

    public static AsyncEnchantSearcher searcher() {
        ensureInit();
        return enchantSearcher;
    }

    public static TargetHighlightState targetHighlight() {
        ensureInit();
        return targetHighlightState;
    }

    public static AutoSolveController autoSolve() {
        ensureInit();
        return autoSolveController;
    }

    public static AutoDropExecutor autoDrop() {
        ensureInit();
        return autoDropExecutor;
    }

    public static LoomOfFateGuiController gui() {
        ensureInit();
        return guiController;
    }
}
