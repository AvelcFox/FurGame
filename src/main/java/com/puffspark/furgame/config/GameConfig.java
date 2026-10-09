package com.puffspark.furgame.config;

/**
 * Alias for FurGameConfig for convenience and compatibility across documentation references.
 */
public class GameConfig extends FurGameConfig {
    public static GameConfig createDefault() {
        GameConfig config = new GameConfig();
        return config;
    }
}
