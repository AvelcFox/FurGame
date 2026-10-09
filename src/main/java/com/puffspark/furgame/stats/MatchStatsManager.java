package com.puffspark.furgame.stats;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.team.TeamData;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.DyeColor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks match performance metrics, MVP ratings, and post-game ceremonies:
 * - Kills, final kills, bed destructions, and total damage.
 * - Score formula: (finalKills * 35) + (kills * 15) + (bedsBroken * 50) + (damageDealt / 20).
 * - Automatic MVP selection for the winning team and the entire match.
 * - Victory celebration fireworks above the champion's base.
 * - Clean end-game chat scoreboard.
 */
public class MatchStatsManager {

    public static class PlayerStats {
        public final UUID uuid;
        public String name;
        public String teamId;
        public int kills = 0;
        public int finalKills = 0;
        public int bedsBroken = 0;
        public float damageDealt = 0.0f;

        public PlayerStats(UUID uuid, String name, String teamId) {
            this.uuid = uuid;
            this.name = name;
            this.teamId = teamId;
        }

        public UUID getPlayerId() { return uuid; }
        public String getName() { return name; }
        public String getTeamId() { return teamId; }
        public int getKills() { return kills; }
        public int getFinalKills() { return finalKills; }
        public int getTotalKills() { return kills + finalKills; }
        public int getBedsBroken() { return bedsBroken; }
        public float getDamageDealt() { return damageDealt; }
        public int getMvpScore() { return calculateScore(); }

        public int calculateScore() {
            return (finalKills * 35) + (kills * 15) + (bedsBroken * 50) + (int) (damageDealt / 20.0f);
        }
    }

    private final Map<UUID, PlayerStats> playerStats = new ConcurrentHashMap<>();
    private long startTick = 0;
    private long endTick = 0;

    public PlayerStats getPlayerStats(UUID playerId) {
        return playerStats.get(playerId);
    }

    public void startMatch(long currentTick) {
        this.startTick = currentTick;
        this.endTick = 0;
        playerStats.clear();
    }

    public void finishMatch(long currentTick) {
        this.endTick = currentTick;
    }

    public PlayerStats getOrCreateStats(UUID playerId, String name, String teamId) {
        PlayerStats stats = playerStats.computeIfAbsent(playerId, id -> new PlayerStats(id, name != null ? name : "Player", teamId));
        if (teamId != null && (stats.teamId == null || stats.teamId.isBlank())) {
            stats.teamId = teamId;
        }
        if (name != null && !name.isBlank() && !"Player".equals(name)) {
            stats.name = name;
        }
        return stats;
    }

    public void recordKill(UUID killerId, String killerName, String killerTeamId, boolean isFinal) {
        if (killerId == null) return;
        PlayerStats stats = getOrCreateStats(killerId, killerName, killerTeamId);
        if (isFinal) {
            stats.finalKills++;
        } else {
            stats.kills++;
        }
    }

    public void recordBedBreak(UUID breakerId, String breakerName, String brokenTeamId) {
        if (breakerId == null) return;
        PlayerStats stats = getOrCreateStats(breakerId, breakerName, null);
        stats.bedsBroken++;
    }

    public void recordDamage(UUID attackerId, float damage) {
        recordDamage(attackerId, null, damage);
    }

    public void recordDamage(UUID attackerId, String attackerName, float damage) {
        if (attackerId == null || damage <= 0) return;
        PlayerStats stats = getOrCreateStats(attackerId, attackerName, null);
        stats.damageDealt += damage;
    }

    public PlayerStats getMatchMvp() {
        return playerStats.values().stream()
                .max(Comparator.comparingInt(PlayerStats::calculateScore))
                .orElse(null);
    }

    public PlayerStats getTeamMvp(String teamId) {
        if (teamId == null) return null;
        return playerStats.values().stream()
                .filter(ps -> teamId.equals(ps.teamId))
                .max(Comparator.comparingInt(PlayerStats::calculateScore))
                .orElse(null);
    }

    public List<PlayerStats> getTopKillers(int limit) {
        return playerStats.values().stream()
                .sorted((a, b) -> Integer.compare(b.getTotalKills(), a.getTotalKills()))
                .limit(limit)
                .toList();
    }

    public List<PlayerStats> getTopBedBreakers(int limit) {
        return playerStats.values().stream()
                .filter(ps -> ps.bedsBroken > 0)
                .sorted((a, b) -> Integer.compare(b.bedsBroken, a.bedsBroken))
                .limit(limit)
                .toList();
    }

