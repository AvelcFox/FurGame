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
 * Tier 4 Scenario 6: Consecutive Matches Lifecycle Teardown, Reset & Idempotency.
 * Tests that back-to-back matches execute cleanly without state corruption or resource leaks.
 */
public class ScenarioBackToBackMatchTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);
    }

    private void runFullMatch(String winnerTeamId) {
        // Step 1: Add 32 players
        for (int t = 1; t <= 8; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("b2b_" + t + "_" + p).getBytes());
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "B2B_P_" + t + "_" + p));
            }
        }
        assertEquals(GamePhase.WAITING, runner.getPhase());

        // Step 2 & 3: Start match
        runner.executeCommand("/teamgame start", true);
        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        assertEquals(40, adapter.getActiveBarriersCount());

        // Step 4 & 5: Transition to WAR
        runner.fastForwardTicks(54000);
        assertEquals(GamePhase.WAR, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount());

        // Step 6, 7, 8: Eliminate all teams except the designated winner
        UUID attackerId = runner.getTeam(winnerTeamId).getMembers().get(0).getId();
        for (int t = 1; t <= 8; t++) {
            String teamId = "team_" + t;
            if (teamId.equals(winnerTeamId)) continue;

            runner.destroyBed(teamId, attackerId);
            for (SimulatedPlayer member : runner.getTeam(teamId).getMembers()) {
                runner.handlePlayerDeath(member.getId());
            }
        }

        assertEquals(GamePhase.FINISHED, runner.getPhase());
        assertEquals(winnerTeamId, runner.getWinningTeamId());

        // Step 9: Return to lobby
        runner.returnAllToLobby();
        assertEquals(GamePhase.WAITING, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount());
    }

    @Test
    @DisplayName("Consecutive Back-to-Back Matches Execute Cleanly With Zero Resource Leaks")
    void testBackToBackMatchExecution() {
        // Run First Complete Match (Team 1 wins)
        runFullMatch("team_1");

        // Verify post-match state
        assertEquals(GamePhase.WAITING, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be zero after Match 1");
        for (int t = 1; t <= 8; t++) {
            assertTrue(runner.getTeam("team_" + t).isBedAlive(), "Team " + t + " bed must be reset");
            assertFalse(runner.getTeam("team_" + t).isEliminated(), "Team " + t + " must not be eliminated");
        }

        adapter.clearRecordings();

        // Run Second Complete Match (Team 4 wins)
        runFullMatch("team_4");

        // Verify post-match state after Match 2
        assertEquals(GamePhase.WAITING, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be zero after Match 2");
        for (int t = 1; t <= 8; t++) {
            assertTrue(runner.getTeam("team_" + t).isBedAlive(), "Team " + t + " bed must be reset");
            assertFalse(runner.getTeam("team_" + t).isEliminated(), "Team " + t + " must not be eliminated");
        }
    }
}
