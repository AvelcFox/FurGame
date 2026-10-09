package com.puffspark.furgame.command;

import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.config.TeamConfig;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import net.minecraft.util.math.MathHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class AdminSetupAndCompassTest {

    @Test
    @DisplayName("Verify FurGameConfig default flags: manual arena setup, enabled compass & toggles")
    void testConfigDefaults() {
        FurGameConfig config = new FurGameConfig();

        // Admin manual setup: auto-spawning must be FALSE by default
        assertFalse(config.isAutoGenerateBeds(), "autoGenerateBeds should be false by default for manual admin placement");
        assertFalse(config.isAutoSpawnShopkeepers(), "autoSpawnShopkeepers should be false by default for manual admin placement");

        // Top Ribbon Compass must be FALSE by default (actionbar compass is preferred)
        assertFalse(config.isTopCompassEnabled(), "topCompassEnabled should be false by default");

        // Gameplay feature toggles must be TRUE by default
        assertTrue(config.isRacesEnabled(), "racesEnabled should be true by default");
        assertTrue(config.isTacticalItemsEnabled(), "tacticalItemsEnabled should be true by default");

        // Toggle changes
        config.setAutoGenerateBeds(true);
        assertTrue(config.isAutoGenerateBeds());
        config.setAutoSpawnShopkeepers(true);
        assertTrue(config.isAutoSpawnShopkeepers());
        config.setTopCompassEnabled(true);
        assertTrue(config.isTopCompassEnabled());
        config.setRacesEnabled(false);
        assertFalse(config.isRacesEnabled());
        config.setTacticalItemsEnabled(false);
        assertFalse(config.isTacticalItemsEnabled());
    }

    @Test
    @DisplayName("Verify TeamManager updates for spawn, bed, and shopkeeper coordinates")
    void testTeamManagerManualSetupUpdates() {
        TerritoryBoundary boundary = new TerritoryBoundary(0, 0, 250);
        FurGameConfig config = new FurGameConfig();
        TeamManager teamManager = new TeamManager(config, boundary);

        TeamData team1 = teamManager.getTeam("team_1");
        assertNotNull(team1);

        // 1. Update Spawn point
        boolean spawnUpdated = teamManager.updateTeamSpawn("team_1", 123.5, 72.0, -45.5, 180.0f, -10.0f, config);
        assertTrue(spawnUpdated);
        assertEquals(123.5, team1.getBasePosition().x(), 0.001);
        assertEquals(72.0, team1.getSpawnY(), 0.001);
        assertEquals(-45.5, team1.getBasePosition().z(), 0.001);
        assertEquals(180.0f, team1.getSpawnYaw(), 0.001f);
        assertEquals(-10.0f, team1.getSpawnPitch(), 0.001f);

        TeamConfig tc = config.getTeamConfig("team_1");
        assertNotNull(tc);
        assertEquals(123.5, tc.getSpawnX(), 0.001);
        assertEquals(72.0, tc.getSpawnY(), 0.001);
        assertEquals(-45.5, tc.getSpawnZ(), 0.001);
        assertEquals(180.0f, tc.getSpawnYaw(), 0.001f);
        assertEquals(-10.0f, tc.getSpawnPitch(), 0.001f);

        // 2. Update Bed point
        boolean bedUpdated = teamManager.updateTeamBed("team_1", 120.0, 71.0, -40.0, config);
        assertTrue(bedUpdated);
        assertEquals(120.0, team1.getBedPosition().x(), 0.001);
        assertEquals(71.0, team1.getBedY(), 0.001);
        assertEquals(-40.0, team1.getBedPosition().z(), 0.001);
        assertEquals(120, tc.getBedX());
        assertEquals(71, tc.getBedY());
        assertEquals(-40, tc.getBedZ());

        // 3. Update Shopkeeper point
        assertFalse(team1.hasCustomShop(), "Before custom setup, hasCustomShop should be false if not defined");
        boolean shopUpdated = teamManager.updateTeamShop("team_1", 125.0, 72.0, -42.0, 90.0f, config);
        assertTrue(shopUpdated);
        assertTrue(team1.hasCustomShop());
        assertEquals(125.0, team1.getShopX(), 0.001);
        assertEquals(72.0, team1.getShopY(), 0.001);
        assertEquals(-42.0, team1.getShopZ(), 0.001);
        assertEquals(90.0f, team1.getShopYaw(), 0.001f);
        assertEquals(125.0, tc.getShopX(), 0.001);
        assertEquals(72.0, tc.getShopY(), 0.001);
        assertEquals(-42.0, tc.getShopZ(), 0.001);
        assertEquals(90.0f, tc.getShopYaw(), 0.001f);
    }

    @Test
    @DisplayName("Verify Compass azimuth conversion and target arrow calculation")
    void testCompassMath() {
        // Azimuth verification from Minecraft yaw
        // North in MC is yaw 180/-180 -> Azimuth 0
        assertEquals(0, calculateAzimuth(180.0f));
        assertEquals(0, calculateAzimuth(-180.0f));

        // East in MC is yaw -90 -> Azimuth 90
        assertEquals(90, calculateAzimuth(-90.0f));

        // South in MC is yaw 0 -> Azimuth 180
        assertEquals(180, calculateAzimuth(0.0f));

        // West in MC is yaw 90 -> Azimuth 270
        assertEquals(270, calculateAzimuth(90.0f));

        // Direction arrow: Target is South (0, 100) from (0, 0)
        // If player faces South (yaw = 0): Target is dead ahead (⬆)
        assertEquals("⬆", calculateDirectionArrow(0.0f, 0.0, 0.0, 0.0, 100.0));

        // If player faces North (yaw = 180): Target is behind (⬇)
        assertEquals("⬇", calculateDirectionArrow(180.0f, 0.0, 0.0, 0.0, 100.0));

        // If player faces East (yaw = -90): Target is to the right (➡)
        assertEquals("➡", calculateDirectionArrow(-90.0f, 0.0, 0.0, 0.0, 100.0));

        // If player faces West (yaw = 90): Target is to the left (⬅)
        assertEquals("⬅", calculateDirectionArrow(90.0f, 0.0, 0.0, 0.0, 100.0));
    }

    private int calculateAzimuth(float yaw) {
        int azimuth = (int) Math.round((yaw + 180.0) % 360.0);
        if (azimuth < 0) azimuth += 360;
        return azimuth;
    }

    private String calculateDirectionArrow(float playerYaw, double px, double pz, double tx, double tz) {
        double dx = tx - px;
        double dz = tz - pz;
        double angleToTarget = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
        double diff = MathHelper.wrapDegrees(angleToTarget - playerYaw);

        if (diff >= -22.5 && diff <= 22.5) return "⬆";
        if (diff > 22.5 && diff < 67.5) return "⬈";
        if (diff >= 67.5 && diff <= 112.5) return "➡";
        if (diff > 112.5 && diff < 157.5) return "⬊";
        if (diff <= -22.5 && diff > -67.5) return "⬉";
        if (diff <= -67.5 && diff >= -112.5) return "⬅";
        if (diff < -112.5 && diff > -157.5) return "⬋";
        return "⬇";
    }
}
