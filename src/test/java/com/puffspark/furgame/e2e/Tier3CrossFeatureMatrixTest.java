package com.puffspark.furgame.e2e;

import com.puffspark.furgame.test.HeadlessGameSimulationRunner;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.GamePhase;
import com.puffspark.furgame.test.RecordingTestServerAdapter;
import com.puffspark.furgame.test.SimulatedPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 3: Cross-Feature Combination Matrix Tests.
 * Evaluates pairwise feature interactions and edge condition cascades across game systems.
 */
public class Tier3CrossFeatureMatrixTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);

        for (int t = 1; t <= 8; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("c3_p_" + t + "_" + p).getBytes());
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "Matrix_P_" + t + "_" + p));
            }
        }
    }

    @Test
    @DisplayName("Cross-Feature: Bed Break + Disconnect Collision")
    void testBedBreakWhilePlayerDisconnected() {
        runner.startGame();
        runner.fastForwardTicks(54000); // WAR

        SimulatedPlayer victim = runner.getTeam("team_5").getMembers().get(0);
        UUID victimId = victim.getId();

        // Victim disconnects
        runner.handlePlayerDisconnect(victimId);

        // Bed destroyed while victim is disconnected
        UUID attacker = runner.getTeam("team_1").getMembers().get(0).getId();
        runner.destroyBed("team_5", attacker);

        // Victim reconnects
        runner.handlePlayerReconnect(victimId);
        assertTrue(victim.isConnected());
        assertFalse(victim.isEliminated(), "Victim should not be eliminated simply by reconnecting");
        assertEquals("SURVIVAL", victim.getGameMode());

        // Now victim dies: should be eliminated because bed was broken
        runner.handlePlayerDeath(victimId);
        assertTrue(victim.isEliminated());
        assertEquals("SPECTATOR", victim.getGameMode());
    }

    @Test
    @DisplayName("Cross-Feature: Boundary Violation Followed Immediately by WAR Transition")
    void testBoundarySnapBackBeforeWarTransition() {
        runner.startGame();
        assertEquals(GamePhase.PREPARATION, runner.getPhase());

        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0);
        // Illegal movement across boundary
        runner.simulateMovement(player.getId(), 0.0, 150.0); // Outside sector 0

        // Clamped back inside
        assertTrue(runner.isInsideSector(player.getX(), player.getZ(), 0));

        // Advance timer to trigger WAR
        runner.fastForwardTicks(54000);
        assertEquals(GamePhase.WAR, runner.getPhase());

        // Player now retries the same movement across boundary: allowed in WAR!
        boolean success = runner.simulateMovement(player.getId(), 0.0, 150.0);
        assertTrue(success, "Same cross-sector movement must now succeed in WAR");
    }

    @Test
    @DisplayName("Cross-Feature: Administrative /teamgame stop Mid-War")
    void testAdminStopDuringWar() {
        runner.startGame();
        runner.fastForwardTicks(54000);
        assertEquals(GamePhase.WAR, runner.getPhase());

        // Break 2 beds
        UUID attacker = runner.getTeam("team_1").getMembers().get(0).getId();
        runner.destroyBed("team_2", attacker);
        runner.destroyBed("team_3", attacker);

        // Admin forces match termination
        boolean stopped = runner.executeCommand("/teamgame stop", true);
        assertTrue(stopped);
        assertEquals(GamePhase.WAITING, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must remain zero");

        // Verify all beds are reset back to alive
        for (int t = 1; t <= 8; t++) {
            assertTrue(runner.getTeam("team_" + t).isBedAlive(), "All beds must be restored on stop");
        }
    }

    @Test
    @DisplayName("Cross-Feature: PvP Friendly Fire Disallowed During Multi-Team Battle")
    void testFriendlyFireBlockedDuringWar() {
        runner.startGame();
        runner.fastForwardTicks(54000); // WAR

        SimulatedPlayer t1p1 = runner.getTeam("team_1").getMembers().get(0);
        SimulatedPlayer t1p2 = runner.getTeam("team_1").getMembers().get(1);
        SimulatedPlayer t2p1 = runner.getTeam("team_2").getMembers().get(0);

        // Friendly fire blocked
        assertFalse(runner.canDamage(t1p1.getId(), t1p2.getId()), "Teammate damage must be false");

        // Enemy damage allowed
        assertTrue(runner.canDamage(t1p1.getId(), t2p1.getId()), "Enemy damage must be true");
    }

    @Test
    @DisplayName("Cross-Feature: Underfilled Start Attempt Followed by Roster Fix and Start")
    void testUnderfilledStartRecovery() {
        // Create fresh runner
        RecordingTestServerAdapter newAdapter = new RecordingTestServerAdapter();
        HeadlessGameSimulationRunner newRunner = new HeadlessGameSimulationRunner(newAdapter);

        // Only add 31 players (missing 1)
        for (int t = 1; t <= 7; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.randomUUID();
                newRunner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "P_" + t + "_" + p));
            }
        }
        for (int p = 1; p <= 3; p++) {
            UUID pid = UUID.randomUUID();
            newRunner.addPlayerToTeam("team_8", new SimulatedPlayer(pid, "P_8_" + p));
        }

        // Attempt start: fails
        assertFalse(newRunner.executeCommand("/teamgame start", true));
        assertEquals(GamePhase.WAITING, newRunner.getPhase());

        // Fix roster: add 32nd player
        newRunner.addPlayerToTeam("team_8", new SimulatedPlayer(UUID.randomUUID(), "P_8_4"));
        assertEquals(32, newRunner.getAllPlayers().size());

        // Retry start: succeeds!
        assertTrue(newRunner.executeCommand("/teamgame start", true));
        assertEquals(GamePhase.PREPARATION, newRunner.getPhase());
    }
}
