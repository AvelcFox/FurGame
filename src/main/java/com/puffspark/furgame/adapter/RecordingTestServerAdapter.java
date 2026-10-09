package com.puffspark.furgame.adapter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory headless test implementation of ServerAdapter.
 * Captures all actions and state changes for assertions in unit and E2E simulation tests.
 */
public class RecordingTestServerAdapter implements ServerAdapter {
    public record TeleportRecord(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch) {}
    public record TitleRecord(String title, String subtitle, int fadeIn, int stay, int fadeOut) {}
    public record BarrierRecord(double x, double y, double z, float yaw, float length, float height) {}
    public record SoundRecord(UUID playerId, String soundId, float volume, float pitch) {}

    private final List<String> broadcastMessages = new ArrayList<>();
    private final Map<UUID, List<String>> playerMessages = new HashMap<>();
    private final List<TitleRecord> titleRecords = new ArrayList<>();
    private final List<String> actionBars = new ArrayList<>();
    private final List<TeleportRecord> teleportRecords = new ArrayList<>();
    private final List<SoundRecord> soundRecords = new ArrayList<>();
    private final Map<UUID, String> playerGameModes = new HashMap<>();
    private final Set<UUID> onlinePlayers = new HashSet<>();
    private final List<BarrierRecord> activeBarriers = new ArrayList<>();

    private int totalSpawnedBarriers = 0;
    private long currentTick = 0;

    @Override
    public void broadcastMessage(String message) {
        broadcastMessages.add(message);
    }

    @Override
    public void sendPlayerMessage(UUID playerId, String message) {
        playerMessages.computeIfAbsent(playerId, k -> new ArrayList<>()).add(message);
    }

    @Override
    public void broadcastTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        titleRecords.add(new TitleRecord(title, subtitle, fadeIn, stay, fadeOut));
    }

    @Override
    public void sendActionBar(UUID playerId, String message) {
        actionBars.add(message);
    }

    @Override
    public void broadcastActionBar(String message) {
        actionBars.add(message);
    }

    @Override
    public void playSound(String soundId, float volume, float pitch) {
        soundRecords.add(new SoundRecord(null, soundId, volume, pitch));
    }

    @Override
    public void playPlayerSound(UUID playerId, String soundId, float volume, float pitch) {
        soundRecords.add(new SoundRecord(playerId, soundId, volume, pitch));
    }

    @Override
    public void teleportPlayer(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch) {
        teleportRecords.add(new TeleportRecord(playerId, worldKey, x, y, z, yaw, pitch));
    }

    @Override
    public void setPlayerGameMode(UUID playerId, String gameMode) {
        playerGameModes.put(playerId, gameMode);
    }

    @Override
    public String getPlayerGameMode(UUID playerId) {
        return playerGameModes.getOrDefault(playerId, "SURVIVAL");
    }

    @Override
    public void spawnBarrierSegment(double x, double y, double z, float yaw, float length, float height) {
        activeBarriers.add(new BarrierRecord(x, y, z, yaw, length, height));
        totalSpawnedBarriers++;
    }

    @Override
    public void removeAllBarriers() {
        activeBarriers.clear();
    }

    @Override
    public int getActiveBarriersCount() {
        return activeBarriers.size();
    }

    public int getSpawnedBarriersCount() {
        return totalSpawnedBarriers;
    }

    @Override
    public long getCurrentTick() {
        return currentTick;
    }

    public void setCurrentTick(long tick) {
        this.currentTick = tick;
    }

    public void advanceTicks(long ticks) {
        this.currentTick += ticks;
    }

    @Override
    public boolean isPlayerOnline(UUID playerId) {
        return onlinePlayers.contains(playerId);
    }

    private final Map<UUID, String> playerNames = new ConcurrentHashMap<>();

    public void setPlayerName(UUID playerId, String name) {
        playerNames.put(playerId, name);
    }

    @Override
    public String getPlayerName(UUID playerId) {
        return playerNames.getOrDefault(playerId, "Player_" + playerId.toString().substring(0, 6));
    }

    public void setPlayerOnline(UUID playerId, boolean online) {
        if (online) {
            onlinePlayers.add(playerId);
        } else {
            onlinePlayers.remove(playerId);
        }
    }

    public List<String> getBroadcastMessages() {
        return Collections.unmodifiableList(broadcastMessages);
    }

    public List<TeleportRecord> getTeleportEvents() {
        return Collections.unmodifiableList(teleportRecords);
    }

    public List<TitleRecord> getTitleRecords() {
        return Collections.unmodifiableList(titleRecords);
    }

    public List<BarrierRecord> getActiveBarriers() {
        return Collections.unmodifiableList(activeBarriers);
    }

    public void clearHistory() {
        broadcastMessages.clear();
        playerMessages.clear();
        titleRecords.clear();
        actionBars.clear();
        teleportRecords.clear();
        soundRecords.clear();
    }

    public record EffectRecord(UUID playerId, String effectId, int durationTicks, int amplifier) {}
    private final List<EffectRecord> appliedEffects = new ArrayList<>();

    @Override
    public void placeTeamBed(String worldKey, int x, int y, int z, String color) {
        // No-op for headless unit tests
    }

    @Override
    public void applyStatusEffect(UUID playerId, String effectId, int durationTicks, int amplifier, boolean ambient, boolean showParticles) {
        appliedEffects.add(new EffectRecord(playerId, effectId, durationTicks, amplifier));
    }

    @Override
    public void clearStatusEffects(UUID playerId) {
        appliedEffects.removeIf(e -> e.playerId().equals(playerId));
    }

    public List<EffectRecord> getAppliedEffects() {
        return Collections.unmodifiableList(appliedEffects);
    }

    public void clearAppliedEffects() {
        appliedEffects.clear();
    }



    public record AttributeRecord(UUID playerId, String attributeId, double value) {}
    public record VelocityRecord(UUID playerId, double vx, double vy, double vz) {}
    public record ParticleRecord(String particleId, String worldKey, double x, double y, double z) {}

    private final List<AttributeRecord> appliedAttributes = new ArrayList<>();
    private final List<VelocityRecord> appliedVelocities = new ArrayList<>();
    private final List<ParticleRecord> spawnedParticles = new ArrayList<>();

    @Override
    public void setPlayerAttribute(UUID playerId, String attributeId, double value) {
        appliedAttributes.add(new AttributeRecord(playerId, attributeId, value));
    }

    @Override
    public void addPlayerVelocity(UUID playerId, double vx, double vy, double vz) {
        appliedVelocities.add(new VelocityRecord(playerId, vx, vy, vz));
    }

    @Override
    public void spawnParticles(String particleId, String worldKey, double x, double y, double z, int count, double deltaX, double deltaY, double deltaZ, double speed) {
        spawnedParticles.add(new ParticleRecord(particleId, worldKey, x, y, z));
    }

    public List<AttributeRecord> getAppliedAttributes() {
        return Collections.unmodifiableList(appliedAttributes);
    }

    public List<VelocityRecord> getAppliedVelocities() {
        return Collections.unmodifiableList(appliedVelocities);
    }

    public List<ParticleRecord> getSpawnedParticles() {
        return Collections.unmodifiableList(spawnedParticles);
    }
}
