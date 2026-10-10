package com.puffspark.furgame.game;

import com.puffspark.furgame.FurGameServer;
import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.barrier.BarrierVisualManager;
import com.puffspark.furgame.bed.BedManager;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.race.RaceManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import com.puffspark.furgame.territory.Vec2d;

import com.puffspark.furgame.item.TacticalItemManager;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Objects;
import java.util.UUID;

/**
 * Main state machine and coordinator for FurGame match lifecycle.
 */
public class GameManager {
    public record StartValidationResult(boolean success, String message) {}

    private final ServerAdapter adapter;
    private final FurGameConfig config;
    private final TerritoryBoundary boundary;
    private final TeamManager teamManager;
    private final BedManager bedManager;
    private final BarrierVisualManager barrierManager;
    private final RaceManager raceManager;
    private final com.puffspark.furgame.stats.MatchStatsManager statsManager;

    private volatile GamePhase phase = GamePhase.WAITING;
    private volatile long remainingPrepTicks = 54000; // 2700s * 20 ticks
    private volatile String winningTeamId = null;
    private volatile boolean soloTestMode = false;

    public GameManager(ServerAdapter adapter, FurGameConfig config, TerritoryBoundary boundary,
                       TeamManager teamManager, BedManager bedManager, BarrierVisualManager barrierManager) {
        this(adapter, config, boundary, teamManager, bedManager, barrierManager, new RaceManager(adapter, config));
    }

    public GameManager(ServerAdapter adapter, FurGameConfig config, TerritoryBoundary boundary,
                       TeamManager teamManager, BedManager bedManager, BarrierVisualManager barrierManager,
                       RaceManager raceManager) {
        this.adapter = Objects.requireNonNull(adapter, "adapter must not be null");
        this.config = config;
        this.boundary = Objects.requireNonNull(boundary, "boundary must not be null");
        this.teamManager = Objects.requireNonNull(teamManager, "teamManager must not be null");
        this.bedManager = Objects.requireNonNull(bedManager, "bedManager must not be null");
        this.barrierManager = Objects.requireNonNull(barrierManager, "barrierManager must not be null");
        this.raceManager = raceManager != null ? raceManager : new RaceManager(adapter, config);
        this.raceManager.setTeamManager(this.teamManager);
        this.statsManager = new com.puffspark.furgame.stats.MatchStatsManager();
        this.bedManager.setStatsManager(this.statsManager);

        if (config != null && config.getPhases() != null) {
            this.remainingPrepTicks = config.getPhases().getPreparationDurationSeconds() * 20L;
        }
    }


    public GamePhase getPhase() {
        return phase;
    }

    public long getRemainingPrepTicks() {
        return remainingPrepTicks;
    }

    public String getWinningTeamId() {
        return winningTeamId;
    }

    public TerritoryBoundary getBoundary() {
        return boundary;
    }

    public TeamManager getTeamManager() {
        return teamManager;
    }

    public BedManager getBedManager() {
        return bedManager;
    }

    public BarrierVisualManager getBarrierManager() {
        return barrierManager;
    }

    public ServerAdapter getAdapter() {
        return adapter;
    }

    public com.puffspark.furgame.stats.MatchStatsManager getStatsManager() {
        return statsManager;
    }

    public StartValidationResult validateStart() {
        if (phase != GamePhase.WAITING) {
            return new StartValidationResult(false, "Game is already in progress: " + phase);
        }
        if (teamManager.getAllTeams().size() != TeamManager.TEAM_COUNT) {
            return new StartValidationResult(false, "Expected exactly 8 teams, found " + teamManager.getAllTeams().size());
        }

        for (TeamData team : teamManager.getAllTeams()) {
            if (team.getMembers().size() != TeamManager.PLAYERS_PER_TEAM) {
                return new StartValidationResult(false,
                        "Team " + team.getId() + " has " + team.getMembers().size() + " players (expected " + TeamManager.PLAYERS_PER_TEAM + ")");
            }
            if (!team.isBedAlive()) {
                return new StartValidationResult(false, "Team " + team.getId() + " bed is missing or destroyed");
            }
        }
        return new StartValidationResult(true, "Validation passed: 8 teams of 4 players ready");
    }

    public synchronized boolean startGame() {
        return startGame(false);
    }

