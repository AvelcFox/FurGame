package com.puffspark.furgame.test;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Headless discrete-event game simulation engine.
 * Fully encapsulates and exercises the 9 acceptance criteria steps from ORIGINAL_REQUEST.md
 * using pure mathematics and the RecordingTestServerAdapter.
 */
public class HeadlessGameSimulationRunner {

    public enum GamePhase {
        WAITING,
        STARTING,
        PREPARATION,
        WAR,
        FINISHED
    }

    public record Vec2(double x, double z) {}

    public static class TeamState {
        private final String id;
        private final int index; // 0..7
        private final List<SimulatedPlayer> members = new ArrayList<>();
        private boolean bedAlive = true;
        private boolean eliminated = false;
        private final Vec2 basePosition;

        public TeamState(String id, int index, Vec2 basePosition) {
            this.id = id;
            this.index = index;
            this.basePosition = basePosition;
        }

        public String getId() { return id; }
        public int getIndex() { return index; }
        public List<SimulatedPlayer> getMembers() { return members; }
        public boolean isBedAlive() { return bedAlive; }
        public void setBedAlive(boolean bedAlive) { this.bedAlive = bedAlive; }
        public boolean isEliminated() { return eliminated; }
        public void setEliminated(boolean eliminated) { this.eliminated = eliminated; }
        public Vec2 getBasePosition() { return basePosition; }

        public boolean hasLivingPlayers() {
            for (SimulatedPlayer p : members) {
                if (!p.isEliminated()) {
                    return true;
                }
            }
            return false;
        }
    }

    public record StartValidationResult(boolean success, String message) {}

    private final RecordingTestServerAdapter adapter;
    private final Map<String, TeamState> teams = new LinkedHashMap<>();
    private final Map<UUID, SimulatedPlayer> playersById = new ConcurrentHashMap<>();
    private GamePhase phase = GamePhase.WAITING;
    private long remainingPrepTicks = 54000; // 2700s * 20 ticks/sec
    private String winningTeamId = null;

    public static final double OUTER_RADIUS = 250.0;
    public static final double BASE_RADIUS = 130.0;
    public static final int SECTOR_COUNT = 8;
    public static final double SECTOR_ANGLE_STEP = 45.0; // 360 / 8

    public HeadlessGameSimulationRunner(RecordingTestServerAdapter adapter) {
        this.adapter = Objects.requireNonNull(adapter, "adapter must not be null");
        initializeTeams();
    }

    private void initializeTeams() {
        teams.clear();
        for (int i = 0; i < SECTOR_COUNT; i++) {
            String teamId = "team_" + (i + 1);
            // Team bases are centered along sector bisectors: theta = i * 45 + 22.5 deg
            double bisectorAngleDeg = i * SECTOR_ANGLE_STEP + 22.5;
            double rad = Math.toRadians(bisectorAngleDeg);
            double baseX = BASE_RADIUS * Math.cos(rad);
            double baseZ = BASE_RADIUS * Math.sin(rad);
            teams.put(teamId, new TeamState(teamId, i, new Vec2(baseX, baseZ)));
        }
    }

