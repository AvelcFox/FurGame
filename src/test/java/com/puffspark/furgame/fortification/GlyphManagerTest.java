package com.puffspark.furgame.fortification;

import com.puffspark.furgame.adapter.RecordingTestServerAdapter;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class GlyphManagerTest {
    private RecordingTestServerAdapter adapter;
    private TeamManager teamManager;
    private GlyphManager glyphManager;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        FurGameConfig config = FurGameConfig.createDefault();
        TerritoryBoundary boundary = new TerritoryBoundary(0, 0, 250);
        teamManager = new TeamManager(config, boundary);
        glyphManager = new GlyphManager(adapter, teamManager);
    }

    @Test
    @DisplayName("Verify glyph activation, bed protection for 18 seconds, and 100s cooldown")
    void testGlyphActivationAndCooldown() {
        String teamId = "team_1";
        UUID player = UUID.randomUUID();
        teamManager.assignPlayer(player, teamId);

        adapter.setCurrentTick(100);

        assertFalse(glyphManager.isBedFortified(teamId));
        assertEquals(0, glyphManager.getRemainingActiveSeconds(teamId));
        assertEquals(0, glyphManager.getRemainingCooldownSeconds(teamId));

        // Activate Glyph
        assertTrue(glyphManager.activateGlyph(teamId, player));
        assertTrue(glyphManager.isBedFortified(teamId));
        assertEquals(18, glyphManager.getRemainingActiveSeconds(teamId));
        assertEquals(100, glyphManager.getRemainingCooldownSeconds(teamId));

        // Re-activating while active is rejected
        assertFalse(glyphManager.activateGlyph(teamId, player));

        // Tick 360 times (18 seconds) -> active state ends
        for (int i = 0; i < 360; i++) {
            glyphManager.tick(null);
        }
        assertFalse(glyphManager.isBedFortified(teamId));
        assertEquals(0, glyphManager.getRemainingActiveSeconds(teamId));

        // Cooldown remains active
        adapter.setCurrentTick(1100); // 50 seconds elapsed
        assertEquals(50, glyphManager.getRemainingCooldownSeconds(teamId));
        assertFalse(glyphManager.activateGlyph(teamId, player));

        // Cooldown expires past 100s (2000 ticks)
        adapter.setCurrentTick(2101);
        assertEquals(0, glyphManager.getRemainingCooldownSeconds(teamId));
        assertTrue(glyphManager.activateGlyph(teamId, player), "Should allow activation once cooldown expires");
    }

    @Test
    @DisplayName("Verify glyph cannot be activated if team bed is already destroyed")
    void testCannotActivateWithDeadBed() {
        String teamId = "team_2";
        UUID player = UUID.randomUUID();
        teamManager.assignPlayer(player, teamId);

        teamManager.getTeam(teamId).setBedAlive(false);
        assertFalse(glyphManager.activateGlyph(teamId, player));
        assertFalse(glyphManager.isBedFortified(teamId));
    }
}