    public synchronized boolean startGame(boolean force) {
        if (!force) {
            StartValidationResult validation = validateStart();
            if (!validation.success()) {
                adapter.broadcastMessage("§cCannot start match: " + validation.message());
                return false;
            }
        }

        phase = GamePhase.STARTING;
        phase = GamePhase.PREPARATION;
        winningTeamId = null;
        statsManager.startMatch(adapter.getCurrentTick());

        if (config != null && config.getPhases() != null) {
            this.remainingPrepTicks = config.getPhases().getPreparationDurationSeconds() * 20L;
        } else {
            this.remainingPrepTicks = 54000L;
        }

        // Auto-eliminate empty teams (essential for debug / test matches with < 8 teams populated)
        int populatedTeamsCount = 0;
        for (TeamData team : teamManager.getAllTeams()) {
            if (team.getMembers().isEmpty()) {
                team.setEliminated(true);
                team.setBedAlive(false);
            } else {
                populatedTeamsCount++;
            }
        }
        this.soloTestMode = (populatedTeamsCount <= 1);

        String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";

        // Physically place team beds in the game world ONLY if auto generation is enabled in config
        if (config != null && config.isAutoGenerateBeds()) {
            bedManager.spawnAllBeds(gameWorld);
        }

        // Teleport all players to their team base coordinates in Game World
        for (TeamData team : teamManager.getAllTeams()) {
            if (team.getMembers().isEmpty()) continue;
            Vec2d base = team.getBasePosition();
            double spawnY = team.getSpawnY();
            float spawnYaw = team.getSpawnYaw();
            float spawnPitch = team.getSpawnPitch();
            for (UUID playerId : team.getMembers()) {
                adapter.clearLobbyItems(playerId);
                adapter.teleportPlayer(playerId, gameWorld, base.x(), spawnY, base.z(), spawnYaw, spawnPitch);
                adapter.setPlayerGameMode(playerId, "SURVIVAL");
                if (raceManager != null && (config == null || config.isRacesEnabled())) {
                    raceManager.applyImmediatePerks(playerId);
                }
            }
        }

        // Spawn BlockDisplay visual barriers
        barrierManager.spawnBarriers();

        adapter.broadcastTitle("§6§lФАЗА ПОДГОТОВКИ", force ? "§e[Тестовый режим]" : "§7Сбор ресурсов и защита базы", 10, 70, 20);
        if (soloTestMode) {
            adapter.broadcastMessage("§e⚡ Одиночный тест: пустые команды убраны, триггер победы заморожен для тестов.");
        } else if (force) {
            adapter.broadcastMessage("§e⚡ Форсированный старт! В игре команд: §f" + populatedTeamsCount);
        } else {
            adapter.broadcastMessage("§6⚡ Матч начался! Фаза подготовки: укрепляйте базу и развивайтесь.");
        }
        adapter.playSound("entity.ender_dragon.growl", 1.0f, 1.0f);

        return true;
    }

    public void setRemainingPrepTicks(long ticks) {
        this.remainingPrepTicks = Math.max(0, ticks);
        if (this.remainingPrepTicks == 0 && phase == GamePhase.PREPARATION) {
            transitionToWar();
        }
    }

    public boolean skipToWar() {
        if (phase != GamePhase.PREPARATION) {
            return false;
        }
        transitionToWar();
        return true;
    }

    public void teleportToLobby(UUID playerId) {
        String lobbyWorld = (config != null && config.getLobby() != null) ? config.getLobby().getDimensionKey() : "furgame:lobby";
        double x = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnX() : 0.5;
        double y = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnY() : 65.0;
        double z = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnZ() : 0.5;
        adapter.teleportPlayer(playerId, lobbyWorld, x, y, z, 0.0f, 0.0f);
    }

    public void teleportToGame(UUID playerId) {
        String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";
        TeamData team = teamManager.getPlayerTeam(playerId);
        double x = team != null ? team.getBasePosition().x() : 0.5;
        double y = team != null ? team.getSpawnY() : 65.0;
        double z = team != null ? team.getBasePosition().z() : 0.5;
        float yaw = team != null ? team.getSpawnYaw() : 0.0f;
        float pitch = team != null ? team.getSpawnPitch() : 0.0f;
        adapter.teleportPlayer(playerId, gameWorld, x, y, z, yaw, pitch);
    }