    public RecordingTestServerAdapter getAdapter() {
        return adapter;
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

    public TeamState getTeam(String teamId) {
        return teams.get(teamId);
    }

    public Map<String, TeamState> getAllTeams() {
        return Collections.unmodifiableMap(teams);
    }

    public SimulatedPlayer getPlayer(UUID id) {
        return playersById.get(id);
    }

    public List<SimulatedPlayer> getAllPlayers() {
        return new ArrayList<>(playersById.values());
    }

    // Step 1: Team & Roster Setup
    public boolean addPlayerToTeam(String teamId, SimulatedPlayer player) {
        TeamState team = teams.get(teamId);
        if (team == null) return false;
        if (team.getMembers().size() >= 4) {
            return false; // Max 4 players per team
        }
        player.setTeamId(teamId);
        team.getMembers().add(player);
        playersById.put(player.getId(), player);
        return true;
    }

    public void removePlayer(UUID playerId) {
        SimulatedPlayer player = playersById.remove(playerId);
        if (player != null && player.getTeamId() != null) {
            TeamState team = teams.get(player.getTeamId());
            if (team != null) {
                team.getMembers().remove(player);
            }
        }
    }

    // Step 2: /teamgame start validation
    public StartValidationResult validateStart() {
        if (phase != GamePhase.WAITING) {
            return new StartValidationResult(false, "Game is already in progress: " + phase);
        }
        if (teams.size() != 8) {
            return new StartValidationResult(false, "Expected exactly 8 teams, found " + teams.size());
        }
        for (TeamState team : teams.values()) {
            if (team.getMembers().size() != 4) {
                return new StartValidationResult(false,
                        "Team " + team.getId() + " has " + team.getMembers().size() + " players (expected 4)");
            }
            if (!team.isBedAlive()) {
                return new StartValidationResult(false, "Team " + team.getId() + " bed is missing or dead");
            }
        }
        return new StartValidationResult(true, "Validation passed: 8 teams with 4 players each ready");
    }

    public boolean executeCommand(String command, boolean isOp) {
        String trimmed = command.trim();
        if (trimmed.startsWith("/teamgame ")) {
            trimmed = trimmed.substring(10);
        }

        String[] parts = trimmed.split("\\s+");
        String sub = parts[0].toLowerCase();

        // Op level check: start, stop, reload require op level 2+
        if (sub.equals("start") || sub.equals("stop") || sub.equals("reload")) {
            if (!isOp) {
                adapter.broadcastMessage("§cYou do not have permission to execute this command (requires op level 2+)");
                return false;
            }
        }

        switch (sub) {
            case "start":
                StartValidationResult val = validateStart();
                if (!val.success()) {
                    adapter.broadcastMessage("§cCannot start match: " + val.message());
                    return false;
                }
                startGame();
                return true;

            case "stop":
                stopGame();
                return true;

            case "status":
                adapter.broadcastMessage("Match status: " + phase + ", active teams: " + getActiveTeamsCount());
                return true;

            case "teams":
                for (TeamState t : teams.values()) {
                    adapter.broadcastMessage(t.getId() + ": " + t.getMembers().size() + " players, bed: " + t.isBedAlive());
                }
                return true;

            case "reload":
                adapter.broadcastMessage("§aConfiguration reloaded successfully");
                return true;

            default:
                adapter.broadcastMessage("§cUnknown subcommand: " + sub);
                return false;
        }
    }

    public int getActiveTeamsCount() {
        int count = 0;
        for (TeamState team : teams.values()) {
            if (!team.isEliminated()) count++;
        }
        return count;
    }

    // Step 2 & 3 & 4: Start Game
    public void startGame() {
        phase = GamePhase.STARTING;
        phase = GamePhase.PREPARATION;
        remainingPrepTicks = 54000;

        // Step 3: Teleport all 32 players to team base coordinates in Game World
        for (TeamState team : teams.values()) {
            Vec2 base = team.getBasePosition();
            for (SimulatedPlayer player : team.getMembers()) {
                player.setPosition("minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                player.setGameMode("SURVIVAL");
                adapter.teleportPlayer(player.getId(), "minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                adapter.setPlayerGameMode(player.getId(), "SURVIVAL");
            }
        }

        // Step 4: PREPARATION activation: spawn 40 BlockDisplay visual barriers
        // 8 rays, 5 segments per ray (at distances 25, 75, 125, 175, 225)
        for (int r = 0; r < SECTOR_COUNT; r++) {
            double rayAngleDeg = r * SECTOR_ANGLE_STEP;
            double rad = Math.toRadians(rayAngleDeg);
            for (int seg = 0; seg < 5; seg++) {
                double dist = 25.0 + seg * 50.0;
                double segX = dist * Math.cos(rad);
                double segZ = dist * Math.sin(rad);
                adapter.spawnBarrierSegment(segX, 64.0, segZ, (float) rayAngleDeg, 50.0f, 64.0f);
            }
        }

        adapter.broadcastTitle("§6PREPARATION PHASE", "§e45 minutes remaining", 10, 70, 20);
        adapter.playSound("entity.ender_dragon.growl", 1.0f, 1.0f);
    }

    public void stopGame() {
        returnAllToLobby();
    }

    // Step 5: WAR transition
    public void tick(long ticks) {
        adapter.advanceTick(ticks);
        if (phase == GamePhase.PREPARATION) {
            remainingPrepTicks -= ticks;
            if (remainingPrepTicks <= 0) {
                transitionToWar();
            }
        }
    }

    public void fastForwardTicks(long ticks) {
        tick(ticks);
    }

    public void transitionToWar() {
        if (phase != GamePhase.PREPARATION) return;
        phase = GamePhase.WAR;
        remainingPrepTicks = 0;

        // Despawn all BlockDisplay barriers (guarantee zero leak)
        adapter.removeAllBarriers();

        adapter.broadcastTitle("§c§lWAR HAS BEGUN!", "§ePvP enabled! Barriers down!", 10, 70, 20);
        adapter.broadcastMessage("§c[!] WAR Phase activated! Radial barriers have fallen. All sectors open for combat.");
        adapter.playSound("ui.toast.challenge_complete", 1.0f, 1.0f);
    }

    // PvP Rules
    public boolean canDamage(UUID attackerId, UUID victimId) {
        if (attackerId.equals(victimId)) return false;
        SimulatedPlayer attacker = playersById.get(attackerId);
        SimulatedPlayer victim = playersById.get(victimId);
        if (attacker == null || victim == null) return false;

        // Friendly-fire is strictly disabled between teammates
        if (attacker.getTeamId() != null && attacker.getTeamId().equals(victim.getTeamId())) {
            return false;
        }

        // In PREPARATION: PvP is completely disabled
        if (phase == GamePhase.PREPARATION) {
            return false;
        }

        // In WAR: PvP is enabled between living players of different teams
        if (phase == GamePhase.WAR) {
            return !attacker.isEliminated() && !victim.isEliminated();
        }

        return false;
    }

    // Sector & Movement Math (Step 4 & 5)
    public int getSectorIndex(double x, double z) {
        double angleRad = Math.atan2(z, x);
        double angleDeg = Math.toDegrees(angleRad);
        if (angleDeg < 0) {
            angleDeg += 360.0;
        }
        int sector = (int) Math.floor(angleDeg / SECTOR_ANGLE_STEP);
        return sector % SECTOR_COUNT;
    }

    public boolean isInsideSector(double x, double z, int sectorId) {
        double distSq = x * x + z * z;
        if (distSq > OUTER_RADIUS * OUTER_RADIUS) {
            return false;
        }
        return getSectorIndex(x, z) == sectorId;
    }

    public Vec2 projectToSectorInterior(double x, double z, int sectorId) {
        // Project onto bisector ray of target sector with safe margin
        double bisectorDeg = sectorId * SECTOR_ANGLE_STEP + 22.5;
        double rad = Math.toRadians(bisectorDeg);
        double dist = Math.min(Math.sqrt(x * x + z * z), OUTER_RADIUS - 5.0);
        if (dist < 10.0) dist = 10.0;
        return new Vec2(dist * Math.cos(rad), dist * Math.sin(rad));
    }

    public boolean simulateMovement(UUID playerId, double toX, double toZ) {
        SimulatedPlayer player = playersById.get(playerId);
        if (player == null) return false;

        if (phase == GamePhase.PREPARATION) {
            TeamState team = teams.get(player.getTeamId());
            if (team == null) return false;
            int expectedSector = team.getIndex();

            // Enforce sector containment
            if (!isInsideSector(toX, toZ, expectedSector)) {
                // Emergency Snap-back: Reset velocity, snap player back to valid interior position
                Vec2 valid = projectToSectorInterior(toX, toZ, expectedSector);
                player.setPosition("minecraft:overworld", valid.x(), 64.0, valid.z(), 0.0f, 0.0f);
                adapter.teleportPlayer(playerId, "minecraft:overworld", valid.x(), 64.0, valid.z(), 0.0f, 0.0f);
                adapter.broadcastMessage("§c[Barrier] Emergency snap-back: Sector boundary violation prevented.");
                return false; // Movement blocked
            }
        }

        // Permitted movement
        player.setX(toX);
        player.setZ(toZ);
        return true;
    }

    // Step 6: Bed destruction
    public boolean destroyBed(String teamId, UUID breakerId) {
        TeamState team = teams.get(teamId);
        if (team == null) return false;
        if (!team.isBedAlive()) {
            return false; // Bed already destroyed
        }

        team.setBedAlive(false);
        adapter.broadcastTitle("§cBED DESTROYED!", "§f" + teamId + "'s bed was destroyed!", 10, 60, 20);
        adapter.broadcastMessage("§c[Bed] Bed of " + teamId + " has been destroyed! They will no longer respawn.");
        adapter.playSound("entity.ender_dragon.growl", 1.0f, 1.2f);
        return true;
    }

    // Step 7 & 8: Player death, elimination & victory
    public void handlePlayerDeath(UUID victimId) {
        SimulatedPlayer victim = playersById.get(victimId);
        if (victim == null || victim.isEliminated()) return;

        TeamState team = teams.get(victim.getTeamId());
        if (team == null) return;

        if (team.isBedAlive()) {
            // Respawn at team base in SURVIVAL
            Vec2 base = team.getBasePosition();
            victim.setPosition("minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
            victim.setGameMode("SURVIVAL");
            adapter.teleportPlayer(victimId, "minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
            adapter.setPlayerGameMode(victimId, "SURVIVAL");
            adapter.broadcastMessage("§e" + victim.getName() + " died and respawned at team base.");
        } else {
            // Step 7: Elimination (convert to SPECTATOR)
            victim.setEliminated(true);
            victim.setGameMode("SPECTATOR");
            adapter.setPlayerGameMode(victimId, "SPECTATOR");
            adapter.broadcastMessage("§4" + victim.getName() + " died with no bed alive and was ELIMINATED!");

            // Step 8: Check team elimination
            if (!team.hasLivingPlayers()) {
                team.setEliminated(true);
                adapter.broadcastTitle("§4TEAM ELIMINATED", "§c" + team.getId() + " has been eliminated!", 10, 60, 20);
                adapter.broadcastMessage("§4[Elimination] Team " + team.getId() + " has been eliminated from the match!");

                // Check victory condition
                checkVictory();
            }
        }
    }

    private void checkVictory() {
        List<TeamState> remainingTeams = new ArrayList<>();
        for (TeamState t : teams.values()) {
            if (!t.isEliminated()) {
                remainingTeams.add(t);
            }
        }

        if (remainingTeams.size() == 1) {
            TeamState winner = remainingTeams.get(0);
            phase = GamePhase.FINISHED;
            winningTeamId = winner.getId();
            adapter.broadcastTitle("§6§lVICTORY!", "§eTeam " + winner.getId() + " has won the Fur Games!", 20, 100, 30);
            adapter.broadcastMessage("§6[Victory] Match Finished! Winner: " + winner.getId());
            adapter.playSound("ui.toast.challenge_complete", 1.0f, 1.0f);
        }
    }

    // Step 9: Match finish & Lobby return
    public void returnAllToLobby() {
        phase = GamePhase.WAITING;
        remainingPrepTicks = 54000;
        winningTeamId = null;

        // Teleport all participants to Lobby World
        for (SimulatedPlayer player : playersById.values()) {
            player.setPosition("furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            player.setGameMode("ADVENTURE");
            player.setEliminated(false);
            adapter.teleportPlayer(player.getId(), "furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            adapter.setPlayerGameMode(player.getId(), "ADVENTURE");
        }

        // Guarantee zero orphaned BlockDisplay barrier entities
        adapter.removeAllBarriers();

        // Reset all teams and beds
        for (TeamState team : teams.values()) {
            team.setBedAlive(true);
            team.setEliminated(false);
        }

        adapter.broadcastMessage("§a[FurGame] Match concluded. All participants returned to Lobby.");
    }

    // Disconnect & Reconnect Handling
    public void handlePlayerDisconnect(UUID playerId) {
        SimulatedPlayer player = playersById.get(playerId);
        if (player != null) {
            player.setConnected(false);
        }
    }

    public void handlePlayerReconnect(UUID playerId) {
        SimulatedPlayer player = playersById.get(playerId);
        if (player == null) return;
        player.setConnected(true);

        if (phase == GamePhase.PREPARATION) {
            // Reconnect in PREPARATION: return to team base in SURVIVAL
            TeamState team = teams.get(player.getTeamId());
            if (team != null) {
                Vec2 base = team.getBasePosition();
                player.setPosition("minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                player.setGameMode("SURVIVAL");
                adapter.teleportPlayer(playerId, "minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                adapter.setPlayerGameMode(playerId, "SURVIVAL");
            }
        } else if (phase == GamePhase.WAR) {
            // Reconnect in WAR
            TeamState team = teams.get(player.getTeamId());
            if (team != null && !team.isEliminated() && !player.isEliminated()) {
                // Team is alive, player continues playing
                Vec2 base = team.getBasePosition();
                player.setPosition("minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                player.setGameMode("SURVIVAL");
                adapter.teleportPlayer(playerId, "minecraft:overworld", base.x(), 64.0, base.z(), 0.0f, 0.0f);
                adapter.setPlayerGameMode(playerId, "SURVIVAL");
            } else {
                // Team eliminated while offline -> Spectator
                player.setEliminated(true);
                player.setGameMode("SPECTATOR");
                adapter.setPlayerGameMode(playerId, "SPECTATOR");
            }
        } else if (phase == GamePhase.FINISHED || phase == GamePhase.WAITING) {
            // Reconnect in lobby
            player.setPosition("furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            player.setGameMode("ADVENTURE");
            adapter.teleportPlayer(playerId, "furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            adapter.setPlayerGameMode(playerId, "ADVENTURE");
        }
    }

    public void handleLateJoin(UUID playerId, String name) {
        SimulatedPlayer player = new SimulatedPlayer(playerId, name);
        playersById.put(playerId, player);
        if (phase == GamePhase.WAITING) {
            player.setGameMode("ADVENTURE");
            player.setPosition("furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            adapter.teleportPlayer(playerId, "furgame:lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f);
            adapter.setPlayerGameMode(playerId, "ADVENTURE");
        } else {
            // Late join during active match -> SPECTATOR
            player.setEliminated(true);
            player.setGameMode("SPECTATOR");
            player.setPosition("minecraft:overworld", 0.0, 100.0, 0.0, 0.0f, 0.0f);
            adapter.teleportPlayer(playerId, "minecraft:overworld", 0.0, 100.0, 0.0, 0.0f, 0.0f);
            adapter.setPlayerGameMode(playerId, "SPECTATOR");
        }
    }
}
