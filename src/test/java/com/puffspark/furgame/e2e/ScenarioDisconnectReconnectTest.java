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
 * Tier 4 Scenario 3: Player Disconnect, Reconnect & Late-Join Lifecycle Under Real-World Conditions.
 * Tests edge cases where network drops occur during preparation, war, after team elimination, and post-game.
 */
public class ScenarioDisconnectReconnectTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);

        for (int t = 1; t <= 8; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("dc_p_" + t + "_" + p).getBytes());
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "DC_Player_" + t + "_" + p));
            }
        }
        runner.startGame();
    }

    @Test
    @DisplayName("Disconnect and Reconnect in PREPARATION Phase")
    void testDisconnectReconnectInPreparation() {
        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0);
        UUID pid = player.getId();

        // Disconnect
        runner.handlePlayerDisconnect(pid);
        assertFalse(player.isConnected());

        // Reconnect during PREPARATION
        runner.handlePlayerReconnect(pid);
        assertTrue(player.isConnected());
        assertEquals("minecraft:overworld", player.getWorldKey(), "Must be in game world");
        assertEquals("SURVIVAL", player.getGameMode(), "Must be in SURVIVAL mode");

        // Verify position at team 1 base
        double dist = Math.sqrt(player.getX() * player.getX() + player.getZ() * player.getZ());
        assertEquals(130.0, dist, 0.5, "Must be placed at team base R=130");
    }

    @Test
    @DisplayName("Disconnect in WAR with Bed Alive Reconnects in SURVIVAL")
    void testDisconnectInWarWithBedAlive() {
        runner.fastForwardTicks(54000); // Enter WAR
        assertEquals(GamePhase.WAR, runner.getPhase());

        SimulatedPlayer player = runner.getTeam("team_2").getMembers().get(0);
        UUID pid = player.getId();

        runner.handlePlayerDisconnect(pid);
        assertFalse(player.isConnected());

        // Bed is still alive
        assertTrue(runner.getTeam("team_2").isBedAlive());

        runner.handlePlayerReconnect(pid);
        assertTrue(player.isConnected());
        assertFalse(player.isEliminated());
        assertEquals("SURVIVAL", player.getGameMode());
    }

    @Test
    @DisplayName("Disconnect in WAR, Bed Broken But Player Alive Reconnects in SURVIVAL")
    void testDisconnectInWarWithBedDestroyedButPlayerAlive() {
        runner.fastForwardTicks(54000); // Enter WAR
        assertEquals(GamePhase.WAR, runner.getPhase());

        SimulatedPlayer player = runner.getTeam("team_3").getMembers().get(0);
        UUID pid = player.getId();

        // Player drops connection while alive
        runner.handlePlayerDisconnect(pid);

        // While offline, team bed is destroyed
        UUID enemyId = runner.getTeam("team_1").getMembers().get(0).getId();
        runner.destroyBed("team_3", enemyId);

        // Player reconnects: according to R5, if player was not yet eliminated, they return to the game in SURVIVAL
        runner.handlePlayerReconnect(pid);
        assertTrue(player.isConnected());
        assertFalse(player.isEliminated(), "Player was not eliminated while offline and should continue playing");
        assertEquals("SURVIVAL", player.getGameMode());
    }

    @Test
    @DisplayName("Disconnect in WAR After Elimination Reconnects in SPECTATOR")
    void testDisconnectInWarWhenPlayerWasEliminated() {
        runner.fastForwardTicks(54000); // Enter WAR
        assertEquals(GamePhase.WAR, runner.getPhase());

        SimulatedPlayer player = runner.getTeam("team_3").getMembers().get(0);
        UUID pid = player.getId();

        // Destroy bed and kill player -> player eliminated to SPECTATOR
        UUID enemyId = runner.getTeam("team_1").getMembers().get(0).getId();
        runner.destroyBed("team_3", enemyId);
        runner.handlePlayerDeath(pid);
        assertTrue(player.isEliminated());
        assertEquals("SPECTATOR", player.getGameMode());

        // Player disconnects
        runner.handlePlayerDisconnect(pid);
        assertFalse(player.isConnected());

        // Player reconnects -> must remain SPECTATOR
        runner.handlePlayerReconnect(pid);
        assertTrue(player.isConnected());
        assertTrue(player.isEliminated(), "Eliminated player must remain eliminated on reconnect");
        assertEquals("SPECTATOR", player.getGameMode(), "Eliminated player must remain in SPECTATOR mode");
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(pid));
    }

    @Test
    @DisplayName("Late Joiner During Active WAR is Routed to SPECTATOR")
    void testLateJoinerDuringActiveWar() {
        runner.fastForwardTicks(54000); // Enter WAR
        assertEquals(GamePhase.WAR, runner.getPhase());

        UUID lateJoinerId = UUID.randomUUID();
        runner.handleLateJoin(lateJoinerId, "LateSpectator");

        SimulatedPlayer latePlayer = runner.getPlayer(lateJoinerId);
        assertNotNull(latePlayer);
        assertTrue(latePlayer.isEliminated());
        assertEquals("SPECTATOR", latePlayer.getGameMode());
        assertEquals("SPECTATOR", adapter.getPlayerGameMode(lateJoinerId));
        assertNull(latePlayer.getTeamId(), "Late joiner must not be assigned to any team");
    }

    @Test
    @DisplayName("Player Reconnects After Match Ends is Routed to Lobby")
    void testReconnectAfterMatchEnds() {
        runner.fastForwardTicks(54000); // Enter WAR
        SimulatedPlayer player = runner.getTeam("team_4").getMembers().get(0);
        UUID pid = player.getId();

        runner.handlePlayerDisconnect(pid);

        // Finish match
        runner.returnAllToLobby();
        assertEquals(GamePhase.WAITING, runner.getPhase());

        // Player reconnects after match
        runner.handlePlayerReconnect(pid);
        assertTrue(player.isConnected());
        assertEquals("furgame:lobby", player.getWorldKey());
        assertEquals("ADVENTURE", player.getGameMode());
    }
}