    public void teleportToBed(UUID playerId, String optionalTeamId) {
        String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";
        TeamData team = null;
        if (optionalTeamId != null && !optionalTeamId.isBlank()) {
            team = teamManager.getTeam(optionalTeamId);
        }
        if (team == null) {
            team = teamManager.getPlayerTeam(playerId);
        }
        if (team == null) {
            team = teamManager.getTeam("team_1");
        }
        if (team != null) {
            double x = team.getBedPosition().x();
            double y = team.getBedY() + 0.5;
            double z = team.getBedPosition().z();
            adapter.teleportPlayer(playerId, gameWorld, x, y, z, 0.0f, 0.0f);
        }
    }

    private Boolean autoTeleportToLobbyOverride = null;

    public boolean isAutoTeleportToLobbyOnJoin() {
        if (autoTeleportToLobbyOverride != null) {
            return autoTeleportToLobbyOverride;
        }
        return config == null || config.getLobby() == null || config.getLobby().isAutoTeleportOnJoin();
    }

    public void setAutoTeleportToLobbyOnJoin(boolean enabled) {
        this.autoTeleportToLobbyOverride = enabled;
        if (config != null && config.getLobby() != null) {
            config.getLobby().setAutoTeleportOnJoin(enabled);
            if (FurGameServer.getInstance() != null) {
                FurGameServer.getInstance().saveConfig();
            }
        }
    }

    public void setLobbySpawn(double x, double y, double z, float yaw, float pitch) {
        setLobbySpawn(null, x, y, z, yaw, pitch);
    }

    public void setLobbySpawn(String dimensionKey, double x, double y, double z, float yaw, float pitch) {
        if (config != null && config.getLobby() != null) {
            if (dimensionKey != null && !dimensionKey.isBlank()) {
                config.getLobby().setDimensionKey(dimensionKey);
            }
            config.getLobby().setSpawnX(x);
            config.getLobby().setSpawnY(y);
            config.getLobby().setSpawnZ(z);
            config.getLobby().setSpawnYaw(yaw);
            config.getLobby().setSpawnPitch(pitch);
            if (FurGameServer.getInstance() != null) {
                FurGameServer.getInstance().saveConfig();
            }
        }
    }

    public void setTeamSpawn(String teamId, double x, double y, double z, float yaw) {
        if (config != null) {
            var tc = config.getTeamConfig(teamId);
            if (tc != null) {
                tc.setSpawnX(x);
                tc.setSpawnY(y);
                tc.setSpawnZ(z);
                tc.setSpawnYaw(yaw);
                if (FurGameServer.getInstance() != null) {
                    FurGameServer.getInstance().saveConfig();
                }
            }
        }
        TeamData team = teamManager.getTeam(teamId);
        if (team != null) {
            team.setBasePosition(new Vec2d(x, z));
        }
    }

    public void setTeamBed(String teamId, int x, int y, int z) {
        if (config != null) {
            var tc = config.getTeamConfig(teamId);
            if (tc != null) {
                tc.setBedX(x);
                tc.setBedY(y);
                tc.setBedZ(z);
                if (FurGameServer.getInstance() != null) {
                    FurGameServer.getInstance().saveConfig();
                }
            }
        }
        TeamData team = teamManager.getTeam(teamId);
        if (team != null) {
            team.setBedPosition(new Vec2d(x, z));
            team.setBedY(y);
        }
    }

    public void tick(long deltaTicks) {
        if (phase == GamePhase.PREPARATION) {
            remainingPrepTicks -= deltaTicks;

            // Broadcast remaining time action bar periodically
            if (remainingPrepTicks % 20 == 0) {
                long totalSeconds = Math.max(0, remainingPrepTicks / 20);
                long minutes = totalSeconds / 60;
                long seconds = totalSeconds % 60;
                String timeStr = String.format("§6Preparation: §e%02d:%02d", minutes, seconds);
                adapter.broadcastActionBar(timeStr);
            }

            if (remainingPrepTicks <= 0) {
                transitionToWar();
            }
        }

        if (phase == GamePhase.WAR || phase == GamePhase.PREPARATION) {
            checkBaseTrapsAndAlarms();
            tickTeamGenerators(deltaTicks);
        }
    }

    private long totalGameTicks = 0;

