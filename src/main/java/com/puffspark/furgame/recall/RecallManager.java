package com.puffspark.furgame.recall;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Dota 2 + LoL style Base Teleportation (Recall):
 * - 6-second (120 ticks) channeled cast.
 * - Canceled by ANY incoming damage or movement > 0.5 blocks.
 * - Rising audio and swirling portal particles at origin.
 * - Dota 2-style team-colored vertical beacon & swirling ring at the destination bed on the team's base.
 * - 90-second cooldown per player.
 */
public class RecallManager {
    public static final int CHANNEL_TICKS = 120; // 6 seconds (20 ticks/s)
    public static final long COOLDOWN_TICKS = 1800; // 90 seconds

    public static class RecallCast {
        public final UUID playerId;
        public final String worldKey;
        public double originX;
        public double originY;
        public double originZ;
        public final long startTick;
        public int ticksElapsed;

        public RecallCast(UUID playerId, String worldKey, double originX, double originY, double originZ, long startTick) {
            this.playerId = playerId;
            this.worldKey = worldKey;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.startTick = startTick;
            this.ticksElapsed = 0;
        }
    }

    private final ServerAdapter adapter;
    private final TeamManager teamManager;
    private final Map<UUID, RecallCast> activeCasts = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public RecallManager(ServerAdapter adapter, TeamManager teamManager) {
        this.adapter = adapter;
        this.teamManager = teamManager;
    }

    public boolean isChanneling(UUID playerId) {
        return activeCasts.containsKey(playerId);
    }

    public long getRemainingCooldownTicks(UUID playerId) {
        Long lastUsed = cooldowns.get(playerId);
        if (lastUsed == null) return 0;
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        long diff = currentTick - lastUsed;
        return Math.max(0, COOLDOWN_TICKS - diff);
    }

    public int getRemainingCooldownSeconds(UUID playerId) {
        return (int) ((getRemainingCooldownTicks(playerId) + 19) / 20);
    }

    /**
     * Starts a recall channel.
     */
    public boolean startRecall(ServerPlayerEntity player) {
        if (player == null) return false;
        UUID uuid = player.getUuid();

        if (isChanneling(uuid)) {
            player.sendMessage(net.minecraft.text.Text.literal("§e[Recall] Вы уже телепортируетесь на базу!"), true);
            return false;
        }

        long remTicks = getRemainingCooldownTicks(uuid);
        if (remTicks > 0) {
            int remSec = (int) ((remTicks + 19) / 20);
            player.sendMessage(net.minecraft.text.Text.literal("§c⏳ Телепорт на базу перезаряжается! Осталось: §e" + remSec + "с"), true);
            if (adapter != null) {
                adapter.playPlayerSound(uuid, "entity.villager.no", 0.8f, 1.2f);
            }
            return false;
        }

        TeamData team = teamManager != null ? teamManager.getPlayerTeam(uuid) : null;
        if (team == null) {
            player.sendMessage(net.minecraft.text.Text.literal("§cУ вас нет команды для телепортации на базу!"), true);
            return false;
        }

        String worldKey = player.getServerWorld().getRegistryKey().getValue().toString();
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        RecallCast cast = new RecallCast(uuid, worldKey, player.getX(), player.getY(), player.getZ(), currentTick);
        activeCasts.put(uuid, cast);

        player.sendMessage(net.minecraft.text.Text.literal("§b🌀 Телепортация на базу начата! Не двигайтесь и не получайте урон (6с)..."), false);
        if (adapter != null) {
            adapter.playPlayerSound(uuid, "block.portal.trigger", 0.6f, 1.2f);
        }
        return true;
    }

    /**
     * Interrupts an active recall (e.g. from damage or movement).
     */
    public boolean cancelRecall(UUID playerId, String reason) {
        RecallCast cast = activeCasts.remove(playerId);
        if (cast != null) {
            if (adapter != null) {
                adapter.sendPlayerMessage(playerId, "§c⚠ [Recall] Телепортация прервана: " + reason);
                adapter.sendActionBar(playerId, "§c✖ Телепортация прервана!");
                adapter.playPlayerSound(playerId, "block.anvil.hit", 0.8f, 1.6f);
            }
            return true;
        }
        return false;
    }

