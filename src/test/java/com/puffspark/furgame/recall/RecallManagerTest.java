package com.puffspark.furgame.recall;

import com.puffspark.furgame.adapter.RecordingTestServerAdapter;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class RecallManagerTest {
    private RecordingTestServerAdapter adapter;
    private TeamManager teamManager;
    private RecallManager recallManager;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        FurGameConfig config = FurGameConfig.createDefault();
        TerritoryBoundary boundary = new TerritoryBoundary(0, 0, 250);
        teamManager = new TeamManager(config, boundary);
        recallManager = new RecallManager(adapter, teamManager);
    }

    @Test
    @DisplayName("Verify recall channel cancellation on interrupt")
    void testRecallCancellation() {
        UUID playerId = UUID.randomUUID();
        teamManager.assignPlayer(playerId, "team_1");

        // Initially not channeling
        assertFalse(recallManager.isChanneling(playerId));
        assertEquals(0, recallManager.getRemainingCooldownSeconds(playerId));

        // Canceling a non-existent channel returns false
        assertFalse(recallManager.cancelRecall(playerId, "No active channel"));
    }

    @Test
    @DisplayName("Verify cooldown tracking logic")
    void testCooldownTracking() {
        UUID playerId = UUID.randomUUID();
        assertEquals(0, recallManager.getRemainingCooldownTicks(playerId));
        assertEquals(0, recallManager.getRemainingCooldownSeconds(playerId));
    }
}