    private void tickTeamGenerators(long deltaTicks) {
        totalGameTicks += deltaTicks;
        if (FurGameServer.getInstance() == null || FurGameServer.getInstance().getServer() == null) return;
        var server = FurGameServer.getInstance().getServer();
        var world = server.getOverworld();
        if (world == null) return;

        for (TeamData team : teamManager.getAllTeams()) {
            if (team.isEliminated()) continue;
            int level = team.getGeneratorLevel();
            if (level <= 0) continue; // Generator is not unlocked initially

            Vec2d basePos = team.getBasePosition();
            double spawnY = team.getSpawnY();
            double gx = basePos.x();
            double gy = spawnY;
            double gz = basePos.z();

            // Generator visual particles
            if (totalGameTicks % 10 == 0) {
                world.spawnParticles(net.minecraft.particle.ParticleTypes.FLAME, gx, gy + 0.2, gz, 2, 0.2, 0.1, 0.2, 0.01);
                world.spawnParticles(net.minecraft.particle.ParticleTypes.SMOKE, gx, gy + 0.3, gz, 1, 0.1, 0.1, 0.1, 0.01);
            }

            int ironInterval = switch (level) {
                case 1 -> 60; // 3.0s
                case 2 -> 40; // 2.0s
                case 3 -> 25; // 1.25s
                default -> 60;
            };
            if (team.isForgeHasteActive()) {
                ironInterval = (int) (ironInterval * 0.7f);
            }

            if (totalGameTicks % ironInterval == 0) {
                net.minecraft.util.math.Box capBox = new net.minecraft.util.math.Box(gx - 3.0, gy - 1.0, gz - 3.0, gx + 3.0, gy + 2.0, gz + 3.0);
                int ironCount = 0;
                for (net.minecraft.entity.ItemEntity ie : world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, capBox, e -> e.getStack().isOf(net.minecraft.item.Items.IRON_INGOT))) {
                    ironCount += ie.getStack().getCount();
                }
                if (ironCount < 64) {
                    net.minecraft.entity.ItemEntity item = new net.minecraft.entity.ItemEntity(world, gx, gy + 0.4, gz, new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_INGOT));
                    item.setVelocity(0, 0.15, 0);
                    world.spawnEntity(item);
                }
            }

