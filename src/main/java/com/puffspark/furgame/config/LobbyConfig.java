package com.puffspark.furgame.config;

/**
 * Lobby dimension spawn configuration.
 */
public class LobbyConfig {
    private String dimensionKey = "furgame:lobby";
    private double spawnX = 0.5;
    private double spawnY = 65.0;
    private double spawnZ = 0.5;
    private float spawnYaw = 0.0f;
    private float spawnPitch = 0.0f;
    private boolean autoTeleportOnJoin = true;

    public LobbyConfig() {}

    public LobbyConfig(String dimensionKey, double spawnX, double spawnY, double spawnZ, float spawnYaw, float spawnPitch) {
        this.dimensionKey = dimensionKey;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
        this.spawnYaw = spawnYaw;
        this.spawnPitch = spawnPitch;
        this.autoTeleportOnJoin = true;
    }

    public LobbyConfig(String dimensionKey, double spawnX, double spawnY, double spawnZ, float spawnYaw, float spawnPitch, boolean autoTeleportOnJoin) {
        this.dimensionKey = dimensionKey;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
        this.spawnYaw = spawnYaw;
        this.spawnPitch = spawnPitch;
        this.autoTeleportOnJoin = autoTeleportOnJoin;
    }

    public boolean isAutoTeleportOnJoin() {
        return autoTeleportOnJoin;
    }

    public void setAutoTeleportOnJoin(boolean autoTeleportOnJoin) {
        this.autoTeleportOnJoin = autoTeleportOnJoin;
    }

    public String getDimensionKey() {
        return dimensionKey;
    }

    public void setDimensionKey(String dimensionKey) {
        this.dimensionKey = dimensionKey;
    }

    public double getSpawnX() {
        return spawnX;
    }

    public void setSpawnX(double spawnX) {
        this.spawnX = spawnX;
    }

    public double getSpawnY() {
        return spawnY;
    }

    public void setSpawnY(double spawnY) {
        this.spawnY = spawnY;
    }

    public double getSpawnZ() {
        return spawnZ;
    }

    public void setSpawnZ(double spawnZ) {
        this.spawnZ = spawnZ;
    }

    public float getSpawnYaw() {
        return spawnYaw;
    }

    public void setSpawnYaw(float spawnYaw) {
        this.spawnYaw = spawnYaw;
    }

    public float getSpawnPitch() {
        return spawnPitch;
    }

    public void setSpawnPitch(float spawnPitch) {
        this.spawnPitch = spawnPitch;
    }
}
