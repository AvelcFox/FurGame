package com.puffspark.furgame.test;

import java.util.Objects;
import java.util.UUID;

/**
 * Headless simulated player representing a participant in the match.
 * Tracks position, team assignment, game mode, connection state, and elimination status.
 */
public class SimulatedPlayer {
    private final UUID id;
    private final String name;
    private String teamId;
    private String worldKey;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private String gameMode; // "SURVIVAL", "SPECTATOR", "ADVENTURE", etc.
    private boolean connected;
    private boolean eliminated;

    public SimulatedPlayer(UUID id, String name) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.worldKey = "furgame:lobby";
        this.x = 0.0;
        this.y = 64.0;
        this.z = 0.0;
        this.yaw = 0.0f;
        this.pitch = 0.0f;
        this.gameMode = "ADVENTURE";
        this.connected = true;
        this.eliminated = false;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTeamId() {
        return teamId;
    }

    public void setTeamId(String teamId) {
        this.teamId = teamId;
    }

    public String getWorldKey() {
        return worldKey;
    }

    public void setWorldKey(String worldKey) {
        this.worldKey = worldKey;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getZ() {
        return z;
    }

    public void setZ(double z) {
        this.z = z;
    }

    public float getYaw() {
        return yaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    public float getPitch() {
        return pitch;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    public String getGameMode() {
        return gameMode;
    }

    public void setGameMode(String gameMode) {
        this.gameMode = gameMode;
    }

    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    public boolean isEliminated() {
        return eliminated;
    }

    public void setEliminated(boolean eliminated) {
        this.eliminated = eliminated;
    }

    public void setPosition(String worldKey, double x, double y, double z, float yaw, float pitch) {
        this.worldKey = worldKey;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SimulatedPlayer that = (SimulatedPlayer) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "SimulatedPlayer{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", teamId='" + teamId + '\'' +
                ", worldKey='" + worldKey + '\'' +
                ", pos=(" + x + ", " + y + ", " + z + ")" +
                ", mode='" + gameMode + '\'' +
                ", connected=" + connected +
                ", eliminated=" + eliminated +
                '}';
    }
}
