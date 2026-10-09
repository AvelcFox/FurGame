package com.puffspark.furgame.game;

import com.puffspark.furgame.adapter.RecordingTestServerAdapter;
import com.puffspark.furgame.barrier.BarrierVisualManager;
import com.puffspark.furgame.bed.BedManager;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class GameManagerTest {

    private RecordingTestServerAdapter adapter;
    private TerritoryBoundary boundary;
    private TeamManager teamManager;
    private BedManager bedManager;
    private BarrierVisualManager barrierManager;
    private GameManager gameManager;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        boundary = new TerritoryBoundary(0.0, 0.0, 250.0);
        teamManager = new TeamManager(null, boundary);
        bedManager = new BedManager(teamManager, adapter);
        barrierManager = new BarrierVisualManager(adapter, boundary);
        gameManager = new GameManager(adapter, null, boundary, teamManager, bedManager, barrierManager);
    }

    @Test
    @DisplayName("Validation fails when teams are underfilled")
    void testUnderfilledStartFails() {
        // Only 1 player in team_1
        teamManager.assignPlayer(UUID.randomUUID(), "team_1");

        GameManager.StartValidationResult result = gameManager.validateStart();
        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("players (expected 4)");

        boolean started = gameManager.startGame();
        assertThat(started).isFalse();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAITING);
    }

    @Test
    @DisplayName("Full match lifecycle from WAITING to FINISHED and reset to Lobby")
    void testFullMatchLifecycle() {
        // Fill all 8 teams with 4 players each = 32 players
        for (int t = 1; t <= 8; t++) {
            String teamId = "team_" + t;
            for (int p = 0; p < 4; p++) {
                teamManager.assignPlayer(UUID.randomUUID(), teamId);
            }
        }

        // Validate and start
        assertThat(gameManager.validateStart().success()).isTrue();
        assertThat(gameManager.startGame()).isTrue();

        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.PREPARATION);
        assertThat(barrierManager.isActive()).isTrue();

        // Fast-forward PREPARATION ticks to trigger WAR
        gameManager.tick(54000);
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAR);
        assertThat(barrierManager.isActive()).isFalse();

        // Eliminate 7 teams
        for (int t = 1; t <= 7; t++) {
            String teamId = "team_" + t;
            TeamData team = teamManager.getTeam(teamId);
            bedManager.destroyBed(teamId, UUID.randomUUID());
            assertThat(team.isBedAlive()).isFalse();

            for (UUID player : team.getMembers()) {
                gameManager.handlePlayerDeath(player);
            }
            assertThat(team.isEliminated()).isTrue();
        }

        // Remaining 1 team wins
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.FINISHED);
        assertThat(gameManager.getWinningTeamId()).isEqualTo("team_8");

        // Return to lobby
        gameManager.stopGame();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAITING);
        assertThat(gameManager.getTeamManager().getTeam("team_1").isBedAlive()).isTrue();
        assertThat(gameManager.getTeamManager().getTeam("team_1").isEliminated()).isFalse();
    }

    @Test
    @DisplayName("Verify teleportToBed and autoTeleportToLobbyOnJoin toggle")
    void testTeleportToBedAndAutoLobby() {
        UUID pid = UUID.randomUUID();
        teamManager.assignPlayer(pid, "team_2");

        // Test teleport to bed
        gameManager.teleportToBed(pid, null);
        assertThat(adapter.getTeleportEvents()).isNotEmpty();
        var lastTeleport = adapter.getTeleportEvents().get(adapter.getTeleportEvents().size() - 1);
        assertThat(lastTeleport.worldKey()).isEqualTo("minecraft:overworld");
        assertThat(lastTeleport.x()).isEqualTo(teamManager.getTeam("team_2").getBedPosition().x());

        // Test auto lobby toggle
        assertThat(gameManager.isAutoTeleportToLobbyOnJoin()).isTrue();
        gameManager.setAutoTeleportToLobbyOnJoin(false);
        assertThat(gameManager.isAutoTeleportToLobbyOnJoin()).isFalse();

        // Respawn in WAITING with autoLobby=false -> should not teleport to lobby
        int countBefore = adapter.getTeleportEvents().size();
        gameManager.handlePlayerRespawn(pid);
        assertThat(adapter.getTeleportEvents().size()).isEqualTo(countBefore);

        // Re-enable and test respawn in WAITING -> teleports to lobby
        gameManager.setAutoTeleportToLobbyOnJoin(true);
        gameManager.handlePlayerRespawn(pid);
        assertThat(adapter.getTeleportEvents().size()).isGreaterThan(countBefore);
    }

    @Test
    @DisplayName("Force start with 3 teams populated auto-eliminates the 5 empty teams")
    void testForceStartWithThreeTeams() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        teamManager.assignPlayer(p1, "team_1");
        teamManager.assignPlayer(p2, "team_2");
        teamManager.assignPlayer(p3, "team_3");

        boolean started = gameManager.startGame(true);
        assertThat(started).isTrue();
        assertThat(gameManager.isSoloTestMode()).isFalse();

        // 3 active teams, 5 empty teams eliminated
        assertThat(teamManager.getActiveTeams()).hasSize(3);
        assertThat(teamManager.getTeam("team_1").isEliminated()).isFalse();
        assertThat(teamManager.getTeam("team_2").isEliminated()).isFalse();
        assertThat(teamManager.getTeam("team_3").isEliminated()).isFalse();
        assertThat(teamManager.getTeam("team_4").isEliminated()).isTrue();
        assertThat(teamManager.getTeam("team_4").isBedAlive()).isFalse();

        // Skip to WAR
        gameManager.skipToWar();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAR);

        // Eliminate team_1 and team_2
        bedManager.destroyBed("team_1", p3);
        gameManager.handlePlayerDeath(p1);
        assertThat(teamManager.getTeam("team_1").isEliminated()).isTrue();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAR);

        bedManager.destroyBed("team_2", p3);
        gameManager.handlePlayerDeath(p2);
        assertThat(teamManager.getTeam("team_2").isEliminated()).isTrue();

        // Only team_3 remains -> victory!
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.FINISHED);
        assertThat(gameManager.getWinningTeamId()).isEqualTo("team_3");
    }

    @Test
    @DisplayName("Force start with 1 team populated activates solo test sandbox mode")
    void testForceStartSoloTestMode() {
        UUID p1 = UUID.randomUUID();
        teamManager.assignPlayer(p1, "team_1");

        boolean started = gameManager.startGame(true);
        assertThat(started).isTrue();
        assertThat(gameManager.isSoloTestMode()).isTrue();

        // Only team_1 is active, 7 eliminated
        assertThat(teamManager.getActiveTeams()).hasSize(1);
        assertThat(teamManager.getTeam("team_1").isEliminated()).isFalse();
        assertThat(teamManager.getTeam("team_2").isEliminated()).isTrue();

        // Skip to WAR -> should NOT trigger instant FINISHED in soloTestMode
        gameManager.skipToWar();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAR);
        gameManager.checkVictory();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAR);

        // Stop match resets soloTestMode
        gameManager.stopGame();
        assertThat(gameManager.getPhase()).isEqualTo(GamePhase.WAITING);
        assertThat(gameManager.isSoloTestMode()).isFalse();
    }
}