    /**
     * Ticks active recall channels. Called once per server tick (20 Hz).
     */
    public void tick(net.minecraft.server.MinecraftServer server) {
        if (activeCasts.isEmpty()) return;

        for (Map.Entry<UUID, RecallCast> entry : activeCasts.entrySet()) {
            UUID playerId = entry.getKey();
            RecallCast cast = entry.getValue();

            ServerPlayerEntity player = server != null && server.getPlayerManager() != null 
                    ? server.getPlayerManager().getPlayer(playerId) : null;

            if (player == null || !player.isAlive()) {
                activeCasts.remove(playerId);
                continue;
            }

            // 1. Movement check: cancelled if player moved > 0.5 blocks
            // Grace period: allow 6 ticks (0.3s) for client screen-close micro-movements to settle origin
            if (cast.ticksElapsed < 6) {
                cast.originX = player.getX();
                cast.originY = player.getY();
                cast.originZ = player.getZ();
            } else {
                double dx = player.getX() - cast.originX;
                double dy = player.getY() - cast.originY;
                double dz = player.getZ() - cast.originZ;
                if (Math.hypot(dx, dz) > 0.5 || Math.abs(dy) > 0.5) {
                    cancelRecall(playerId, "Вы сдвинулись с места!");
                    continue;
                }
            }

            cast.ticksElapsed++;
            double progress = (double) cast.ticksElapsed / CHANNEL_TICKS;
            double remainingSeconds = (CHANNEL_TICKS - cast.ticksElapsed) / 20.0;

            // 2. Action bar progress bar
            int totalBars = 10;
            int filled = Math.min(totalBars, (int) (progress * totalBars));
            String bar = "█".repeat(filled) + "░".repeat(totalBars - filled);
            String actionBarText = String.format("§b🌀 Возвращение... [%s] §e%.1fс", bar, Math.max(0.0, remainingSeconds));
            if (adapter != null) {
                adapter.sendActionBar(playerId, actionBarText);
            }

            // 3. Audio pitch ascending as channel nears completion
            if (cast.ticksElapsed % 20 == 0) {
                float pitch = 0.8f + (float) progress * 0.8f;
                if (adapter != null) {
                    adapter.playPlayerSound(playerId, "block.beacon.ambient", 0.8f, pitch);
                }
            }

            // 4. Origin visual: swirling portal ring around caster
            ServerWorld casterWorld = player.getServerWorld();
            spawnOriginParticles(casterWorld, player.getX(), player.getY(), player.getZ(), cast.ticksElapsed);

            // 5. Destination visual: Dota 2-style team-colored beacon & swirling ring over team bed!
            TeamData team = teamManager != null ? teamManager.getPlayerTeam(playerId) : null;
            if (team != null) {
                double bedX = team.getBedPosition().x() + 0.5;
                double bedY = team.getBedY();
                double bedZ = team.getBedPosition().z() + 0.5;
                Vector3f teamColor = getTeamColorRgb(team.getIndex());

                spawnDestinationDotaPillar(casterWorld, bedX, bedY, bedZ, teamColor, cast.ticksElapsed);
            }

            // 6. Completion: teleport player home!
            if (cast.ticksElapsed >= CHANNEL_TICKS) {
                activeCasts.remove(playerId);
                long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
                cooldowns.put(playerId, currentTick);

                if (team != null) {
                    double destX = team.getBasePosition().x();
                    double destY = team.getSpawnY();
                    double destZ = team.getBasePosition().z();
                    float destYaw = team.getSpawnYaw();
                    float destPitch = team.getSpawnPitch();

                    player.fallDistance = 0f;
                    player.setVelocity(0, 0, 0);
                    player.teleport(casterWorld, destX, destY, destZ, destYaw, destPitch);

                    // Arrival effects
                    casterWorld.spawnParticles(ParticleTypes.FLASH, destX, destY + 1.0, destZ, 1, 0, 0, 0, 0);
                    casterWorld.spawnParticles(ParticleTypes.PORTAL, destX, destY + 1.0, destZ, 40, 0.5, 1.0, 0.5, 0.2);
                    if (adapter != null) {
                        adapter.playSound("entity.enderman.teleport", 1.2f, 1.0f);
                        adapter.sendPlayerMessage(playerId, "§a✔ Вы успешно вернулись на базу команды!");
                        adapter.sendActionBar(playerId, "§a✔ Возвращение завершено!");
                    }
                }
            }
        }
    }

    private void spawnOriginParticles(ServerWorld world, double x, double y, double z, int ticks) {
        double radius = 1.0;
        int points = 8;
        double angleOffset = (ticks * 0.15) % (2 * Math.PI);
        for (int i = 0; i < points; i++) {
            double angle = angleOffset + (i * 2 * Math.PI / points);
            double px = x + radius * Math.cos(angle);
            double pz = z + radius * Math.sin(angle);
            world.spawnParticles(ParticleTypes.PORTAL, px, y + 0.1, pz, 1, 0, 0.05, 0, 0.02);
            world.spawnParticles(ParticleTypes.ENCHANT, px, y + 0.3, pz, 1, 0, 0.1, 0, 0.05);
        }
    }

    private void spawnDestinationDotaPillar(ServerWorld world, double x, double y, double z, Vector3f rgb, int ticks) {
        // 1. Swirling ring on the ground at destination
        double ringRadius = 1.4;
        int points = 10;
        double angleOffset = -(ticks * 0.2) % (2 * Math.PI);
        DustParticleEffect dust = new DustParticleEffect(rgb, 1.3f);

        for (int i = 0; i < points; i++) {
            double angle = angleOffset + (i * 2 * Math.PI / points);
            double rx = x + ringRadius * Math.cos(angle);
            double rz = z + ringRadius * Math.sin(angle);
            world.spawnParticles(dust, rx, y + 0.15, rz, 1, 0, 0, 0, 0);
        }

        // 2. Rising vertical beacon pillar of particles
        for (double dy = 0.5; dy <= 5.0; dy += 0.75) {
            world.spawnParticles(ParticleTypes.END_ROD, x, y + dy, z, 1, 0.1, 0.1, 0.1, 0.01);
            world.spawnParticles(dust, x, y + dy, z, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    private Vector3f getTeamColorRgb(int teamIndex) {
        return switch (teamIndex % 8) {
            case 0 -> new Vector3f(0.85f, 0.15f, 0.15f); // Red
            case 1 -> new Vector3f(0.15f, 0.35f, 0.95f); // Blue
            case 2 -> new Vector3f(0.15f, 0.85f, 0.25f); // Green
            case 3 -> new Vector3f(0.95f, 0.85f, 0.15f); // Yellow
            case 4 -> new Vector3f(0.15f, 0.85f, 0.85f); // Aqua
            case 5 -> new Vector3f(0.85f, 0.15f, 0.85f); // Magenta
            case 6 -> new Vector3f(0.95f, 0.55f, 0.15f); // Orange
            default -> new Vector3f(0.95f, 0.95f, 0.95f); // White
        };
    }

    public void clear() {
        activeCasts.clear();
        cooldowns.clear();
    }
}
