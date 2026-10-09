package com.puffspark.furgame.test;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory recording adapter simulating the server abstraction.
 * Captures all observable server effects (teleports, game modes, barriers, messages, sounds)
 * for opaque-box assertions.
 */
public class RecordingTestServerAdapter {

    public record TeleportEvent(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch, long tick) {}
    public record TitleEvent(String title, String subtitle, int fadeIn, int stay, int fadeOut, long tick) {}
    public record SoundEvent(String soundId, float volume, float pitch, long tick) {}
    public record BarrierSegment(double x, double y, double z, float yaw, float length, float height, long tick) {}

    private final List<TeleportEvent> teleports = new CopyOnWriteArrayList<>();
    private final List<TitleEvent> titles = new CopyOnWriteArrayList<>();
    private final List<SoundEvent> sounds = new CopyOnWriteArrayList<>();
    private final List<String> broadcastMessages = new CopyOnWriteArrayList<>();
    private final List<BarrierSegment> activeBarriers = new CopyOnWriteArrayList<>();
    private final List<BarrierSegment> totalSpawnedBarriers = new CopyOnWriteArrayList<>();
    private final Map<UUID, String> playerGameModes = new ConcurrentHashMap<>();

    private long currentTick = 0;

    public void broadcastMessage(String message) {
        broadcastMessages.add(message);
    }

    public void broadcastTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        titles.add(new TitleEvent(title, subtitle, fadeIn, stay, fadeOut, currentTick));
    }

    public void playSound(String soundId, float volume, float pitch) {
        sounds.add(new SoundEvent(soundId, volume, pitch, currentTick));
    }

    public void teleportPlayer(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch) {
        teleports.add(new TeleportEvent(playerId, worldKey, x, y, z, yaw, pitch, currentTick));
    }

    public void setPlayerGameMode(UUID playerId, String gameMode) {
        playerGameModes.put(playerId, gameMode);
    }

    public void spawnBarrierSegment(double x, double y, double z, float yaw, float length, float height) {
        BarrierSegment segment = new BarrierSegment(x, y, z, yaw, length, height, currentTick);
        activeBarriers.add(segment);
        totalSpawnedBarriers.add(segment);
    }

    public void removeAllBarriers() {
        activeBarriers.clear();
    }

    public long getCurrentTick() {
        return currentTick;
    }

    public void setTick(long tick) {
        this.currentTick = tick;
    }

    public void advanceTick(long ticks) {
        if (ticks < 0) {
            throw new IllegalArgumentException("Cannot advance negative ticks: " + ticks);
        }
        this.currentTick += ticks;
    }

    // Query methods for assertions
    public List<TeleportEvent> getTeleports() {
        return Collections.unmodifiableList(teleports);
    }

    public List<TeleportEvent> getTeleportsForPlayer(UUID playerId) {
        List<TeleportEvent> result = new ArrayList<>();
        for (TeleportEvent event : teleports) {
            if (event.playerId().equals(playerId)) {
                result.add(event);
            }
        }
        return result;
    }

    public List<String> getBroadcastMessages() {
        return Collections.unmodifiableList(broadcastMessages);
    }

    public List<TitleEvent> getBroadcastTitles() {
        return Collections.unmodifiableList(titles);
    }

    public List<SoundEvent> getSounds() {
        return Collections.unmodifiableList(sounds);
    }

    public List<BarrierSegment> getActiveBarriers() {
        return Collections.unmodifiableList(activeBarriers);
    }

    public int getActiveBarriersCount() {
        return activeBarriers.size();
    }

    public int getTotalSpawnedBarriersCount() {
        return totalSpawnedBarriers.size();
    }

    public String getPlayerGameMode(UUID playerId) {
        return playerGameModes.getOrDefault(playerId, "UNKNOWN");
    }

    public Map<UUID, String> getAllPlayerGameModes() {
        return Collections.unmodifiableMap(playerGameModes);
    }

    public void clearRecordings() {
        teleports.clear();
        titles.clear();
        sounds.clear();
        broadcastMessages.clear();
        activeBarriers.clear();
        totalSpawnedBarriers.clear();
        playerGameModes.clear();
        currentTick = 0;
    }

    public void placeTeamBed(String worldKey, int x, int y, int z, String color) {
        // No-op for headless unit tests
    }

    public void applyStatusEffect(UUID playerId, String effectId, int durationTicks, int amplifier, boolean ambient, boolean showParticles) {
        // No-op for headless unit tests
    }

    public void clearStatusEffects(UUID playerId) {
        // No-op for headless unit tests
    }

    public void setPlayerAttribute(UUID playerId, String attributeId, double value) {
        // No-op for headless unit tests
    }

    public void addPlayerVelocity(UUID playerId, double vx, double vy, double vz) {
        // No-op for headless unit tests
    }

    public void spawnParticles(String particleId, String worldKey, double x, double y, double z, int count, double deltaX, double deltaY, double deltaZ, double speed) {
        // No-op for headless unit tests
    }
}
