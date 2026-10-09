package com.puffspark.furgame.e2e;

import com.puffspark.furgame.test.HeadlessGameSimulationRunner;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.GamePhase;
import com.puffspark.furgame.test.RecordingTestServerAdapter;
import com.puffspark.furgame.test.SimulatedPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 4 Scenario 2: Aggressive Bed Rush and Rapid Consecutive Team Eliminations.
 * Simulates high-tempo competitive gameplay where multiple beds are destroyed in rapid succession.
 */
public class ScenarioBedRushTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);

        // Populate 8 teams with 4 players each
        for (int t = 1; t <= 8; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("rush_p_" + t + "_" + p).getBytes());
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "Rusher_" + t + "_" + p));
            }
        }
        runner.startGame();
        runner.fastForwardTicks(54000); // Transition to WAR
    }

    @Test
    @DisplayName("Aggressive Quad-Bed Rush in First 60 Seconds of WAR")
    void testQuadBedRushAndConcurrentEliminations() {
        assertEquals(GamePhase.WAR, runner.getPhase());
        UUID attacker1 = runner.getTeam("team_1").getMembers().get(0).getId();
        UUID attacker2 = runner.getTeam("team_2").getMembers().get(0).getId();

        // Team 1 destroys Bed of Team 8, Team 7, and Team 6 in rapid succession
        assertTrue(runner.destroyBed("team_8", attacker1));
        assertTrue(runner.destroyBed("team_7", attacker1));
        assertTrue(runner.destroyBed("team_6", attacker1));

        // Team 2 destroys Bed of Team 5
        assertTrue(runner.destroyBed("team_5", attacker2));

        // Verify beds are marked dead
        assertFalse(runner.getTeam("team_8").isBedAlive());
        assertFalse(runner.getTeam("team_7").isBedAlive());
        assertFalse(runner.getTeam("team_6").isBedAlive());
        assertFalse(runner.getTeam("team_5").isBedAlive());

        // But teams 1, 2, 3, 4 still have alive beds
        assertTrue(runner.getTeam("team_1").isBedAlive());
        assertTrue(runner.getTeam("team_2").isBedAlive());
        assertTrue(runner.getTeam("team_3").isBedAlive());
        assertTrue(runner.getTeam("team_4").isBedAlive());

        // Simultaneous combat: team 8 wiped out
        for (SimulatedPlayer member : runner.getTeam("team_8").getMembers()) {
            runner.handlePlayerDeath(member.getId());
        }
        assertTrue(runner.getTeam("team_8").isEliminated());
        assertEquals(7, runner.getActiveTeamsCount(), "7 teams remain active");

        // Player from Team 1 dies in the process: should RESPAWN because Team 1 bed is alive
        SimulatedPlayer t1Defender = runner.getTeam("team_1").getMembers().get(1);
        runner.handlePlayerDeath(t1Defender.getId());
        assertFalse(t1Defender.isEliminated(), "Team 1 player should respawn because bed is intact");
        assertEquals("SURVIVAL", adapter.getPlayerGameMode(t1Defender.getId()));
    }

    @Test
    @DisplayName("Simultaneous Bed Break Between Rival Neighbors")
    void testMutualNeighborBedTrade() {
        assertEquals(GamePhase.WAR, runner.getPhase());
        UUID t1 = runner.getTeam("team_1").getMembers().get(0).getId();
        UUID t2 = runner.getTeam("team_2").getMembers().get(0).getId();

        // Mutual trade: Team 1 breaks Team 2's bed, Team 2 breaks Team 1's bed
        assertTrue(runner.destroyBed("team_2", t1));
        assertTrue(runner.destroyBed("team_1", t2));

        assertFalse(runner.getTeam("team_1").isBedAlive());
        assertFalse(runner.getTeam("team_2").isBedAlive());

        // Both teams now have zero respawns
        SimulatedPlayer p1 = runner.getTeam("team_1").getMembers().get(3);
        SimulatedPlayer p2 = runner.getTeam("team_2").getMembers().get(3);

        runner.handlePlayerDeath(p1.getId());
        runner.handlePlayerDeath(p2.getId());

        assertTrue(p1.isEliminated());
        assertTrue(p2.isEliminated());
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(p1.getId()));
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(p2.getId()));
    }
}
