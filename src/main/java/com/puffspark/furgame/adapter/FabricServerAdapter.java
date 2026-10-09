package com.puffspark.furgame.adapter;

import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.AffineTransformation;
import net.minecraft.util.math.Vec3d;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Production implementation of ServerAdapter binding game logic to Minecraft 1.21.1 Fabric runtime.
 */
public class FabricServerAdapter implements ServerAdapter {
    private final MinecraftServer server;
    private final List<UUID> barrierEntityUuids = Collections.synchronizedList(new ArrayList<>());

    public FabricServerAdapter(MinecraftServer server) {
        this.server = server;
    }

    public MinecraftServer getServer() {
        return server;
    }

    @Override
    public void broadcastMessage(String message) {
        if (server == null || server.getPlayerManager() == null) return;
        server.getPlayerManager().broadcast(Text.literal(message), false);
    }

    @Override
    public void sendPlayerMessage(UUID playerId, String message) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        }
    }

    @Override
    public void broadcastTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        if (server == null || server.getPlayerManager() == null) return;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            player.networkHandler.sendPacket(new TitleFadeS2CPacket(fadeIn, stay, fadeOut));
            if (title != null) {
                player.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(title)));
            }
            if (subtitle != null) {
                player.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(subtitle)));
            }
        }
    }

    @Override
    public void sendActionBar(UUID playerId, String message) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player != null) {
            player.sendMessage(Text.literal(message), true);
        }
    }

    @Override
    public void broadcastActionBar(String message) {
        if (server == null || server.getPlayerManager() == null) return;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            player.sendMessage(Text.literal(message), true);
        }
    }

    @Override
    public void playSound(String soundId, float volume, float pitch) {
        if (server == null || server.getPlayerManager() == null) return;
        Identifier id = Identifier.tryParse(soundId);
        if (id == null) return;
        SoundEvent soundEvent = Registries.SOUND_EVENT.get(id);
        if (soundEvent == null) return;

        for (ServerWorld world : server.getWorlds()) {
            for (ServerPlayerEntity player : world.getPlayers()) {
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    soundEvent, SoundCategory.MASTER, volume, pitch);
            }
        }
    }

    @Override
    public void playPlayerSound(UUID playerId, String soundId, float volume, float pitch) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;
        Identifier id = Identifier.tryParse(soundId);
        if (id == null) return;
        SoundEvent soundEvent = Registries.SOUND_EVENT.get(id);
        if (soundEvent == null) return;

        player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
            soundEvent, SoundCategory.MASTER, volume, pitch);
    }

    @Override
    public void teleportPlayer(UUID playerId, String worldKey, double x, double y, double z, float yaw, float pitch) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;

        Identifier dimId = Identifier.tryParse(worldKey);
        if (dimId == null) return;
        RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD, dimId);
        ServerWorld targetWorld = server.getWorld(key);
        if (targetWorld != null) {
            double finalY = y;
            boolean isLobby = targetWorld.getRegistryKey().getValue().getPath().equals("lobby");
            int bx = (int) Math.floor(x);
            int by = (int) Math.floor(y);
            int bz = (int) Math.floor(z);

            net.minecraft.util.math.BlockPos feetPos = new net.minecraft.util.math.BlockPos(bx, by, bz);
            net.minecraft.util.math.BlockPos headPos = feetPos.up();
            net.minecraft.util.math.BlockPos groundPos = feetPos.down();

            boolean feetPassable = targetWorld.getBlockState(feetPos).getCollisionShape(targetWorld, feetPos).isEmpty();
            boolean headPassable = targetWorld.getBlockState(headPos).getCollisionShape(targetWorld, headPos).isEmpty();
            boolean hasGround = !targetWorld.getBlockState(groundPos).getCollisionShape(targetWorld, groundPos).isEmpty();

            if (feetPassable && headPassable && hasGround) {
                // Exact configured coordinate is a safe standing spot (e.g. inside a building with a roof)
                finalY = y;
            } else {
                // Search for an indoor floor directly below (e.g. spawn point floating inside a room)
                net.minecraft.util.math.BlockPos scan = feetPos;
                boolean foundFloor = false;
                for (int i = 0; i < 6; i++) {
                    net.minecraft.util.math.BlockPos below = scan.down();
                    if (!targetWorld.getBlockState(below).getCollisionShape(targetWorld, below).isEmpty()) {
                        if (targetWorld.getBlockState(scan).getCollisionShape(targetWorld, scan).isEmpty()
                                && targetWorld.getBlockState(scan.up()).getCollisionShape(targetWorld, scan.up()).isEmpty()) {
                            finalY = scan.getY();
                            foundFloor = true;
                            break;
                        }
                    }
                    scan = scan.down();
                }

                if (!foundFloor) {
                    int topY = targetWorld.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, bx, bz);
                    if (topY > targetWorld.getBottomY()) {
                        finalY = topY;
                    } else if (isLobby) {
                        // If empty void in lobby, generate 9x9 starter platform of smooth quartz at Y=64
                        for (int px = -4; px <= 4; px++) {
                            for (int pz = -4; pz <= 4; pz++) {
                                targetWorld.setBlockState(new net.minecraft.util.math.BlockPos(px, 64, pz), Blocks.SMOOTH_QUARTZ.getDefaultState());
                            }
                        }
                        finalY = 65.0;
                    }
                }
            }
            player.teleport(targetWorld, x, finalY, z, yaw, pitch);
        }
    }

    @Override
    public void setPlayerGameMode(UUID playerId, String gameMode) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;

        GameMode mode = switch (gameMode.toUpperCase()) {
            case "CREATIVE" -> GameMode.CREATIVE;
            case "SPECTATOR" -> GameMode.SPECTATOR;
            case "ADVENTURE" -> GameMode.ADVENTURE;
            default -> GameMode.SURVIVAL;
        };
        player.changeGameMode(mode);
    }

    @Override
    public String getPlayerGameMode(UUID playerId) {
        if (server == null || server.getPlayerManager() == null) return "SURVIVAL";
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return "SURVIVAL";
        return player.interactionManager.getGameMode().getName().toUpperCase();
    }

    @Override
    public void spawnBarrierSegment(double x, double y, double z, float yaw, float length, float height) {
        if (server == null) return;
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) return;

        DisplayEntity.BlockDisplayEntity display = new DisplayEntity.BlockDisplayEntity(EntityType.BLOCK_DISPLAY, overworld);
        display.setBlockState(Blocks.TINTED_GLASS.getDefaultState());
        display.setPosition(x, y, z);
        display.setYaw(yaw);
        display.addCommandTag("furgame_barrier");

        // Scale along depth/length, height, and thin width
        Quaternionf rotation = new Quaternionf().rotateY((float) Math.toRadians(-yaw));
        AffineTransformation transformation = new AffineTransformation(
            new Vector3f(0f, 0f, 0f),
            rotation,
            new Vector3f(0.05f, (float) height, (float) length),
            null
        );
        display.setTransformation(transformation);

        if (overworld.spawnEntity(display)) {
            barrierEntityUuids.add(display.getUuid());
        }
    }

    @Override
    public void removeAllBarriers() {
        if (server == null) return;
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) return;

        synchronized (barrierEntityUuids) {
            for (UUID uuid : barrierEntityUuids) {
                var entity = overworld.getEntity(uuid);
                if (entity != null) {
                    entity.discard();
                }
            }
            barrierEntityUuids.clear();
        }

        // Also sweep any tagged barrier entities in overworld to guarantee zero orphaned entities
        for (var entity : overworld.iterateEntities()) {
            if (entity instanceof DisplayEntity.BlockDisplayEntity && entity.getCommandTags().contains("furgame_barrier")) {
                entity.discard();
            }
        }
    }

    @Override
    public int getActiveBarriersCount() {
        return barrierEntityUuids.size();
    }

    @Override
    public long getCurrentTick() {
        return server != null ? server.getTicks() : 0;
    }

    @Override
    public boolean isPlayerOnline(UUID playerId) {
        if (server == null || server.getPlayerManager() == null) return false;
        return server.getPlayerManager().getPlayer(playerId) != null;
    }

    @Override
    public String getPlayerName(UUID playerId) {
        if (server == null || server.getPlayerManager() == null) return null;
        var player = server.getPlayerManager().getPlayer(playerId);
        return player != null ? player.getName().getString() : null;
    }

    @Override
    public void placeTeamBed(String worldKey, int x, int y, int z, String color) {
        if (server == null) return;
        Identifier dimId = Identifier.tryParse(worldKey);
        if (dimId == null) return;
        RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD, dimId);
        ServerWorld world = server.getWorld(key);
        if (world == null) return;

        int topY = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, x, z);
        int finalY = topY > world.getBottomY() ? topY : y;

        net.minecraft.block.Block bedBlock = switch (color != null ? color.toLowerCase() : "red") {
            case "red" -> Blocks.RED_BED;
            case "blue" -> Blocks.BLUE_BED;
            case "green" -> Blocks.LIME_BED;
            case "yellow" -> Blocks.YELLOW_BED;
            case "orange", "gold" -> Blocks.ORANGE_BED;
            case "purple", "dark_purple" -> Blocks.PURPLE_BED;
            case "aqua", "light_blue" -> Blocks.LIGHT_BLUE_BED;
            case "pink", "light_purple" -> Blocks.PINK_BED;
            default -> Blocks.RED_BED;
        };

        net.minecraft.util.math.BlockPos footPos = new net.minecraft.util.math.BlockPos(x, finalY, z);
        net.minecraft.util.math.Direction facing = net.minecraft.util.math.Direction.NORTH;
        net.minecraft.util.math.BlockPos headPos = footPos.offset(facing);

        // Solid foundation underneath
        world.setBlockState(footPos.down(), Blocks.SMOOTH_STONE.getDefaultState());
        world.setBlockState(headPos.down(), Blocks.SMOOTH_STONE.getDefaultState());

        // Clear air space above bed
        world.setBlockState(footPos, Blocks.AIR.getDefaultState());
        world.setBlockState(headPos, Blocks.AIR.getDefaultState());
        world.setBlockState(footPos.up(), Blocks.AIR.getDefaultState());
        world.setBlockState(headPos.up(), Blocks.AIR.getDefaultState());

        // Place bed parts
        world.setBlockState(footPos, bedBlock.getDefaultState()
                .with(net.minecraft.block.BedBlock.PART, net.minecraft.block.enums.BedPart.FOOT)
                .with(net.minecraft.block.BedBlock.FACING, facing), net.minecraft.block.Block.NOTIFY_ALL);
        world.setBlockState(headPos, bedBlock.getDefaultState()
                .with(net.minecraft.block.BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD)
                .with(net.minecraft.block.BedBlock.FACING, facing), net.minecraft.block.Block.NOTIFY_ALL);
    }

    @Override
    public void applyStatusEffect(UUID playerId, String effectId, int durationTicks, int amplifier, boolean ambient, boolean showParticles) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;

        Identifier id = Identifier.tryParse(effectId.contains(":") ? effectId : "minecraft:" + effectId);
        if (id == null) return;

        // Prevent client-side screen flickering for Night Vision (flashes when <= 200 ticks / 10s)
        final int finalDuration = (effectId.endsWith("night_vision") && durationTicks <= 200) ? 320 : durationTicks;

        Registries.STATUS_EFFECT.getEntry(id).ifPresent(entry -> {
            player.addStatusEffect(new StatusEffectInstance(entry, finalDuration, amplifier, ambient, showParticles, true));
        });
    }

    @Override
    public void clearStatusEffects(UUID playerId) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;
        player.clearStatusEffects();
    }

    @Override
    public void setPlayerAttribute(UUID playerId, String attributeId, double value) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;

        var attrEntry = switch (attributeId.toLowerCase()) {
            case "max_health" -> net.minecraft.entity.attribute.EntityAttributes.GENERIC_MAX_HEALTH;
            case "movement_speed" -> net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED;
            case "scale" -> net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE;
            default -> null;
        };

        if (attrEntry != null) {
            var inst = player.getAttributeInstance(attrEntry);
            if (inst != null) {
                inst.setBaseValue(value);
                if (attributeId.equalsIgnoreCase("max_health") && player.getHealth() > value) {
                    player.setHealth((float) value);
                }
            }
        }
    }

    @Override
    public void addPlayerVelocity(UUID playerId, double vx, double vy, double vz) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return;
        player.addVelocity(vx, vy, vz);
        player.velocityModified = true;
    }

    @Override
    public void spawnParticles(String particleId, String worldKey, double x, double y, double z, int count, double deltaX, double deltaY, double deltaZ, double speed) {
        if (server == null) return;
        Identifier dimId = Identifier.tryParse(worldKey);
        if (dimId == null) return;
        RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD, dimId);
        ServerWorld world = server.getWorld(key);
        if (world == null) return;

        net.minecraft.particle.ParticleEffect particle = switch (particleId.toLowerCase()) {
            case "poof", "smoke" -> net.minecraft.particle.ParticleTypes.POOF;
            case "explosion" -> net.minecraft.particle.ParticleTypes.EXPLOSION;
            case "dragon_breath" -> net.minecraft.particle.ParticleTypes.DRAGON_BREATH;
            case "flame" -> net.minecraft.particle.ParticleTypes.FLAME;
            case "campfire_smoke" -> net.minecraft.particle.ParticleTypes.CAMPFIRE_COSY_SMOKE;
            case "heart" -> net.minecraft.particle.ParticleTypes.HEART;
            default -> net.minecraft.particle.ParticleTypes.CLOUD;
        };

        world.spawnParticles(particle, x, y, z, count, deltaX, deltaY, deltaZ, speed);
    }

    @Override
    public void clearLobbyItems(UUID playerId) {
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player != null) {
            com.puffspark.furgame.lobby.LobbyGuiManager.clearLobbyItems(player);
        }
    }
}
