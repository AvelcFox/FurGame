package com.puffspark.furgame.lobby;

import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/**
 * Lobby dimension registry and utilities.
 * Utilizes the custom dimension 'furgame:lobby' defined via data pack with 'minecraft:overworld' dimension type
 * to guarantee 100% vanilla Minecraft 1.21.1 client compatibility without client-side mods.
 */
public final class LobbyDimension {
    public static final RegistryKey<World> WORLD_KEY = RegistryKey.of(
        RegistryKeys.WORLD,
        Identifier.of("furgame", "lobby")
    );

    private LobbyDimension() {}

    /**
     * Retrieves the ServerWorld for the lobby dimension.
     *
     * @param server active MinecraftServer instance
     * @return ServerWorld instance for furgame:lobby
     * @throws IllegalStateException if lobby dimension is not loaded
     */
    public static ServerWorld getLobbyWorld(MinecraftServer server) {
        if (server == null) {
            throw new IllegalArgumentException("MinecraftServer cannot be null");
        }
        ServerWorld world = server.getWorld(WORLD_KEY);
        if (world == null) {
            throw new IllegalStateException("Lobby world 'furgame:lobby' failed to load! Check data pack dimension JSON.");
        }
        return world;
    }

    /**
     * Checks if the given world is the lobby dimension.
     */
    public static boolean isLobbyWorld(ServerWorld world) {
        return world != null && WORLD_KEY.equals(world.getRegistryKey());
    }

    /**
     * Teleports a player to the lobby dimension default spawn point (0.5, 65.0, 0.5).
     */
    public static void teleportToLobby(ServerPlayerEntity player, MinecraftServer server) {
        teleportToLobby(player, server, 0.5, 65.0, 0.5, 0.0f, 0.0f);
    }

    /**
     * Teleports a player to the specified coordinates within the lobby dimension.
     */
    public static void teleportToLobby(ServerPlayerEntity player, MinecraftServer server,
                                       double x, double y, double z, float yaw, float pitch) {
        ServerWorld lobby = getLobbyWorld(server);
        player.teleport(lobby, x, y, z, yaw, pitch);
    }
}
