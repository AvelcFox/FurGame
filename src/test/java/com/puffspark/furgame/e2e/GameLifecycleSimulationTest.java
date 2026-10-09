package com.puffspark.furgame.e2e;

import com.puffspark.furgame.test.HeadlessGameSimulationRunner;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.GamePhase;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.StartValidationResult;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.TeamState;
import com.puffspark.furgame.test.RecordingTestServerAdapter;
import com.puffspark.furgame.test.RecordingTestServerAdapter.BarrierSegment;
import com.puffspark.furgame.test.RecordingTestServerAdapter.TeleportEvent;
import com.puffspark.furgame.test.SimulatedPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-End Headless Game Lifecycle Simulation Test Suite.
 * Authoritative verification of Acceptance Criteria Steps 1 through 9 from ORIGINAL_REQUEST.md.
 */
public class GameLifecycleSimulationTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;
    private final List<SimulatedPlayer> allPlayers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);
        allPlayers.clear();
    }

    private void populateLobbyWith32Players() {
        for (int t = 1; t <= 8; t++) {
            String teamId = "team_" + t;
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("player_" + t + "_" + p).getBytes());
                SimulatedPlayer player = new SimulatedPlayer(pid, "Player_" + t + "_" + p);
                allPlayers.add(player);
                boolean added = runner.addPlayerToTeam(teamId, player);
                assertTrue(added, "Failed to add player to " + teamId);
            }
        }
    }

    @Test
    @DisplayName("Comprehensive 9-Step Full Game Lifecycle Simulation")
    void testFullNineStepGameLifecycle() {
        // =========================================================================
        // Step 1: 8 teams created, 32 participants in Lobby
        // =========================================================================
        populateLobbyWith32Players();
        assertEquals(32, runner.getAllPlayers().size(), "Expected exactly 32 players registered");
        assertEquals(8, runner.getAllTeams().size(), "Expected 8 teams initialized");
        for (TeamState team : runner.getAllTeams().values()) {
            assertEquals(4, team.getMembers().size(), "Each team must have 4 players");
            assertTrue(team.isBedAlive(), "All beds must be alive in Lobby");
            assertFalse(team.isEliminated(), "No team should be eliminated in Lobby");
        }
        assertEquals(GamePhase.WAITING, runner.getPhase(), "Initial game state must be WAITING");

        // =========================================================================
        // Step 2: /teamgame start validation
        // =========================================================================
        StartValidationResult validation = runner.validateStart();
        assertTrue(validation.success(), "Start validation should succeed with 32 players");

        boolean startCommandSuccess = runner.executeCommand("/teamgame start", true);
        assertTrue(startCommandSuccess, "/teamgame start command should execute successfully");
        assertEquals(GamePhase.PREPARATION, runner.getPhase(), "Phase must transition to PREPARATION");

        // =========================================================================
        // Step 3: Teleportation of all 32 players to team base coordinates in Game World
        // =========================================================================
        List<TeleportEvent> initialTeleports = adapter.getTeleports();
        assertEquals(32, initialTeleports.size(), "All 32 players must be teleported upon start");
        for (TeleportEvent event : initialTeleports) {
            assertEquals("minecraft:overworld", event.worldKey(), "Destination must be overworld");
            assertEquals(64.0, event.y(), 0.01, "Spawn Y must be 64.0");
            double dist = Math.sqrt(event.x() * event.x() + event.z() * event.z());
            assertEquals(130.0, dist, 0.5, "Spawn distance must be R=130 blocks from center");
            assertEquals("SURVIVAL", adapter.getPlayerGameMode(event.playerId()), "GameMode must be SURVIVAL");
        }

        // =========================================================================
        // Step 4: PREPARATION activation: BlockDisplay visual barriers active, sector collision, PvP disabled
        // =========================================================================
        assertEquals(40, adapter.getActiveBarriersCount(), "Exactly 40 BlockDisplay barrier segments must be active");
        assertEquals(40, adapter.getTotalSpawnedBarriersCount(), "40 segments must have been spawned");

        // Verify sector boundary collision enforcement
        SimulatedPlayer t1p1 = runner.getTeam("team_1").getMembers().get(0);
        // Attempt to cross into Sector 2 (angle 90-135 deg: x=-49.7, z=120.1)
        boolean moveCrossSector = runner.simulateMovement(t1p1.getId(), -49.7, 120.1);
        assertFalse(moveCrossSector, "Crossing into enemy sector during PREPARATION must be blocked");
        // Verify snap-back into sector interior
        double snapX = t1p1.getX();
        double snapZ = t1p1.getZ();
        assertTrue(runner.isInsideSector(snapX, snapZ, 0), "Emergency snap-back must position player in Sector 0");

        // Verify PvP is disabled in PREPARATION
        SimulatedPlayer t2p1 = runner.getTeam("team_2").getMembers().get(0);
        assertFalse(runner.canDamage(t1p1.getId(), t2p1.getId()), "PvP between enemy players must be disabled in PREPARATION");
        assertFalse(runner.canDamage(t1p1.getId(), runner.getTeam("team_1").getMembers().get(1).getId()),
                "Friendly fire must be disabled");

        // =========================================================================
        // Step 5: WAR transition: BlockDisplay barriers despawned, PvP enabled, broadcast message
        // =========================================================================
        runner.fastForwardTicks(54000); // 45 minutes = 2700s = 54,000 ticks
        assertEquals(GamePhase.WAR, runner.getPhase(), "Phase must auto-transition to WAR");
        assertEquals(0, runner.getRemainingPrepTicks(), "Remaining prep ticks must be 0");
        assertEquals(0, adapter.getActiveBarriersCount(), "All BlockDisplay barriers must be despawned (zero leak)");

        // Verify movement boundary lifted in WAR
        boolean moveInWar = runner.simulateMovement(t1p1.getId(), -49.7, 120.1);
        assertTrue(moveInWar, "Movement across sectors must be permitted in WAR");

        // Verify PvP enabled in WAR between enemies
        assertTrue(runner.canDamage(t1p1.getId(), t2p1.getId()), "PvP between enemies must be enabled in WAR");
        assertFalse(runner.canDamage(t1p1.getId(), runner.getTeam("team_1").getMembers().get(1).getId()),
                "Friendly fire must remain disabled in WAR");

        // Verify broadcast announcement
        boolean warBroadcastFound = adapter.getBroadcastMessages().stream()
                .anyMatch(msg -> msg.contains("WAR Phase activated"));
        assertTrue(warBroadcastFound, "WAR phase broadcast message must be emitted");

        // =========================================================================
        // Step 6: Bed destruction simulation: BedManager marks bedAlive=false, living continue
        // =========================================================================
        boolean bedDestroyed = runner.destroyBed("team_2", t1p1.getId());
        assertTrue(bedDestroyed, "Bed destruction must succeed");
        assertFalse(runner.getTeam("team_2").isBedAlive(), "Team 2 bed must be marked bedAlive=false");
        assertTrue(runner.getTeam("team_2").hasLivingPlayers(), "Team 2 living players must remain active");
        assertFalse(runner.getTeam("team_2").isEliminated(), "Team 2 must not be eliminated immediately on bed break");

        // =========================================================================
        // Step 7: Player death simulation: Death without bed eliminates player -> SPECTATOR
        // =========================================================================
        UUID victimId = t2p1.getId();
        runner.handlePlayerDeath(victimId);
        assertTrue(t2p1.isEliminated(), "Player dying without active bed must be marked eliminated");
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(victimId), "Eliminated player must convert to SPECTATOR");
        assertTrue(runner.getTeam("team_2").hasLivingPlayers(), "Team 2 still has 3 living players");
        assertFalse(runner.getTeam("team_2").isEliminated(), "Team 2 is not yet eliminated");

        // =========================================================================
        // Step 8: Elimination of 7 teams: eliminated=true, remaining 1 team declared winner
        // =========================================================================
        // Eliminate remaining 3 players of Team 2
        for (int p = 1; p < 4; p++) {
            SimulatedPlayer teammate = runner.getTeam("team_2").getMembers().get(p);
            runner.handlePlayerDeath(teammate.getId());
        }
        assertTrue(runner.getTeam("team_2").isEliminated(), "Team 2 must be marked eliminated when all 4 players fall");
        assertEquals(GamePhase.WAR, runner.getPhase(), "Match should continue since 7 teams remain");

        // Eliminate teams 3 through 8
        for (int t = 3; t <= 8; t++) {
            String teamId = "team_" + t;
            runner.destroyBed(teamId, t1p1.getId());
            assertFalse(runner.getTeam(teamId).isBedAlive(), "Bed of " + teamId + " destroyed");
            for (SimulatedPlayer member : runner.getTeam(teamId).getMembers()) {
                runner.handlePlayerDeath(member.getId());
            }
            assertTrue(runner.getTeam(teamId).isEliminated(), "Team " + teamId + " must be eliminated");
        }

        // Verify remaining 1 team is declared winner
        assertEquals(GamePhase.FINISHED, runner.getPhase(), "Phase must transition to FINISHED upon 7 team eliminations");
        assertEquals("team_1", runner.getWinningTeamId(), "Team 1 must be declared winner");

        // =========================================================================
        // Step 9: Match finish: all participants returned to Lobby World, full runtime reset
        // =========================================================================
        runner.returnAllToLobby();
        assertEquals(GamePhase.WAITING, runner.getPhase(), "Phase must reset to WAITING for subsequent match");
        assertEquals(0, adapter.getActiveBarriersCount(), "Active barrier count must be 0 after match finish");

        for (SimulatedPlayer player : runner.getAllPlayers()) {
            assertEquals("furgame:lobby", player.getWorldKey(), "All players must be returned to Lobby World");
            assertEquals("ADVENTURE", player.getGameMode(), "All players must be in ADVENTURE mode in Lobby");
            assertFalse(player.isEliminated(), "Player elimination status must reset");
        }

        for (TeamState team : runner.getAllTeams().values()) {
            assertTrue(team.isBedAlive(), "Team beds must be restored");
            assertFalse(team.isEliminated(), "Team elimination status must reset");
        }

        // Final audit: zero orphaned BlockDisplay barrier entities
        assertEquals(0, adapter.getActiveBarriersCount(), "Verification of zero orphaned BlockDisplay barrier entities passed");
    }

    @Test
    @DisplayName("Step 1: 8 teams created, 32 participants in Lobby")
    void testStep1_LobbyTeamsAndRosterSetup() {
        populateLobbyWith32Players();
        assertEquals(8, runner.getAllTeams().size(), "8 teams must exist");
        assertEquals(32, runner.getAllPlayers().size(), "32 participants must be registered");
        for (int t = 1; t <= 8; t++) {
            TeamState team = runner.getTeam("team_" + t);
            assertNotNull(team, "team_" + t + " must exist");
            assertEquals(4, team.getMembers().size(), "Team must contain 4 players");
            assertTrue(team.isBedAlive(), "Team bed must be initially alive");
            assertFalse(team.isEliminated(), "Team must not be eliminated");
        }
    }

    @Test
    @DisplayName("Step 2: /teamgame start validation with underfilled teams rejection")
    void testStep2_TeamGameStartValidation_UnderfilledTeamsRejected() {
        // Only add 30 players (underfilled)
        for (int t = 1; t <= 7; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.randomUUID();
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "P_" + t + "_" + p));
            }
        }
        // Team 8 only has 2 players
        runner.addPlayerToTeam("team_8", new SimulatedPlayer(UUID.randomUUID(), "P_8_1"));
        runner.addPlayerToTeam("team_8", new SimulatedPlayer(UUID.randomUUID(), "P_8_2"));

        StartValidationResult result = runner.validateStart();
        assertFalse(result.success(), "Start validation must reject underfilled teams");
        assertTrue(result.message().contains("Team team_8 has 2 players (expected 4)"),
                "Validation message should pinpoint underfilled team");

        boolean executed = runner.executeCommand("/teamgame start", true);
        assertFalse(executed, "Command execution must be refused when validation fails");
        assertEquals(GamePhase.WAITING, runner.getPhase(), "Phase must remain WAITING");
    }

    @Test
    @DisplayName("Step 2: /teamgame start validation with non-op user rejection")
    void testStep2_TeamGameStartValidation_NonOpRejected() {
        populateLobbyWith32Players();
        boolean executed = runner.executeCommand("/teamgame start", false); // non-op
        assertFalse(executed, "Command execution must fail for non-op player");
        assertEquals(GamePhase.WAITING, runner.getPhase(), "Phase must remain WAITING");
    }

    @Test
    @DisplayName("Step 3: Teleportation of all 32 players to team base coordinates in Game World")
    void testStep3_TeleportAllPlayersToBases() {
        populateLobbyWith32Players();
        runner.startGame();

        List<TeleportEvent> teleports = adapter.getTeleports();
        assertEquals(32, teleports.size(), "Expected 32 teleport events on start");

        for (int t = 1; t <= 8; t++) {
            TeamState team = runner.getTeam("team_" + t);
            double expectedAngleDeg = (t - 1) * 45.0 + 22.5;
            double rad = Math.toRadians(expectedAngleDeg);
            double expectedX = 130.0 * Math.cos(rad);
            double expectedZ = 130.0 * Math.sin(rad);

            for (SimulatedPlayer p : team.getMembers()) {
                List<TeleportEvent> pTeleports = adapter.getTeleportsForPlayer(p.getId());
                assertEquals(1, pTeleports.size(), "Player must be teleported exactly once");
                TeleportEvent te = pTeleports.get(0);
                assertEquals("minecraft:overworld", te.worldKey());
                assertEquals(expectedX, te.x(), 0.1, "X coord should match team base bisector");
                assertEquals(expectedZ, te.z(), 0.1, "Z coord should match team base bisector");
            }
        }
    }

    @Test
    @DisplayName("Step 4: PREPARATION activation: BlockDisplay visual barriers, collision enforcement, PvP disabled")
    void testStep4_PreparationBarriersAndPvpDisabled() {
        populateLobbyWith32Players();
        runner.startGame();

        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        assertEquals(40, adapter.getActiveBarriersCount(), "Exactly 40 barrier segments must be active");

        // Verify barrier segment distribution: 8 rays x 5 segments
        List<BarrierSegment> barriers = adapter.getActiveBarriers();
        Map<Integer, Integer> rayCounts = new HashMap<>();
        for (BarrierSegment b : barriers) {
            int rayIndex = (int) Math.round(b.yaw() / 45.0) % 8;
            rayCounts.put(rayIndex, rayCounts.getOrDefault(rayIndex, 0) + 1);
        }
        assertEquals(8, rayCounts.size(), "All 8 radial dividing rays must have barrier segments");
        for (int count : rayCounts.values()) {
            assertEquals(5, count, "Each radial ray must have exactly 5 segments");
        }

        // Verify PvP disabled between different teams
        UUID p1 = runner.getTeam("team_1").getMembers().get(0).getId();
        UUID p2 = runner.getTeam("team_2").getMembers().get(0).getId();
        assertFalse(runner.canDamage(p1, p2), "Damage between enemies must be prohibited in PREPARATION");
    }

    @Test
    @DisplayName("Step 5: WAR transition: BlockDisplay barriers despawned, PvP enabled, broadcast message")
    void testStep5_WarTransitionAndBarriersDespawned() {
        populateLobbyWith32Players();
        runner.startGame();
        assertEquals(40, adapter.getActiveBarriersCount());

        runner.fastForwardTicks(54000); // 2700 seconds
        assertEquals(GamePhase.WAR, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount(), "All barriers must be despawned in WAR");

        UUID p1 = runner.getTeam("team_1").getMembers().get(0).getId();
        UUID p2 = runner.getTeam("team_2").getMembers().get(0).getId();
        assertTrue(runner.canDamage(p1, p2), "Damage between enemies must be enabled in WAR");
    }

    @Test
    @DisplayName("Step 6: Bed destruction simulation: BedManager marks bedAlive=false, alive players continue")
    void testStep6_BedDestructionSemantics() {
        populateLobbyWith32Players();
        runner.startGame();
        runner.fastForwardTicks(54000);

        UUID breakerId = runner.getTeam("team_1").getMembers().get(0).getId();
        boolean destroyed = runner.destroyBed("team_3", breakerId);
        assertTrue(destroyed, "Bed destruction call must succeed");
        assertFalse(runner.getTeam("team_3").isBedAlive(), "Bed must be dead");

        // Alive players of team 3 still alive and can fight
        for (SimulatedPlayer p : runner.getTeam("team_3").getMembers()) {
            assertFalse(p.isEliminated(), "Living players of team 3 must remain alive after bed break");
            assertEquals("SURVIVAL", p.getGameMode());
        }
        assertFalse(runner.getTeam("team_3").isEliminated(), "Team 3 must not be eliminated while members are alive");
    }

    @Test
    @DisplayName("Step 7: Player death simulation: Death without bed eliminates player and converts to SPECTATOR")
    void testStep7_PlayerDeathWithoutBedElimination() {
        populateLobbyWith32Players();
        runner.startGame();
        runner.fastForwardTicks(54000);

        // Case A: Player dies while bed is alive -> respawns in SURVIVAL
        SimulatedPlayer p1 = runner.getTeam("team_4").getMembers().get(0);
        runner.handlePlayerDeath(p1.getId());
        assertFalse(p1.isEliminated(), "Player with alive bed must not be eliminated");
        assertEquals("SURVIVAL", adapter.getPlayerGameMode(p1.getId()), "Player must respawn in SURVIVAL");

        // Case B: Bed is destroyed, player dies -> eliminated to SPECTATOR
        runner.destroyBed("team_4", runner.getTeam("team_1").getMembers().get(0).getId());
        runner.handlePlayerDeath(p1.getId());
        assertTrue(p1.isEliminated(), "Player dying without bed must be eliminated");
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(p1.getId()), "Player must convert to SPECTATOR");
    }

    @Test
    @DisplayName("Step 8: Elimination of 7 teams: eliminated=true, remaining 1 team declared winner")
    void testStep8_SevenTeamsEliminatedOneWinner() {
        populateLobbyWith32Players();
        runner.startGame();
        runner.fastForwardTicks(54000);

        UUID killerId = runner.getTeam("team_1").getMembers().get(0).getId();

        // Eliminate teams 2 through 8
        for (int t = 2; t <= 8; t++) {
            String teamId = "team_" + t;
            runner.destroyBed(teamId, killerId);
            for (SimulatedPlayer p : runner.getTeam(teamId).getMembers()) {
                runner.handlePlayerDeath(p.getId());
            }
            assertTrue(runner.getTeam(teamId).isEliminated(), "Team " + teamId + " must be eliminated");
        }

        assertEquals(GamePhase.FINISHED, runner.getPhase(), "Game must reach FINISHED state");
        assertEquals("team_1", runner.getWinningTeamId(), "Team 1 must be winner");
        assertFalse(runner.getTeam("team_1").isEliminated(), "Team 1 must not be eliminated");
    }

    @Test
    @DisplayName("Step 9: Match finish: all participants returned to Lobby World, full runtime reset")
    void testStep9_MatchFinishTeardownAndLobbyReturn() {
        populateLobbyWith32Players();
        runner.startGame();
        runner.fastForwardTicks(54000);

        // Eliminate all opponents
        UUID killerId = runner.getTeam("team_1").getMembers().get(0).getId();
        for (int t = 2; t <= 8; t++) {
            String teamId = "team_" + t;
            runner.destroyBed(teamId, killerId);
            for (SimulatedPlayer p : runner.getTeam(teamId).getMembers()) {
                runner.handlePlayerDeath(p.getId());
            }
        }
        assertEquals(GamePhase.FINISHED, runner.getPhase());

        runner.returnAllToLobby();
        assertEquals(GamePhase.WAITING, runner.getPhase(), "Phase must reset to WAITING");
        for (SimulatedPlayer p : runner.getAllPlayers()) {
            assertEquals("furgame:lobby", p.getWorldKey(), "Player world must be lobby");
            assertEquals("ADVENTURE", p.getGameMode(), "Player mode must be ADVENTURE in lobby");
            assertFalse(p.isEliminated(), "Elimination flag must reset");
        }
        for (TeamState team : runner.getAllTeams().values()) {
            assertTrue(team.isBedAlive(), "Beds must reset to alive");
            assertFalse(team.isEliminated(), "Teams must reset to not eliminated");
        }
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be zero");
    }

    @Test
    @DisplayName("Zero Orphaned BlockDisplay Barriers Audit Across Full Match")
    void testZeroOrphanedBarriersAudit() {
        // Initial WAITING: 0 barriers
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be 0 in WAITING");

        populateLobbyWith32Players();
        runner.startGame();
        // PREPARATION: 40 barriers
        assertEquals(40, adapter.getActiveBarriersCount(), "Barriers must be 40 in PREPARATION");

        runner.fastForwardTicks(54000);
        // WAR: 0 barriers
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be 0 in WAR");

        runner.stopGame();
        // Return to Lobby: 0 barriers
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be 0 in Lobby");
    }
}
