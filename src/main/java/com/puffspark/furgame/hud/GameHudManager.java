package com.puffspark.furgame.hud;

import com.puffspark.furgame.game.GameManager;
import com.puffspark.furgame.game.GamePhase;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PlayerListHeaderS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerSpawnPositionS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.HashSet;
import java.util.Set;

/**
 * Handles Top BossBar, Tab List Header/Footer, and Bed Compass tracking.
 */
public class GameHudManager {
    private final ServerBossBar bossBar;
    private final java.util.Map<java.util.UUID, ServerBossBar> playerCompassBars = new java.util.concurrent.ConcurrentHashMap<>();

    private static final String[] CARDINAL_NAMES = { "С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ" };
    private static final double[] CARDINAL_YAWS = { 180.0, -135.0, -90.0, -45.0, 0.0, 45.0, 90.0, 135.0 };

    public GameHudManager() {
        this.bossBar = new ServerBossBar(
            Text.literal("FurGame"),
            BossBar.Color.GREEN,
            BossBar.Style.PROGRESS
        );
    }

    public void tick(MinecraftServer server, GameManager gameManager, TeamManager teamManager) {
        if (server == null || gameManager == null || teamManager == null) return;

        var playerList = server.getPlayerManager().getPlayerList();
        int onlineCount = playerList.size();

        // 1. Sync players on Global Status BossBar
        Set<ServerPlayerEntity> currentPlayers = new HashSet<>(bossBar.getPlayers());
        for (ServerPlayerEntity p : playerList) {
            if (!currentPlayers.contains(p)) {
                bossBar.addPlayer(p);
            }
        }
        for (ServerPlayerEntity p : currentPlayers) {
            if (!playerList.contains(p)) {
                bossBar.removePlayer(p);
            }
        }

        // 2. Update BossBar content based on GamePhase
        GamePhase phase = gameManager.getPhase();
        switch (phase) {
            case WAITING -> {
                bossBar.setColor(BossBar.Color.YELLOW);
                bossBar.setName(Text.literal(String.format("§6ИГРЫ ФУР §8· §fИгроки: §e%d §8· §7Ожидание старта", onlineCount)));
                bossBar.setPercent(1.0f);
            }
            case PREPARATION -> {
                bossBar.setColor(BossBar.Color.YELLOW);
                long ticks = gameManager.getRemainingPrepTicks();
                long totalSecs = Math.max(0, ticks / 20);
                long mins = totalSecs / 60;
                long secs = totalSecs % 60;
                bossBar.setName(Text.literal(String.format("§6Подготовка §8· §e%02d:%02d §8· §7Защита баз", mins, secs)));
                bossBar.setPercent(Math.max(0.01f, Math.min(1.0f, (float) ticks / 54000.0f)));
            }
            case WAR -> {
                bossBar.setColor(BossBar.Color.RED);
                int aliveBeds = 0;
                for (TeamData team : teamManager.getAllTeams()) {
                    if (team.isBedAlive()) aliveBeds++;
                }
                int aliveTeams = teamManager.getActiveTeamsCount();
                bossBar.setName(Text.literal(String.format("§cБитва §8· §fКровати: §a%d §8· §fКоманды: §e%d", aliveBeds, aliveTeams)));
                bossBar.setPercent(Math.max(0.05f, (float) aliveTeams / 8.0f));
            }
            case FINISHED -> {
                bossBar.setColor(BossBar.Color.PURPLE);
                String winner = gameManager.getWinningTeamId();
                bossBar.setName(Text.literal(String.format("§6Финал §8· §fПобеда: §e%s", winner != null ? winner : "Ничья")));
                bossBar.setPercent(1.0f);
            }
        }

        // 3. Tab List Header & Footer (every second / 20 ticks)
        if (server.getTicks() % 20 == 0) {
            Text header = Text.literal("§6§l★ ИГРЫ ФУР ★\n§7Minecraft 1.21.1 Competitive");
            for (ServerPlayerEntity player : playerList) {
                TeamData team = teamManager.getPlayerTeam(player.getUuid());
                String teamText = (team != null) ? "§b" + team.getId() : "§7Без команды";
                var race = (gameManager.getRaceManager() != null) ? gameManager.getRaceManager().getPlayerRace(player.getUuid()) : null;
                String raceText = (race != null) ? race.getFormattedName() : "§7Не выбрана";
                Text footer = Text.literal(String.format("§eФаза: §a%s §7| §fКоманда: %s §7| §fРаса: %s §7| §fОнлайн: §e%d", phase.name(), teamText, raceText, onlineCount));
                player.networkHandler.sendPacket(new PlayerListHeaderS2CPacket(header, footer));
            }
        }

        // 4. Top-of-screen Ribbon Compass (BossBar)
        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean compassEnabled = fg != null && fg.getConfig() != null && fg.getConfig().isTopCompassEnabled();

        if (!compassEnabled || (phase != GamePhase.PREPARATION && phase != GamePhase.WAR)) {
            if (!playerCompassBars.isEmpty()) {
                playerCompassBars.values().forEach(ServerBossBar::clearPlayers);
                playerCompassBars.clear();
            }
        } else {
            // Update every 2 ticks for smooth rotation
            if (server.getTicks() % 2 == 0) {
                // Prune disconnected players
                playerCompassBars.keySet().removeIf(uuid -> {
                    boolean online = server.getPlayerManager().getPlayer(uuid) != null;
                    if (!online) {
                        ServerBossBar b = playerCompassBars.get(uuid);
                        if (b != null) b.clearPlayers();
                    }
                    return !online;
                });

                for (ServerPlayerEntity player : playerList) {
                    TeamData team = teamManager.getPlayerTeam(player.getUuid());
                    ServerBossBar compassBar = playerCompassBars.computeIfAbsent(player.getUuid(), u -> {
                        ServerBossBar bar = new ServerBossBar(
                            Text.empty(),
                            BossBar.Color.BLUE,
                            BossBar.Style.PROGRESS
                        );
                        bar.addPlayer(player);
                        return bar;
                    });

                    if (!compassBar.getPlayers().contains(player)) {
                        compassBar.addPlayer(player);
                    }

                    Text compassText = buildCompassBarText(player, team, teamManager);
                    compassBar.setName(compassText);
                    compassBar.setPercent(1.0f);
                }
            }
        }

        // 5. Bed Compass Direction and Actionbar (every 10 ticks in PREP/WAR)
        if (server.getTicks() % 10 == 0 && (phase == GamePhase.PREPARATION || phase == GamePhase.WAR)) {
            for (ServerPlayerEntity player : playerList) {
                TeamData team = teamManager.getPlayerTeam(player.getUuid());
                if (team == null) continue;

                // Target bed: own bed if alive, else nearest alive enemy bed
                int targetX;
                int targetY;
                int targetZ;
                String bedLabel;

                if (team.isBedAlive()) {
                    targetX = (int) Math.floor(team.getBedPosition().x());
                    targetY = (int) Math.floor(team.getBedY());
                    targetZ = (int) Math.floor(team.getBedPosition().z());
                    bedLabel = "Ваша кровать";
                } else {
                    TeamData nearestEnemy = null;
                    double nearestDistSq = Double.MAX_VALUE;
                    for (TeamData other : teamManager.getAllTeams()) {
                        if (!other.getId().equals(team.getId()) && other.isBedAlive()) {
                            double dx = other.getBedPosition().x() - player.getX();
                            double dz = other.getBedPosition().z() - player.getZ();
                            double dsq = dx * dx + dz * dz;
                            if (dsq < nearestDistSq) {
                                nearestDistSq = dsq;
                                nearestEnemy = other;
                            }
                        }
                    }
                    if (nearestEnemy != null) {
                        targetX = (int) Math.floor(nearestEnemy.getBedPosition().x());
                        targetY = (int) Math.floor(nearestEnemy.getBedY());
                        targetZ = (int) Math.floor(nearestEnemy.getBedPosition().z());
                        bedLabel = "Вражеская кровать (" + nearestEnemy.getId() + ")";
                    } else {
                        continue;
                    }
                }

                // Update physical compass pointing packet
                BlockPos bedPos = new BlockPos(targetX, targetY, targetZ);
                player.networkHandler.sendPacket(new PlayerSpawnPositionS2CPacket(bedPos, 0.0f));

                // If player is holding a compass in main or offhand, display directional HUD in actionbar
                boolean holdingCompass = player.getMainHandStack().isOf(Items.COMPASS) || player.getOffHandStack().isOf(Items.COMPASS);
                if (holdingCompass) {
                    double px = player.getX();
                    double pz = player.getZ();
                    int dist = (int) Math.hypot(targetX - px, targetZ - pz);
                    String arrow = calculateDirectionArrow(player.getYaw(), px, pz, targetX, targetZ);
                    String targetColor = team.isBedAlive() ? "§a" : "§c";
                    player.sendMessage(Text.literal(String.format("§7Цель: %s%s §8· §f%s §e%dм", targetColor, bedLabel, arrow, dist)), true);
                }
            }
        }
    }

