package com.puffspark.furgame.team;

import com.puffspark.furgame.territory.Vec2d;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Encapsulates runtime team state (members, base position, bed status, elimination).
 */
public class TeamData {
    private final String id;
    private final int index; // 0..7
    private final Set<UUID> members = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<UUID> eliminatedPlayers = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile String displayName;
    private volatile String color;
    private volatile Vec2d basePosition;
    private volatile double spawnY = 64.0;
    private volatile float spawnYaw = 0.0f;
    private volatile float spawnPitch = 0.0f;
    private volatile Vec2d bedPosition;
    private volatile double bedY = 65.0;
    private volatile Double shopX;
    private volatile Double shopY;
    private volatile Double shopZ;
    private volatile Float shopYaw;
    private volatile boolean bedAlive = true;
    private volatile boolean eliminated = false;

    public TeamData(String id, int index, Vec2d basePosition, Vec2d bedPosition) {
        this(id, index, basePosition, bedPosition, 65.0);
    }

    public TeamData(String id, int index, Vec2d basePosition, Vec2d bedPosition, double bedY) {
        this(id, index, basePosition, bedPosition, bedY, null, null);
    }

    public TeamData(String id, int index, Vec2d basePosition, Vec2d bedPosition, double bedY, String displayName, String color) {
        this.id = id;
        this.index = index;
        this.basePosition = basePosition;
        this.bedPosition = bedPosition;
        this.bedY = bedY;
        this.displayName = displayName;
        this.color = color;
    }

    public String getDisplayName() {
        return displayName != null && !displayName.isBlank() ? displayName : "Команда " + (index + 1);
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getColor() {
        return color != null ? color : "red";
    }

    public void setColor(String color) {
        this.color = color;
    }

    public void setBasePosition(Vec2d basePosition) {
        this.basePosition = basePosition;
    }

    public double getSpawnY() { return spawnY; }
    public void setSpawnY(double spawnY) { this.spawnY = spawnY; }

    public float getSpawnYaw() { return spawnYaw; }
    public void setSpawnYaw(float spawnYaw) { this.spawnYaw = spawnYaw; }

    public float getSpawnPitch() { return spawnPitch; }
    public void setSpawnPitch(float spawnPitch) { this.spawnPitch = spawnPitch; }

    public void setSpawn(double x, double y, double z, float yaw, float pitch) {
        this.basePosition = new Vec2d(x, z);
        this.spawnY = y;
        this.spawnYaw = yaw;
        this.spawnPitch = pitch;
    }

    public void setBedPosition(Vec2d bedPosition) {
        this.bedPosition = bedPosition;
    }

    public void setBed(double x, double y, double z) {
        this.bedPosition = new Vec2d(x, z);
        this.bedY = y;
    }

    public double getBedY() {
        return bedY;
    }

    public void setBedY(double bedY) {
        this.bedY = bedY;
    }

    public Double getShopX() { return shopX; }
    public Double getShopY() { return shopY; }
    public Double getShopZ() { return shopZ; }
    public Float getShopYaw() { return shopYaw; }

    public void setShop(double x, double y, double z, float yaw) {
        this.shopX = x;
        this.shopY = y;
        this.shopZ = z;
        this.shopYaw = yaw;
    }

    public boolean hasCustomShop() {
        return shopX != null && shopY != null && shopZ != null;
    }

    public String getId() {
        return id;
    }

    public int getIndex() {
        return index;
    }

    public Set<UUID> getMembers() {
        return members;
    }

    public boolean addPlayer(UUID playerId) {
        if (members.size() >= 4) {
            return false;
        }
        return members.add(playerId);
    }

    public boolean removePlayer(UUID playerId) {
        eliminatedPlayers.remove(playerId);
        return members.remove(playerId);
    }

    public boolean containsPlayer(UUID playerId) {
        return members.contains(playerId);
    }

    public boolean isBedAlive() {
        return bedAlive;
    }

    public void setBedAlive(boolean bedAlive) {
        this.bedAlive = bedAlive;
    }

    public boolean isEliminated() {
        return eliminated;
    }

    public void setEliminated(boolean eliminated) {
        this.eliminated = eliminated;
    }

    public Vec2d getBasePosition() {
        return basePosition;
    }

    public Vec2d getBedPosition() {
        return bedPosition;
    }

    public void markPlayerEliminated(UUID playerId) {
        if (members.contains(playerId)) {
            eliminatedPlayers.add(playerId);
            if (eliminatedPlayers.size() >= members.size()) {
                this.eliminated = true;
            }
        }
    }

    public boolean isPlayerEliminated(UUID playerId) {
        return eliminatedPlayers.contains(playerId);
    }

    public boolean hasLivingPlayers() {
        return eliminatedPlayers.size() < members.size();
    }

    // Team Base / Bed Upgrades
    private volatile int generatorLevel = 0; // 0 = disabled (not unlocked), 1 = Iron, 2 = Iron+Gold, 3 = Hyper Forge
    private volatile boolean baseAlarmActive = false;
    private volatile boolean bedFatigueTrapActive = false;
    private volatile boolean sharpnessActive = false;
    private volatile int protectionLevel = 0;
    private volatile boolean forgeHasteActive = false;

    public int getGeneratorLevel() { return generatorLevel; }
    public void setGeneratorLevel(int level) { this.generatorLevel = level; }
    public boolean isGeneratorUnlocked() { return generatorLevel > 0; }

    public boolean isBaseAlarmActive() { return baseAlarmActive; }
    public void setBaseAlarmActive(boolean active) { this.baseAlarmActive = active; }

    public boolean isBedFatigueTrapActive() { return bedFatigueTrapActive; }
    public void setBedFatigueTrapActive(boolean active) { this.bedFatigueTrapActive = active; }

    public boolean isSharpnessActive() { return sharpnessActive; }
    public void setSharpnessActive(boolean active) { this.sharpnessActive = active; }

    public int getProtectionLevel() { return protectionLevel; }
    public void setProtectionLevel(int level) { this.protectionLevel = level; }

    public boolean isForgeHasteActive() { return forgeHasteActive; }
    public void setForgeHasteActive(boolean active) { this.forgeHasteActive = active; }

    public void reset() {
        this.bedAlive = true;
        this.eliminated = false;
        this.eliminatedPlayers.clear();
        this.generatorLevel = 0;
        this.baseAlarmActive = false;
        this.bedFatigueTrapActive = false;
        this.sharpnessActive = false;
        this.protectionLevel = 0;
        this.forgeHasteActive = false;
    }
}
