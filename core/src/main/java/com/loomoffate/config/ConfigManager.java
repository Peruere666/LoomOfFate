package com.loomoffate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;

/**
 * Pure-Java configuration file reader/writer with zero Fabric/Forge/SLF4J dependencies.
 */
public final class ConfigManager {
    public static final String CONFIG_FILE_NAME = "loomoffate.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path configPath;
    private final Consumer<String> warnLogger;
    private LoomOfFateConfig config = new LoomOfFateConfig();

    public ConfigManager(Path configPath) {
        this(configPath, null);
    }

    public ConfigManager(Path configPath, Consumer<String> warnLogger) {
        this.configPath = configPath;
        this.warnLogger = warnLogger;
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
            warn("Failed to load config from " + configPath + ", using defaults: " + ex.getMessage());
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
            warn("Failed to save config to " + configPath + ": " + ex.getMessage());
        }
    }

    private void warn(String message) {
        if (warnLogger != null) {
            warnLogger.accept(message);
        }
    }
}