    private Text buildCompassBarText(ServerPlayerEntity player, TeamData team, TeamManager teamManager) {
        float yaw = player.getYaw();
        int azimuth = (int) Math.round((yaw + 180.0) % 360.0);
        if (azimuth < 0) azimuth += 360;

        // Render Ribbon Tape: span from -40 to +40 degrees (step 10)
        StringBuilder tape = new StringBuilder();
        tape.append(String.format("§8[§f%03d°§8] ", azimuth));

        for (int step = -4; step <= 4; step++) {
            if (step == 0) {
                tape.append("§e▼");
            } else {
                double targetOffset = step * 10.0;
                String cardinalFound = null;
                for (int i = 0; i < CARDINAL_YAWS.length; i++) {
                    double diff = MathHelper.wrapDegrees(CARDINAL_YAWS[i] - yaw);
                    if (Math.abs(diff - targetOffset) <= 5.0) {
                        cardinalFound = (i % 2 == 0 ? "§b" : "§7") + CARDINAL_NAMES[i];
                        break;
                    }
                }
                if (cardinalFound != null) {
                    tape.append(cardinalFound);
                } else {
                    tape.append("§8·");
                }
            }
            if (step < 4) {
                tape.append(" ");
            }
        }

        // Own Bed Target
        if (team != null) {
            tape.append(" §8| ");
            if (team.isBedAlive()) {
                double bx = team.getBedPosition().x();
                double bz = team.getBedPosition().z();
                int bDist = (int) Math.hypot(bx - player.getX(), bz - player.getZ());
                String bArr = calculateDirectionArrow(yaw, player.getX(), player.getZ(), bx, bz);
                tape.append("§a🏠 ").append(bArr).append(bDist).append("м");
            } else {
                tape.append("§c🏠✖");
            }
        }

        // Center Emerald Altar Target (at 0, 0)
        double cx = 0.0;
        double cz = 0.0;
        int cDist = (int) Math.hypot(cx - player.getX(), cz - player.getZ());
        String cArr = calculateDirectionArrow(yaw, player.getX(), player.getZ(), cx, cz);
        tape.append(" §8| §b💎 ").append(cArr).append(cDist).append("м");

        // Nearest Enemy Bed Target
        TeamData nearestEnemy = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (TeamData other : teamManager.getAllTeams()) {
            if ((team == null || !other.getId().equals(team.getId())) && other.isBedAlive()) {
                double dx = other.getBedPosition().x() - player.getX();
                double dz = other.getBedPosition().z() - player.getZ();
                double dsq = dx * dx + dz * dz;
                if (dsq < nearestDistSq) {
                    nearestDistSq = dsq;
                    nearestEnemy = other;
                }
            }
        }

        tape.append(" §8| ");
        if (nearestEnemy != null) {
            double ex = nearestEnemy.getBedPosition().x();
            double ez = nearestEnemy.getBedPosition().z();
            int eDist = (int) Math.hypot(ex - player.getX(), ez - player.getZ());
            String eArr = calculateDirectionArrow(yaw, player.getX(), player.getZ(), ex, ez);
            String col = getTeamColorCode(nearestEnemy.getIndex());
            tape.append(col).append("🛏 ").append(eArr).append(eDist).append("м §7(").append(nearestEnemy.getDisplayName()).append(")");
        } else {
            tape.append("§7🛏 Все сломаны");
        }

        return Text.literal(tape.toString());
    }

