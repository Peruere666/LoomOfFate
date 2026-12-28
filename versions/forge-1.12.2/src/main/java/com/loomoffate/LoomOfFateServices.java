package com.loomoffate;

import com.loomoffate.action.ActionSafetyGuard;
import com.loomoffate.action.AutoDropExecutor;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.action.TargetHighlightState;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.enchant.AsyncEnchantSearcher;
import com.loomoffate.gui.LoomOfFateGuiController;
import com.loomoffate.network.NettyPacketSniffer;
import com.loomoffate.rng.ShadowRngManager;
import com.loomoffate.rng.TrigTableMode;
import com.loomoffate.rng.VelocityEncoding;
import com.loomoffate.rng.XpSeedSyncMode;
import java.io.File;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * LoomOfFate MC 1.12.2 Forge client singleton service container (short/8000 + CLASSIC_FLOAT_TRUNC + MASKED_LOW_4_ZERO).
 */
public final class LoomOfFateServices {
    private static final Logger LOGGER = LogManager.getLogger("LoomOfFate/Config");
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
        Path configDir;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.gameDir != null) {
                configDir = new File(mc.gameDir, "config").toPath();
            } else {
                configDir = new File("config").toPath();
            }
        } catch (Throwable ignored) {
            configDir = new File("config").toPath();
        }
        init(configDir);
    }

    public static void init(Path configDir) {
        if (initialized) {
            return;
        }
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            Path resolvedDir = configDir != null ? configDir : new File("config").toPath();
            ConfigManager cfg = new ConfigManager(
                resolvedDir.resolve(ConfigManager.CONFIG_FILE_NAME),
                new Consumer<String>() {
                    @Override
                    public void accept(String msg) {
                        LOGGER.warn(msg);
                    }
                }
            );
            cfg.load();
            ShadowRngManager rng = new ShadowRngManager(
                VelocityEncoding.SHORT_8000,
                TrigTableMode.CLASSIC_FLOAT_TRUNC,
                XpSeedSyncMode.MASKED_LOW_4_ZERO
            );
            AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
            final TargetHighlightState highlight = new TargetHighlightState();
            rng.setEnchantConfirmedListener(new IntConsumer() {
                @Override
                public void accept(int newXpSeed) {
                    highlight.onPlayerEnchanted(newXpSeed);
                }
            });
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

    public static void resetTransientState(Minecraft mc, boolean disconnect) {
        NettyPacketSniffer.clearExactDropPoses();
        autoSolve().cancel(mc, ActionSafetyGuard.ABORT_USER_CANCEL);
        autoDrop().cancel(mc, ActionSafetyGuard.ABORT_USER_CANCEL);
        searcher().cancelCurrent();
        targetHighlight().clear();
        if (disconnect) {
            shadowRng().resetOnDisconnect();
        }
    }
}
