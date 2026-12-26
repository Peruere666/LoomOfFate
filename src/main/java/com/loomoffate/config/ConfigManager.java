package com.loomoffate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 负责读写 {@code config/loomoffate.json} 的配置管理器。
 */
public final class ConfigManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("LoomOfFate/Config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String CONFIG_FILE_NAME = "loomoffate.json";

    private final Path configPath;
    private LoomOfFateConfig config = new LoomOfFateConfig();

    public ConfigManager() {
        this(FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE_NAME));
    }

    public ConfigManager(Path configPath) {
        this.configPath = configPath;
        this.config.sanitize();
    }

    public LoomOfFateConfig get() {
        if (config == null) {
            config = new LoomOfFateConfig();
            config.sanitize();
        }
        return config;
    }

    public Path getConfigPath() {
        return configPath;
    }

    public void load() {
        if (configPath == null) {
            config = new LoomOfFateConfig();
            config.sanitize();
            return;
        }
        if (Files.notExists(configPath)) {
            config = new LoomOfFateConfig();
            config.sanitize();
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            LoomOfFateConfig loaded = GSON.fromJson(reader, LoomOfFateConfig.class);
            config = loaded != null ? loaded : new LoomOfFateConfig();
        } catch (IOException | JsonParseException ex) {
            LOGGER.warn("Failed to load config from {}, using defaults: {}", configPath, ex.getMessage());
            config = new LoomOfFateConfig();
        }
        config.sanitize();
    }

    public void save() {
        if (configPath == null) {
            return;
        }
        LoomOfFateConfig current = get();
        current.sanitize();
        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempPath = configPath.resolveSibling(configPath.getFileName().toString() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(tempPath, StandardCharsets.UTF_8)) {
                GSON.toJson(current, writer);
            }
            try {
                Files.move(tempPath, configPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempPath, configPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            LOGGER.warn("Failed to save config to {}: {}", configPath, ex.getMessage());
        }
    }
}