    private static String getTeamColorCode(int index) {
        return switch (index) {
            case 0 -> "§c"; // Red
            case 1 -> "§9"; // Blue
            case 2 -> "§a"; // Green
            case 3 -> "§e"; // Yellow
            case 4 -> "§6"; // Gold
            case 5 -> "§5"; // Dark Purple
            case 6 -> "§b"; // Aqua
            case 7 -> "§d"; // Light Purple
            default -> "§f";
        };
    }

    private String calculateDirectionArrow(float playerYaw, double px, double pz, double tx, double tz) {
        double dx = tx - px;
        double dz = tz - pz;
        double angleToTarget = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
        double diff = MathHelper.wrapDegrees(angleToTarget - playerYaw);

        if (diff >= -22.5 && diff <= 22.5) return "⬆";
        if (diff > 22.5 && diff < 67.5) return "⬈";
        if (diff >= 67.5 && diff <= 112.5) return "➡";
        if (diff > 112.5 && diff < 157.5) return "⬊";
        if (diff <= -22.5 && diff > -67.5) return "⬉";
        if (diff <= -67.5 && diff >= -112.5) return "⬅";
        if (diff < -112.5 && diff > -157.5) return "⬋";
        return "⬇";
    }

    public void clear() {
        bossBar.clearPlayers();
        playerCompassBars.values().forEach(ServerBossBar::clearPlayers);
        playerCompassBars.clear();
    }
}
