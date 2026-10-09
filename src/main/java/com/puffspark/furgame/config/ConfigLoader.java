package com.puffspark.furgame.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.stream.JsonReader;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads and saves FurGameConfig to/from JSON/JSON5 format.
 * Utilizes lenient parsing to allow JSON5 style comments and relaxed formatting.
 */
public final class ConfigLoader {
    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .setLenient()
        .create();

    private ConfigLoader() {}

    /**
     * Loads configuration from a string.
     */
    public static FurGameConfig fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return FurGameConfig.createDefault();
        }
        try (StringReader stringReader = new StringReader(json);
             JsonReader jsonReader = new JsonReader(stringReader)) {
            jsonReader.setLenient(true);
            FurGameConfig config = GSON.fromJson(jsonReader, FurGameConfig.class);
            return config != null ? config : FurGameConfig.createDefault();
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse FurGame configuration from JSON", e);
        }
    }

    /**
     * Loads configuration from a Reader.
     */
    public static FurGameConfig fromReader(Reader reader) throws IOException {
        try (JsonReader jsonReader = new JsonReader(reader)) {
            jsonReader.setLenient(true);
            FurGameConfig config = GSON.fromJson(jsonReader, FurGameConfig.class);
            return config != null ? config : FurGameConfig.createDefault();
        } catch (Exception e) {
            throw new IOException("Failed to parse FurGame configuration from reader", e);
        }
    }

    /**
     * Loads configuration from a file path.
     */
    public static FurGameConfig load(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IOException("Config file not found at " + path);
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return fromReader(reader);
        }
    }

    /**
     * Loads configuration from a file path, or creates and writes defaults if it does not exist.
     */
    public static FurGameConfig loadOrCreate(Path path) {
        if (!Files.exists(path)) {
            FurGameConfig defaultConfig = FurGameConfig.createDefault();
            try {
                if (path.getParent() != null) {
                    Files.createDirectories(path.getParent());
                }
                save(defaultConfig, path);
            } catch (IOException e) {
                // If saving fails, still return default config
                return defaultConfig;
            }
            return defaultConfig;
        }

        try {
            return load(path);
        } catch (Exception e) {
            // Log and fallback to default
            System.err.println("Failed to load config from " + path + ", falling back to defaults: " + e.getMessage());
            return FurGameConfig.createDefault();
        }
    }

    /**
     * Saves configuration to a Writer.
     */
    public static void save(FurGameConfig config, Writer writer) throws IOException {
        GSON.toJson(config, writer);
    }

    /**
     * Saves configuration to a file path.
     */
    public static void save(FurGameConfig config, Path path) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            save(config, writer);
        }
    }

    /**
     * Serializes configuration to a JSON string.
     */
    public static String toJson(FurGameConfig config) {
        return GSON.toJson(config);
    }
}