    public void broadcastMatchSummary(ServerAdapter adapter, TeamData winningTeam) {
        if (adapter == null) return;

        long durationTicks = Math.max(0, endTick - startTick);
        long totalSeconds = durationTicks / 20;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        String durationStr = String.format("%02d:%02d", minutes, seconds);

        String winnerTitle = winningTeam != null ? winningTeam.getDisplayName().toUpperCase() : "НИЧЬЯ";
        PlayerStats matchMvp = getMatchMvp();

        adapter.broadcastMessage("§8---------------------------------------------");
        adapter.broadcastMessage("§6★ §lИТОГИ МАТЧА FURGAME §6★");
        adapter.broadcastMessage("§fПобедители: §e§l" + winnerTitle + " §8· §7Длительность: §f" + durationStr);

        if (matchMvp != null && matchMvp.calculateScore() > 0) {
            String teamLabel = matchMvp.teamId != null ? " (" + matchMvp.teamId + ")" : "";
            adapter.broadcastMessage(String.format("§6👑 MVP МАТЧА: §e%s%s §8— §f%d очков",
                    matchMvp.name, teamLabel, matchMvp.calculateScore()));
            adapter.broadcastMessage(String.format("   §7Убийств: §f%d §7(Финальных: §c%d§7) §8· §7Кроватей: §e%d §8· §7Урона: §b%.0f",
                    matchMvp.getTotalKills(), matchMvp.finalKills, matchMvp.bedsBroken, matchMvp.damageDealt));
        }

        if (winningTeam != null) {
            PlayerStats teamMvp = getTeamMvp(winningTeam.getId());
            if (teamMvp != null && teamMvp != matchMvp && teamMvp.calculateScore() > 0) {
                adapter.broadcastMessage(String.format("§a⭐ MVP Победителей: §f%s §8— §e%d очков",
                        teamMvp.name, teamMvp.calculateScore()));
            }
        }

        List<PlayerStats> topKillers = getTopKillers(3);
        if (!topKillers.isEmpty() && topKillers.getFirst().getTotalKills() > 0) {
            StringBuilder sb = new StringBuilder("§c⚔ Топ по убийствам: §f");
            for (int i = 0; i < topKillers.size(); i++) {
                PlayerStats ps = topKillers.get(i);
                if (ps.getTotalKills() == 0) break;
                if (i > 0) sb.append("§7, §f");
                sb.append(ps.name).append(" (").append(ps.getTotalKills()).append(")");
            }
            adapter.broadcastMessage(sb.toString());
        }

        List<PlayerStats> topBreakers = getTopBedBreakers(3);
        if (!topBreakers.isEmpty()) {
            StringBuilder sb = new StringBuilder("§e🛏 Топ по кроватям: §f");
            for (int i = 0; i < topBreakers.size(); i++) {
                PlayerStats ps = topBreakers.get(i);
                if (i > 0) sb.append("§7, §f");
                sb.append(ps.name).append(" (").append(ps.bedsBroken).append(")");
            }
            adapter.broadcastMessage(sb.toString());
        }

        adapter.broadcastMessage("§8---------------------------------------------");
    }

    public void spawnVictoryFireworks(MinecraftServer server, TeamData winningTeam) {
        if (server == null || winningTeam == null) return;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        double x = winningTeam.getBasePosition().x();
        double z = winningTeam.getBasePosition().z();
        double y = winningTeam.getBedY() + 1.0;

        DyeColor primaryColor = getDyeColor(winningTeam.getColor());

        for (int i = 0; i < 5; i++) {
            double ox = x + (Math.random() - 0.5) * 8.0;
            double oz = z + (Math.random() - 0.5) * 8.0;

            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            FireworkExplosionComponent explosion = new FireworkExplosionComponent(
                    FireworkExplosionComponent.Type.LARGE_BALL,
                    IntList.of(primaryColor.getFireworkColor(), DyeColor.YELLOW.getFireworkColor()),
                    IntList.of(DyeColor.WHITE.getFireworkColor()),
                    true,
                    true
            );
            rocket.set(DataComponentTypes.FIREWORKS, new FireworksComponent(2, List.of(explosion)));

            FireworkRocketEntity entity = new FireworkRocketEntity(world, ox, y + i * 0.5, oz, rocket);
            world.spawnEntity(entity);
        }
    }

    public String buildStatsJson(String winningTeamId) {
        StringBuilder json = new StringBuilder("{\n");
        json.append("  \"winner\": \"").append(winningTeamId != null ? winningTeamId : "none").append("\",\n");
        json.append("  \"durationTicks\": ").append(endTick - startTick).append(",\n");
        json.append("  \"players\": [\n");

        int idx = 0;
        for (PlayerStats ps : playerStats.values()) {
            if (idx > 0) json.append(",\n");
            json.append("    {\n");
            json.append("      \"uuid\": \"").append(ps.uuid).append("\",\n");
            json.append("      \"name\": \"").append(ps.name).append("\",\n");
            json.append("      \"team\": \"").append(ps.teamId != null ? ps.teamId : "none").append("\",\n");
            json.append("      \"kills\": ").append(ps.kills).append(",\n");
            json.append("      \"finalKills\": ").append(ps.finalKills).append(",\n");
            json.append("      \"bedsBroken\": ").append(ps.bedsBroken).append(",\n");
            json.append("      \"damageDealt\": ").append(ps.damageDealt).append(",\n");
            json.append("      \"mvpScore\": ").append(ps.calculateScore()).append("\n");
            json.append("    }");
            idx++;
        }
        json.append("\n  ]\n}");
        return json.toString();
    }

    public void exportStatsJson(Path statsDirectory, String winningTeamId) {
        if (statsDirectory == null) return;
        try {
            if (!Files.exists(statsDirectory)) {
                Files.createDirectories(statsDirectory);
            }
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            Path file = statsDirectory.resolve("match_" + timestamp + ".json");
            Files.writeString(file, buildStatsJson(winningTeamId));
        } catch (Exception e) {
            // Ignore stats export failure in non-essential env
        }
    }

    public static DyeColor getDyeColor(String colorName) {
        if (colorName == null) return DyeColor.RED;
        return switch (colorName.toLowerCase()) {
            case "blue" -> DyeColor.BLUE;
            case "green" -> DyeColor.GREEN;
            case "yellow" -> DyeColor.YELLOW;
            case "gold", "orange" -> DyeColor.ORANGE;
            case "dark_purple", "purple" -> DyeColor.PURPLE;
            case "aqua", "cyan" -> DyeColor.CYAN;
            case "light_purple", "pink" -> DyeColor.PINK;
            default -> DyeColor.RED;
        };
    }

    public Map<UUID, PlayerStats> getPlayerStats() {
        return Collections.unmodifiableMap(playerStats);
    }
}