            // Gold Generation (Levels 2 and 3)
            if (level >= 2) {
                int goldInterval = (level == 2) ? 140 : 80; // 7.0s or 4.0s
                if (team.isForgeHasteActive()) {
                    goldInterval = (int) (goldInterval * 0.7f);
                }
                if (totalGameTicks % goldInterval == 0) {
                    net.minecraft.util.math.Box capBox = new net.minecraft.util.math.Box(gx - 3.0, gy - 1.0, gz - 3.0, gx + 3.0, gy + 2.0, gz + 3.0);
                    int goldCount = 0;
                    for (net.minecraft.entity.ItemEntity ie : world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, capBox, e -> e.getStack().isOf(net.minecraft.item.Items.GOLD_INGOT))) {
                        goldCount += ie.getStack().getCount();
                    }
                    if (goldCount < 32) {
                        net.minecraft.entity.ItemEntity item = new net.minecraft.entity.ItemEntity(world, gx, gy + 0.4, gz, new net.minecraft.item.ItemStack(net.minecraft.item.Items.GOLD_INGOT));
                        item.setVelocity(0, 0.15, 0);
                        world.spawnEntity(item);
                        world.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA, gx, gy + 0.2, gz, 1, 0.1, 0.1, 0.1, 0.01);
                    }
                }
            }
        }
    }

    private void checkBaseTrapsAndAlarms() {
        if (FurGameServer.getInstance() == null || FurGameServer.getInstance().getServer() == null) return;
        var server = FurGameServer.getInstance().getServer();
        var playerManager = server.getPlayerManager();
        if (playerManager == null) return;

        for (TeamData team : teamManager.getAllTeams()) {
            if (team.isEliminated()) continue;
            boolean hasAlarm = team.isBaseAlarmActive();
            boolean hasTrap = team.isBedFatigueTrapActive();
            if (!hasAlarm && !hasTrap) continue;

            Vec2d basePos = team.getBasePosition();
            Vec2d bedPos = team.getBedPosition() != null ? team.getBedPosition() : basePos;

            for (ServerPlayerEntity player : playerManager.getPlayerList()) {
                if (player.isSpectator() || player.isCreative()) continue;
                if (team.getMembers().contains(player.getUuid())) continue; // Ignore teammates

                // Check Alarm (within 22 blocks of base or bed)
                if (hasAlarm) {
                    double distSq = player.squaredDistanceTo(basePos.x(), player.getY(), basePos.z());
                    double bedDistSq = player.squaredDistanceTo(bedPos.x(), player.getY(), bedPos.z());
                    if (distSq <= 22.0 * 22.0 || bedDistSq <= 22.0 * 22.0) {
                        team.setBaseAlarmActive(false);
                        hasAlarm = false;
                        // Apply effects to intruder
                        player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.GLOWING, 200, 0, false, true));
                        player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.BLINDNESS, 80, 0, false, true));
                        player.sendMessage(net.minecraft.text.Text.literal("§c🚨 Вы активировали сигнализацию базы врага!"), true);

                        // Notify defending team
                        for (UUID memberId : team.getMembers()) {
                            ServerPlayerEntity defender = playerManager.getPlayer(memberId);
                            if (defender != null) {
                                defender.playSound(net.minecraft.sound.SoundEvents.BLOCK_BELL_USE, 1.0f, 1.0f);
                                defender.playSound(net.minecraft.sound.SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, 0.8f, 1.2f);
                                defender.sendMessage(net.minecraft.text.Text.literal("§c§l🚨 [ТРЕВОГА] §eВраг (" + player.getName().getString() + ") проник на вашу базу!"), false);
                            }
                        }
                    }
                }

                // Check Bed Fatigue Trap (within 10 blocks of bed)
                if (hasTrap && team.isBedAlive()) {
                    double distSq = player.squaredDistanceTo(bedPos.x(), player.getY(), bedPos.z());
                    if (distSq <= 10.0 * 10.0) {
                        team.setBedFatigueTrapActive(false);
                        hasTrap = false;
                        // Apply severe mining fatigue & slowness to intruder
                        player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.MINING_FATIGUE, 240, 2, false, true)); // Mining Fatigue III for 12s
                        player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOWNESS, 120, 1, false, true)); // Slowness II for 6s
                        player.sendMessage(net.minecraft.text.Text.literal("§c⚠ Вы попали в защитную ловушку кровати! Утомление III наложено!"), true);

                        // Notify defending team
                        for (UUID memberId : team.getMembers()) {
                            ServerPlayerEntity defender = playerManager.getPlayer(memberId);
                            if (defender != null) {
                                defender.playSound(net.minecraft.sound.SoundEvents.BLOCK_ANVIL_LAND, 0.9f, 1.0f);
                                defender.sendMessage(net.minecraft.text.Text.literal("§c§l🛡 [ЛОВУШКА КРОВАТИ] §eВраг (" + player.getName().getString() + ") наступил в ловушку утомления возле кровати!"), false);
                            }
                        }
                    }
                }
            }
        }
    }

    public synchronized void transitionToWar() {
        if (phase != GamePhase.PREPARATION) return;

        phase = GamePhase.WAR;
        remainingPrepTicks = 0;

        // Clear all barriers
        barrierManager.clearAllBarriers();

        if (com.puffspark.furgame.FurGameServer.getInstance() != null) {
            var srv = com.puffspark.furgame.FurGameServer.getInstance().getServer();
            var altar = com.puffspark.furgame.FurGameServer.getInstance().getAltarManager();
            if (altar != null && srv != null) {
                altar.onPhaseChanged(GamePhase.WAR, srv);
            }
        }

        adapter.broadcastTitle("§c§lБИТВА НАЧАЛАСЬ!", "§eБарьеры сняты · Кровати уязвимы", 10, 70, 20);
        adapter.broadcastMessage("§c⚔ Фаза Войны активирована! Барьеры сняты, PvP включено во всех секторах.");
        adapter.playSound("ui.toast.challenge_complete", 1.0f, 1.0f);
    }

    public boolean canDamage(UUID attackerId, UUID victimId) {
        if (attackerId.equals(victimId)) return false;

        TeamData attackerTeam = teamManager.getPlayerTeam(attackerId);
        TeamData victimTeam = teamManager.getPlayerTeam(victimId);

        if (attackerTeam == null || victimTeam == null) return false;

        // Friendly fire is strictly disabled
        if (attackerTeam.getId().equals(victimTeam.getId())) {
            return false;
        }

        // In PREPARATION: PvP is disabled
        if (phase == GamePhase.PREPARATION) {
            return false;
        }

        // In WAR: PvP is enabled between living players
        if (phase == GamePhase.WAR) {
            return !attackerTeam.isPlayerEliminated(attackerId) && !victimTeam.isPlayerEliminated(victimId);
        }

        return false;
    }

    public boolean handlePlayerMovement(UUID playerId, double toX, double toZ) {
        return handlePlayerMovement(playerId, toX, 64.0, toZ);
    }

    public boolean handlePlayerMovement(UUID playerId, double toX, double toY, double toZ) {
        if (phase != GamePhase.PREPARATION) {
            return true;
        }

        TeamData team = teamManager.getPlayerTeam(playerId);
        if (team == null) return true;

        int expectedSector = team.getIndex();
        TerritoryBoundary.BoundaryProximity prox = boundary.getProximity(toX, toZ, expectedSector);

        if (prox.distance() <= 0.35) {
            Vec2d valid = boundary.getNearestValidPosition(toX, toZ, expectedSector);
            String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";
            adapter.teleportPlayer(playerId, gameWorld, valid.x(), toY, valid.z(), 0.0f, 0.0f);
            adapter.sendPlayerMessage(playerId, "§c[Barrier] Sector boundary barrier active!");
            return false;
        }

        return true;
    }

    public boolean handleServerPlayerMovement(net.minecraft.server.network.ServerPlayerEntity player) {
        if (phase != GamePhase.PREPARATION || player == null || player.isSpectator()) {
            return true;
        }

        TeamData team = teamManager.getPlayerTeam(player.getUuid());
        if (team == null) return true;

        int expectedSector = team.getIndex();
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();

        TerritoryBoundary.BoundaryProximity prox = boundary.getProximity(px, pz, expectedSector);
        double dist = prox.distance();

        // 1. Reactive holographic circular particle shield when approaching boundary
        if (dist <= 14.0) {
            barrierManager.renderParticleWallForPlayer(player, expectedSector);
        }

        // 2. Physical forcefield bounce when touching boundary
        if (dist <= 0.35) {
            double safeX = prox.wallX() + prox.normalX() * 0.75;
            double safeZ = prox.wallZ() + prox.normalZ() * 0.75;

            // Physical bounce impulse
            double push = 0.35;
            player.setVelocity(prox.normalX() * push, player.getVelocity().y, prox.normalZ() * push);
            player.velocityModified = true;

            // Teleport preserving exact current Y height, yaw, and pitch
            player.networkHandler.requestTeleport(safeX, py, safeZ, player.getYaw(), player.getPitch());
            adapter.sendActionBar(player.getUuid(), "§c⚠ Граница сектора! Выход за пределы базы заблокирован до Войны.");
            return false;
        }

        return true;
    }

    public synchronized void handlePlayerDeath(UUID victimId) {
        handlePlayerDeath(victimId, null);
    }

    public synchronized void handlePlayerDeath(UUID victimId, UUID killerId) {
        TeamData team = teamManager.getPlayerTeam(victimId);
        if (team == null || team.isPlayerEliminated(victimId)) return;

        String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";
        String victimName = adapter.getPlayerName(victimId);
        if (victimName == null || victimName.isBlank()) victimName = "Боец";

        String killerName = killerId != null ? adapter.getPlayerName(killerId) : null;
        TeamData killerTeam = killerId != null ? teamManager.getPlayerTeam(killerId) : null;

        if (team.isBedAlive()) {
            if (killerId != null) {
                statsManager.recordKill(killerId, killerName, killerTeam != null ? killerTeam.getId() : null, false);
            }
            // Respawn at team base in SURVIVAL
            Vec2d base = team.getBasePosition();
            double spawnY = team.getSpawnY();
            float spawnYaw = team.getSpawnYaw();
            float spawnPitch = team.getSpawnPitch();
            adapter.teleportPlayer(victimId, gameWorld, base.x(), spawnY, base.z(), spawnYaw, spawnPitch);
            adapter.setPlayerGameMode(victimId, "SURVIVAL");
            adapter.broadcastMessage("§7Боец §f" + victimName + " §8[" + team.getDisplayName() + "] §7пал и возродился у кровати.");
        } else {
            // Elimination
            if (killerId != null) {
                statsManager.recordKill(killerId, killerName, killerTeam != null ? killerTeam.getId() : null, true);
            }
            team.markPlayerEliminated(victimId);
            adapter.setPlayerGameMode(victimId, "SPECTATOR");

            // Final kill feedback (clean message, no full-screen spam for individual fighter)
            if (killerName != null && !killerName.isBlank()) {
                adapter.broadcastMessage("§c☠ §f" + victimName + " §8[" + team.getDisplayName() + "] §7окончательно погиб (убит §f" + killerName + "§7).");
            } else {
                adapter.broadcastMessage("§c☠ §f" + victimName + " §8[" + team.getDisplayName() + "] §7погиб без кровати и выбыл.");
            }

            if (team.isEliminated()) {
                team.setEliminated(true);
                adapter.playSound("entity.lightning_bolt.thunder", 1.5f, 0.8f);
                adapter.playSound("entity.wither.death", 1.2f, 0.7f);
                adapter.broadcastTitle("§4§lКОМАНДА ВЫБЫЛА!", "§cВсе бойцы команды §l" + team.getDisplayName() + " §cпогибли", 10, 80, 25);
                adapter.broadcastMessage("§4✖ §fКоманда §l" + team.getDisplayName() + " §4ПОЛНОСТЬЮ УНИЧТОЖЕНА и выбывает из матча!");
            }

            // Check victory condition
            checkVictory();
        }
    }

    public void checkVictory() {
        if (phase != GamePhase.WAR) return;

        var activeTeams = teamManager.getActiveTeams();
        if (activeTeams.size() == 1) {
            if (soloTestMode) {
                // In solo test sandbox mode, do not trigger instant victory finish so the tester can continue exploring
                return;
            }
            TeamData winner = activeTeams.getFirst();
            winningTeamId = winner.getId();
            phase = GamePhase.FINISHED;

            statsManager.finishMatch(adapter.getCurrentTick());

            adapter.broadcastTitle("§6§lПОБЕДА!", "§fКоманда §e" + winner.getDisplayName() + " §fодержала триумф!", 10, 100, 30);
            adapter.playSound("ui.toast.challenge_complete", 1.0f, 1.0f);

            // Match summary & fireworks
            statsManager.broadcastMatchSummary(adapter, winner);

            if (com.puffspark.furgame.FurGameServer.getInstance() != null) {
                var srv = com.puffspark.furgame.FurGameServer.getInstance().getServer();
                if (srv != null) {
                    statsManager.spawnVictoryFireworks(srv, winner);
                }
                var cfgPath = com.puffspark.furgame.FurGameServer.getInstance().getConfigPath();
                if (cfgPath != null) {
                    statsManager.exportStatsJson(cfgPath.getParent().resolve("furgame_stats"), winner.getId());
                }
            }
        } else if (activeTeams.isEmpty()) {
            phase = GamePhase.FINISHED;
            statsManager.finishMatch(adapter.getCurrentTick());
            adapter.broadcastTitle("§7НИЧЬЯ", "§7Все команды пали", 10, 100, 30);
            statsManager.broadcastMatchSummary(adapter, null);
        }
    }

    public boolean isSoloTestMode() {
        return soloTestMode;
    }

    public void setSoloTestMode(boolean soloTestMode) {
        this.soloTestMode = soloTestMode;
    }

    public synchronized void stopGame() {
        returnAllToLobby();
    }

    public synchronized void returnAllToLobby() {
        barrierManager.clearAllBarriers();
        phase = GamePhase.WAITING;
        soloTestMode = false;

        for (TeamData team : teamManager.getAllTeams()) {
            for (UUID playerId : team.getMembers()) {
                teleportToLobby(playerId);
                adapter.setPlayerGameMode(playerId, "ADVENTURE");
            }
        }

        teamManager.resetMatchState();
        bedManager.reset();
        if (raceManager != null) {
            raceManager.resetAll();
        }
        winningTeamId = null;

        adapter.broadcastMessage("§a[!] Match terminated. All players returned to Lobby World. Ready for next match.");
    }

    public void handlePlayerJoin(UUID playerId) {
        boolean autoLobby = isAutoTeleportToLobbyOnJoin();
        if (phase == GamePhase.WAITING) {
            if (autoLobby) {
                teleportToLobby(playerId);
                adapter.setPlayerGameMode(playerId, "ADVENTURE");
            }
        } else if (phase == GamePhase.PREPARATION || phase == GamePhase.WAR) {
            TeamData team = teamManager.getPlayerTeam(playerId);
            if (team == null) {
                // Late joiner not registered in any team
                if (autoLobby) {
                    teleportToLobby(playerId);
                    adapter.setPlayerGameMode(playerId, "ADVENTURE");
                    adapter.sendPlayerMessage(playerId, "§eA match is currently in progress. You are waiting in the Lobby.");
                } else {
                    String gameWorld = (config != null && config.getGameDimension() != null) ? config.getGameDimension() : "minecraft:overworld";
                    adapter.teleportPlayer(playerId, gameWorld, 0.0, 100.0, 0.0, 0.0f, 0.0f);
                    adapter.setPlayerGameMode(playerId, "SPECTATOR");
                    adapter.sendPlayerMessage(playerId, "§eA match is currently in progress. You are in SPECTATOR mode.");
                }
            } else {
                // Reconnecting team member
                if (team.isPlayerEliminated(playerId) || !team.isBedAlive()) {
                    adapter.setPlayerGameMode(playerId, "SPECTATOR");
                    adapter.sendPlayerMessage(playerId, "§cYour team bed was destroyed or you were eliminated. SPECTATOR mode active.");
                } else {
                    adapter.setPlayerGameMode(playerId, "SURVIVAL");
                    teleportToBed(playerId, team.getId());
                    if (raceManager != null) {
                        raceManager.applyImmediatePerks(playerId);
                    }
                    adapter.sendPlayerMessage(playerId, "§aReconnected to match! Teleported to your team base.");
                }
            }
        }
    }

    public void ensureLockedItems(ServerPlayerEntity spe) {
        if (spe == null) return;
        if (phase != GamePhase.PREPARATION && phase != GamePhase.WAR) return;
        if (spe.isSpectator()) return;
        TeamData team = teamManager != null ? teamManager.getPlayerTeam(spe.getUuid()) : null;
        if (team == null || team.isPlayerEliminated(spe.getUuid())) return;

        var inv = spe.getInventory();

        // 1. Remove duplicate locked items from any other slots (except 16 and 17)
        for (int i = 0; i < inv.size(); i++) {
            if (i == 16 || i == 17) continue;
            ItemStack stack = inv.getStack(i);
            if (TacticalItemManager.isLockedItem(stack)) {
                inv.setStack(i, ItemStack.EMPTY);
            }
        }

        // 2. Ensure slot 17 has Recall Scroll (top-right inventory slot)
        ItemStack slot17 = inv.getStack(17);
        if (!TacticalItemManager.isLockedItem(slot17) || !slot17.getName().getString().contains("Возвращения")) {
            if (!slot17.isEmpty()) {
                spe.giveItemStack(slot17.copy());
            }
            inv.setStack(17, TacticalItemManager.createRecallScroll());
        }

        // 3. Ensure slot 16 has Glyph Core (adjacent top-right inventory slot)
        ItemStack slot16 = inv.getStack(16);
        if (!TacticalItemManager.isLockedItem(slot16) || !slot16.getName().getString().contains("Глифа")) {
            if (!slot16.isEmpty()) {
                spe.giveItemStack(slot16.copy());
            }
            inv.setStack(16, TacticalItemManager.createGlyphCore());
        }

        // 4. Ensure slot 8 has Race Artifact if race is selected
        if (raceManager != null) {
            var race = raceManager.getPlayerRace(spe.getUuid());
            if (race != null) {
                com.puffspark.furgame.race.RaceArtifactManager.ensureArtifactInSlot(spe, race);
            }
        }
    }

    public void handlePlayerRespawn(UUID playerId) {
        boolean autoLobby = isAutoTeleportToLobbyOnJoin();
        if (phase == GamePhase.WAITING) {
            if (autoLobby) {
                teleportToLobby(playerId);
                adapter.setPlayerGameMode(playerId, "ADVENTURE");
            }
        } else if (phase == GamePhase.PREPARATION || phase == GamePhase.WAR) {
            TeamData team = teamManager.getPlayerTeam(playerId);
            if (team != null && team.isBedAlive() && !team.isPlayerEliminated(playerId)) {
                teleportToBed(playerId, team.getId());
                adapter.setPlayerGameMode(playerId, "SURVIVAL");
                if (raceManager != null) {
                    raceManager.applyImmediatePerks(playerId);
                }
            } else {
                adapter.setPlayerGameMode(playerId, "SPECTATOR");
                if (team != null) {
                    team.markPlayerEliminated(playerId);
                    if (team.isEliminated()) {
                        team.setEliminated(true);
                        checkVictory();
                    }
                }
            }
        }
    }

    public RaceManager getRaceManager() {
        return raceManager;
    }
}
