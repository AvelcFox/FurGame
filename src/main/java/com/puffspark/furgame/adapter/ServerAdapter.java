package com.puffspark.furgame.adapter;

import java.util.UUID;

/**
 * Server abstraction interface decoupling all game logic from Minecraft runtime.
 * Allows pure Java unit testing and headless discrete-event simulations without Minecraft bootstrapping.
 */
public interface ServerAdapter {
    /**
     * Broadcasts a chat message to all connected players.
     */
    void broadcastMessage(String message);

    /**
     * Sends a private chat message to a specific player.
     */
    void sendPlayerMessage(UUID playerId, String message);

    /**
     * Broadcasts a title and subtitle to all connected players.
     */
    void broadcastTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut);

    /**
     * Sends an action bar message to a specific player.
     */
    void sendActionBar(UUID playerId, String message);

    /**
     * Broadcasts an action bar message to all connected players.
     */
    void broadcastActionBar(String message);

    /**
     * Plays a sound effect globally.
     */
    void playSound(String soundId, float volume, float pitch);

    /**
     * Plays a sound effect for a specific player.
     */
    void playPlayerSound(UUID playerId, String soundId, float volume, float pitch);

    /**
     * Teleports a player to the target dimension coordinates.
     */
    void teleportPlayer(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch);

    /**
     * Changes a player's game mode (e.g. SURVIVAL, SPECTATOR, ADVENTURE).
     */
    void setPlayerGameMode(UUID playerId, String gameMode);

    /**
     * Gets a player's current game mode name.
     */
    String getPlayerGameMode(UUID playerId);

    /**
     * Spawns a BlockDisplay barrier segment along a sector boundary ray.
     */
    void spawnBarrierSegment(double x, double y, double z, float yaw, float length, float height);

    /**
     * Removes all active barrier visual segments.
     */
    void removeAllBarriers();

    /**
     * Returns the number of currently active barrier visual segments.
     */
    int getActiveBarriersCount();

    /**
     * Gets the current server tick timestamp.
     */
    long getCurrentTick();

    /**
     * Checks if a player is currently connected.
     */
    boolean isPlayerOnline(UUID playerId);

    /**
     * Gets a player's username.
     */
    default String getPlayerName(UUID playerId) {
        return null;
    }

    /**
     * Clears lobby selection items from the player's inventory when match starts.
     */
    default void clearLobbyItems(UUID playerId) {}

    /**
     * Places a colored team bed at the specified coordinates in the given dimension.
     */
    void placeTeamBed(String worldKey, int x, int y, int z, String color);

    /**
     * Applies a potion/status effect to a player.
     */
    void applyStatusEffect(UUID playerId, String effectId, int durationTicks, int amplifier, boolean ambient, boolean showParticles);

    /**
     * Clears all active status effects for a player.
     */
    void clearStatusEffects(UUID playerId);

    /**
     * Sets a base entity attribute value for a player (e.g. max_health, movement_speed, scale).
     */
    void setPlayerAttribute(UUID playerId, String attributeId, double value);

    /**
     * Adds physical impulse velocity to a player.
     */
    void addPlayerVelocity(UUID playerId, double vx, double vy, double vz);

    /**
     * Spawns particle effects in the world.
     */
    void spawnParticles(String particleId, String worldKey, double x, double y, double z, int count, double deltaX, double deltaY, double deltaZ, double speed);
}
