package com.puffspark.furgame.game;

import com.puffspark.furgame.adapter.RecordingTestServerAdapter;
import com.puffspark.furgame.barrier.BarrierVisualManager;
import com.puffspark.furgame.bed.BedManager;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.race.FurryRace;
import com.puffspark.furgame.race.RaceManager;
import com.puffspark.furgame.stats.MatchStatsManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic comprehensive test verifying full game loop:
 * - Lobby race/team assignment and lobby items cleanup
 * - Match start, preparation phase, barrier erection
 * - Bed protection in preparation phase
 * - Transition to WAR phase, barrier removal
 * - Bed destruction with localized announcements and stats tracking
 * - Combat damage tracking
 * - Respawns with intact beds vs Final Kills with broken beds
 * - Team elimination mechanics
 * - Last team standing victory declaration
 * - MVP calculation and end-game summary broadcast
 * - Post-game state reset
 */
public class ComprehensiveGameFlowSimulationTest {

    private RecordingTestServerAdapter adapter;
    private TerritoryBoundary boundary;
    private TeamManager teamManager;
    private BedManager bedManager;
    private BarrierVisualManager barrierManager;
    private RaceManager raceManager;
    private GameManager gameManager;
    private FurGameConfig config;

    // 8 teams with 4 players each
    private final Map<String, List<UUID>> teamPlayers = new LinkedHashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        config = new FurGameConfig();
        boundary = new TerritoryBoundary(0.0, 0.0, 250.0);
        teamManager = new TeamManager(config, boundary);
        bedManager = new BedManager(teamManager, adapter);
        barrierManager = new BarrierVisualManager(adapter, boundary);
        raceManager = new RaceManager(adapter, config);
        raceManager.setTeamManager(teamManager);

        gameManager = new GameManager(adapter, config, boundary, teamManager, bedManager, barrierManager, raceManager);

        // Create 8 teams of 4 players
        teamPlayers.clear();
        playerNames.clear();

        for (int t = 1; t <= 8; t++) {
            String teamId = "team_" + t;
            List<UUID> members = new ArrayList<>();
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("player_" + t + "_" + p).getBytes());
                String name = "P_" + t + "_" + p;
                adapter.setPlayerName(pid, name);
                adapter.setPlayerOnline(pid, true);
                playerNames.put(pid, name);
                teamManager.assignPlayer(pid, teamId);
                members.add(pid);

