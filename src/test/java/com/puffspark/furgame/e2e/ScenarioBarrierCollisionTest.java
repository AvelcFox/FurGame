package com.puffspark.furgame.e2e;

import com.puffspark.furgame.test.HeadlessGameSimulationRunner;
import com.puffspark.furgame.test.HeadlessGameSimulationRunner.GamePhase;
import com.puffspark.furgame.test.RecordingTestServerAdapter;
import com.puffspark.furgame.test.SimulatedPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 4 Scenario 4: Radial Sector Barrier Collision, Anti-Glitch Snap-Back & Zero-Orphan Despawn Audit.
 * Tests mathematical containment, emergency return on desync/pearls, and visual barrier life cycle.
 */
public class ScenarioBarrierCollisionTest {

    private RecordingTestServerAdapter adapter;
    private HeadlessGameSimulationRunner runner;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        runner = new HeadlessGameSimulationRunner(adapter);

        for (int t = 1; t <= 8; t++) {
            for (int p = 1; p <= 4; p++) {
                UUID pid = UUID.nameUUIDFromBytes(("barrier_p_" + t + "_" + p).getBytes());
                runner.addPlayerToTeam("team_" + t, new SimulatedPlayer(pid, "Barrier_Player_" + t + "_" + p));
            }
        }
        runner.startGame();
    }

    @ParameterizedTest(name = "Sector {2} Membership: ({0}, {1}) -> {3}")
    @CsvSource({
            "100.0, 41.4, 0, true",   // ~22.5 deg (Sector 0)
            "41.4, 100.0, 1, true",   // ~67.5 deg (Sector 1)
            "-41.4, 100.0, 2, true",  // ~112.5 deg (Sector 2)
            "-100.0, 41.4, 3, true",  // ~157.5 deg (Sector 3)
            "-100.0, -41.4, 4, true", // ~202.5 deg (Sector 4)
            "-41.4, -100.0, 5, true", // ~247.5 deg (Sector 5)
            "41.4, -100.0, 6, true",  // ~292.5 deg (Sector 6)
            "100.0, -41.4, 7, true",  // ~337.5 deg (Sector 7)
            "100.0, 41.4, 1, false",  // Point in sector 0 checked against sector 1
            "300.0, 0.0, 0, false"    // Outside R=250 outer radius
    })
    void testSectorMembership(double x, double z, int sectorId, boolean expected) {
        assertEquals(expected, runner.isInsideSector(x, z, sectorId));
    }

    @Test
    @DisplayName("Intra-Sector Movement During PREPARATION is Permitted")
    void testIntraSectorMovementAllowed() {
        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0); // Sector 0 (0..45 deg)

        // Move to valid position inside Sector 0: (100.0, 30.0) -> angle ~16.7 deg
        boolean success = runner.simulateMovement(player.getId(), 100.0, 30.0);
        assertTrue(success, "Movement inside own sector must be permitted");
        assertEquals(100.0, player.getX());
        assertEquals(30.0, player.getZ());
    }

    @Test
    @DisplayName("Cross-Sector Boundary Violation Triggers Emergency Snap-back")
    void testCrossSectorViolationTriggersSnapBack() {
        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0); // Sector 0

        // Attempt illegal move into Sector 1: (30.0, 100.0) -> angle ~73 deg
        boolean movePermitted = runner.simulateMovement(player.getId(), 30.0, 100.0);
        assertFalse(movePermitted, "Boundary crossing must be denied");

        // Player must be clamped back inside Sector 0
        assertTrue(runner.isInsideSector(player.getX(), player.getZ(), 0),
                "Player must be clamped inside Sector 0");

        // Broadcast notification must record emergency snapback
        boolean snapBackMsgFound = adapter.getBroadcastMessages().stream()
                .anyMatch(m -> m.contains("Emergency snap-back"));
        assertTrue(snapBackMsgFound, "Snap-back message must be broadcast");
    }

    @Test
    @DisplayName("Boundary Violation Outside Outer Radius Clamps to Interior")
    void testOuterRadiusViolationClamped() {
        assertEquals(GamePhase.PREPARATION, runner.getPhase());
        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0);

        // Attempt move beyond R=250 border: (280.0, 50.0)
        boolean movePermitted = runner.simulateMovement(player.getId(), 280.0, 50.0);
        assertFalse(movePermitted, "Exceeding outer radius must be denied");

        double dist = Math.sqrt(player.getX() * player.getX() + player.getZ() * player.getZ());
        assertTrue(dist <= 250.0, "Player must be clamped within R=250");
        assertTrue(runner.isInsideSector(player.getX(), player.getZ(), 0));
    }

    @Test
    @DisplayName("Transition to WAR Lifts All Boundary Restrictions")
    void testWarLiftsAllBoundaries() {
        runner.fastForwardTicks(54000); // Enter WAR
        assertEquals(GamePhase.WAR, runner.getPhase());

        SimulatedPlayer player = runner.getTeam("team_1").getMembers().get(0);

        // Can move into any other sector (e.g. Sector 4 at x=-100, z=-41.4)
        boolean move = runner.simulateMovement(player.getId(), -100.0, -41.4);
        assertTrue(move, "All sectors must be accessible in WAR");
        assertEquals(-100.0, player.getX());
        assertEquals(-41.4, player.getZ());
    }

    @Test
    @DisplayName("Zero Lingering BlockDisplay Entities After Force Stop")
    void testZeroBarriersAfterForceStop() {
        assertEquals(40, adapter.getActiveBarriersCount(), "Barriers active during PREPARATION");

        // Admin issues force stop
        runner.executeCommand("/teamgame stop", true);

        assertEquals(GamePhase.WAITING, runner.getPhase());
        assertEquals(0, adapter.getActiveBarriersCount(), "Barriers must be completely purged after stop");
    }
}