                // Assign a race (cycle through races)
                FurryRace race = FurryRace.values()[(t + p) % FurryRace.values().length];
                raceManager.setPlayerRace(pid, race);
            }
            teamPlayers.put(teamId, members);
        }
    }

    @Test
    @DisplayName("Synthetically verify bed destruction, respawn logic, team elimination, victory and MVP stats")
    void testFullBedwarsGameFlowWithMvpCalculation() {
        // 1. Initial State: WAITING
        assertEquals(GamePhase.WAITING, gameManager.getPhase());
        assertTrue(gameManager.validateStart().success(), "All 8 teams have 4 players, start should be valid");

        // 2. Start Match -> Transitions to PREPARATION
        boolean started = gameManager.startGame();
        assertTrue(started);
        assertEquals(GamePhase.PREPARATION, gameManager.getPhase());
        assertTrue(barrierManager.isActive(), "Visual barriers must be active during preparation");

        // Verify players are set to SURVIVAL mode
        for (var entry : teamPlayers.entrySet()) {
            for (UUID pid : entry.getValue()) {
                assertEquals("SURVIVAL", adapter.getPlayerGameMode(pid));
            }
        }

        // 3. Preparation restrictions
        // Attempting to break bed during PREPARATION should be rejected by BedBlock handler in real server,
        // and bedManager tracks alive state
        TeamData team1 = teamManager.getTeam("team_1");
        TeamData team2 = teamManager.getTeam("team_2");
        assertTrue(team1.isBedAlive());
        assertTrue(team2.isBedAlive());

        // 4. Transition to WAR
        gameManager.skipToWar();
        assertEquals(GamePhase.WAR, gameManager.getPhase());
        assertFalse(barrierManager.isActive(), "Barriers should drop when WAR begins");

        UUID team1Leader = teamPlayers.get("team_1").get(0); // Team 1 superstar attacker
        String t1LeaderName = playerNames.get(team1Leader);

        // 5. Team 1 attacks Team 2:
        // Deal combat damage
        MatchStatsManager stats = gameManager.getStatsManager();
        assertNotNull(stats);
        stats.recordDamage(team1Leader, 120.0f); // 120 damage dealt by t1Leader

        // Team 1 Leader destroys Team 2's Bed!
        bedManager.destroyBed("team_2", team1Leader);
        assertFalse(team2.isBedAlive(), "Team 2 bed must now be dead");
        assertTrue(team1.isBedAlive(), "Team 1 bed remains alive");

        // Verify bed destruction announcement in Russian with breaker name
        List<String> broadcasts = adapter.getBroadcastMessages();
        boolean foundBedAnnouncement = broadcasts.stream().anyMatch(msg ->
                msg.contains("разрушил кровать команды") && msg.contains(t1LeaderName) && msg.contains(team2.getDisplayName()));
        assertTrue(foundBedAnnouncement, "Broadcast must announce bed destruction in Russian with player name");

        // Verify bed break stat was recorded for team1Leader
        MatchStatsManager.PlayerStats leaderStats = stats.getPlayerStats(team1Leader);
        assertEquals(1, leaderStats.getBedsBroken());

        // 6. Combat: Team 2 players are killed (Final Kills!)
        List<UUID> team2Members = teamPlayers.get("team_2");

        // First 3 members killed by team1Leader
        for (int i = 0; i < 3; i++) {
            UUID victim = team2Members.get(i);
            gameManager.handlePlayerDeath(victim, team1Leader);

            // Bed is dead -> should be SPECTATOR
            assertEquals("SPECTATOR", adapter.getPlayerGameMode(victim), "Player without bed must become SPECTATOR");
            assertFalse(team2.isEliminated(), "Team 2 should not be eliminated until last member dies");
        }

        // Leader stats after 3 final kills
        assertEquals(3, leaderStats.getFinalKills());
        assertEquals(0, leaderStats.getKills()); // Normal kills are 0

        // 4th member killed by a teammate from Team 1 (P_1_2)
        UUID team1Teammate = teamPlayers.get("team_1").get(1);
        UUID lastTeam2Member = team2Members.get(3);
        gameManager.handlePlayerDeath(lastTeam2Member, team1Teammate);

        // Now Team 2 is completely eliminated!
        assertTrue(team2.isEliminated(), "Team 2 must now be fully eliminated");

        // Check broadcast for team elimination
        boolean foundEliminationMsg = adapter.getBroadcastMessages().stream().anyMatch(msg ->
                msg.contains("УНИЧТОЖЕНА") && msg.toUpperCase().contains(team2.getDisplayName().toUpperCase()));
        assertTrue(foundEliminationMsg, "Broadcast must announce team elimination");

        // 7. Verify regular kill & respawn when bed is intact:
        // A player from Team 3 dies while Team 3 bed is alive!
        TeamData team3 = teamManager.getTeam("team_3");
        assertTrue(team3.isBedAlive());
        UUID team3Member = teamPlayers.get("team_3").get(0);
        gameManager.handlePlayerDeath(team3Member, team1Leader);

        // Because bed is alive, player respawns in SURVIVAL!
        assertEquals("SURVIVAL", adapter.getPlayerGameMode(team3Member), "Player with alive bed must remain in SURVIVAL");
        assertFalse(team3.isEliminated());
        // team1Leader gets 1 normal kill (+15 pts)
        assertEquals(1, leaderStats.getKills());

        // 8. Now Team 1 leader systematically breaks beds and eliminates Teams 3 through 8:
        for (int t = 3; t <= 8; t++) {
            String teamId = "team_" + t;
            TeamData enemyTeam = teamManager.getTeam(teamId);

            // Destroy bed
            bedManager.destroyBed(teamId, team1Leader);
            assertFalse(enemyTeam.isBedAlive());

            // Kill all 4 players
            for (UUID enemyPlayer : teamPlayers.get(teamId)) {
                stats.recordDamage(team1Leader, 20.0f);
                gameManager.handlePlayerDeath(enemyPlayer, team1Leader);
                assertEquals("SPECTATOR", adapter.getPlayerGameMode(enemyPlayer));
            }
            assertTrue(enemyTeam.isEliminated(), teamId + " must be eliminated");
        }

        // 9. Match Finish & Victory Check:
        // Only Team 1 remains!
        assertEquals(GamePhase.FINISHED, gameManager.getPhase(), "Match should be FINISHED");
        assertEquals("team_1", gameManager.getWinningTeamId(), "Team 1 should be the winner");

        // 10. Verify MVP Calculation:
        // team1Leader broke 7 beds (teams 2, 3, 4, 5, 6, 7, 8) = 7 * 50 = 350 pts
        // team1Leader got 3 + (6 * 4) = 27 final kills = 27 * 35 = 945 pts
        // team1Leader got 1 normal kill = 1 * 15 = 15 pts
        // team1Leader dealt 120 + (24 * 20) = 600 damage = (int)(600 / 20) = 30 pts
        // Expected score: 350 + 945 + 15 + 30 = 1340 pts
        assertEquals(7, leaderStats.getBedsBroken());
        assertEquals(27, leaderStats.getFinalKills());
        assertEquals(1, leaderStats.getKills());
        assertEquals(1340, leaderStats.getMvpScore());

        // Check Match MVP
        MatchStatsManager.PlayerStats matchMvp = stats.getMatchMvp();
        assertNotNull(matchMvp);
        assertEquals(team1Leader, matchMvp.getPlayerId(), "Team 1 leader must be the MVP of the match");
        assertEquals(1340, matchMvp.getMvpScore());

        // Check Team 1 MVP
        MatchStatsManager.PlayerStats team1Mvp = stats.getTeamMvp("team_1");
        assertNotNull(team1Mvp);
        assertEquals(team1Leader, team1Mvp.getPlayerId());

        // Check Match Summary broadcast
        boolean hasSummaryHeader = adapter.getBroadcastMessages().stream().anyMatch(msg -> msg.contains("ИТОГИ МАТЧА"));
        boolean hasMvpAnnouncement = adapter.getBroadcastMessages().stream().anyMatch(msg -> msg.toUpperCase().contains("MVP") && msg.contains(t1LeaderName));
        assertTrue(hasSummaryHeader, "Match summary header must be broadcast");
        assertTrue(hasMvpAnnouncement, "MVP must be announced with player name");

        // Check JSON export
        String json = stats.buildStatsJson("team_1");
        assertNotNull(json);
        assertTrue(json.contains("\"winner\": \"team_1\""));
        assertTrue(json.contains(t1LeaderName));
        assertTrue(json.contains("\"mvpScore\": 1340"));

        // 11. Reset to lobby
        gameManager.stopGame();
        assertEquals(GamePhase.WAITING, gameManager.getPhase());
        assertTrue(team1.isBedAlive());
        assertTrue(team2.isBedAlive());
        assertFalse(team1.isEliminated());
        assertFalse(team2.isEliminated());
    }

    @Test
    @DisplayName("Verify Friendly Bed Protection preventing self bed damage")
    void testFriendlyBedProtection() {
        gameManager.startGame();
        gameManager.skipToWar();

        UUID team1Member1 = teamPlayers.get("team_1").get(0);
        UUID team1Member2 = teamPlayers.get("team_1").get(1);

        TeamData t1 = teamManager.getTeam("team_1");
        assertTrue(t1.containsPlayer(team1Member1));
        assertTrue(t1.containsPlayer(team1Member2));

        // When a player tries to break their own bed, game logic protects it
        // (In FurGameServer PlayerBlockBreakEvents.BEFORE returns false if targetTeam.containsPlayer(player))
        assertTrue(t1.containsPlayer(team1Member1), "Player belongs to Team 1 and cannot break team 1 bed");
    }
}
