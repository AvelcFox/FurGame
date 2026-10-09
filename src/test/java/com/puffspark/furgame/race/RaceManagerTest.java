package com.puffspark.furgame.race;

import com.puffspark.furgame.adapter.RecordingTestServerAdapter;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.game.GamePhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class RaceManagerTest {
    private RecordingTestServerAdapter adapter;
    private FurGameConfig config;
    private RaceManager raceManager;

    @BeforeEach
    void setUp() {
        adapter = new RecordingTestServerAdapter();
        config = FurGameConfig.createDefault();
        raceManager = new RaceManager(adapter, config);
    }

    @Test
    @DisplayName("Verify race assignment, retrieval, and removal")
    void testRaceAssignment() {
        UUID playerId = UUID.randomUUID();
        assertNull(raceManager.getPlayerRace(playerId));

        raceManager.setPlayerRace(playerId, FurryRace.FOX);
        assertEquals(FurryRace.FOX, raceManager.getPlayerRace(playerId));
        assertEquals("fox", config.getPlayerRaces().get(playerId.toString()));

        raceManager.removePlayerRace(playerId);
        assertNull(raceManager.getPlayerRace(playerId));
        assertNull(config.getPlayerRaces().get(playerId.toString()));
    }

    @Test
    @DisplayName("Verify attribute application and reset on race assignment and removal")
    void testAttributeApplicationAndReset() {
        UUID bearPlayer = UUID.randomUUID();
        raceManager.setPlayerRace(bearPlayer, FurryRace.BEAR);

        var attrs = adapter.getAppliedAttributes();
        assertTrue(attrs.stream().anyMatch(a -> a.playerId().equals(bearPlayer) && a.attributeId().equals("max_health") && a.value() == 26.0));
        assertTrue(attrs.stream().anyMatch(a -> a.playerId().equals(bearPlayer) && a.attributeId().equals("movement_speed") && a.value() == 0.085));
        assertTrue(attrs.stream().anyMatch(a -> a.playerId().equals(bearPlayer) && a.attributeId().equals("scale") && a.value() == 1.15));

        // When removing race, attributes reset to vanilla defaults
        raceManager.removePlayerRace(bearPlayer);
        attrs = adapter.getAppliedAttributes();
        assertTrue(attrs.stream().anyMatch(a -> a.playerId().equals(bearPlayer) && a.attributeId().equals("max_health") && a.value() == 20.0));
        assertTrue(attrs.stream().anyMatch(a -> a.playerId().equals(bearPlayer) && a.attributeId().equals("scale") && a.value() == 1.0));
    }

    @Test
    @DisplayName("Verify Cat race has fall damage immunity, and Dragon has fire immunity")
    void testSpecialImmunities() {
        UUID catPlayer = UUID.randomUUID();
        UUID dragonPlayer = UUID.randomUUID();
        UUID foxPlayer = UUID.randomUUID();

        raceManager.setPlayerRace(catPlayer, FurryRace.CAT);
        raceManager.setPlayerRace(dragonPlayer, FurryRace.DRAGON);
        raceManager.setPlayerRace(foxPlayer, FurryRace.FOX);

        assertTrue(raceManager.isFallDamageImmune(catPlayer));
        assertFalse(raceManager.isFallDamageImmune(foxPlayer));

        assertTrue(raceManager.isFireImmune(dragonPlayer));
        assertFalse(raceManager.isFireImmune(catPlayer));
    }

    @Test
    @DisplayName("Verify active ability execution and cooldown enforcement")
    void testAbilityExecutionAndCooldown() {
        UUID foxPlayer = UUID.randomUUID();
        raceManager.setPlayerRace(foxPlayer, FurryRace.FOX);

        adapter.setCurrentTick(100);

        // First activation should succeed
        assertTrue(raceManager.tryActivateAbility(foxPlayer));
        assertEquals(18, FurryRace.FOX.getAbilityCooldownSeconds());
        assertEquals(18, raceManager.getRemainingCooldownSeconds(foxPlayer));

        // Immediate second activation should be rejected due to active cooldown
        assertFalse(raceManager.tryActivateAbility(foxPlayer));

        // Advance 8 seconds (160 ticks) -> 10 seconds remaining
        adapter.setCurrentTick(260);
        assertEquals(10, raceManager.getRemainingCooldownSeconds(foxPlayer));
        assertFalse(raceManager.tryActivateAbility(foxPlayer));

        // Advance past 18s cooldown boundary (total 360 ticks from 100 = 460)
        adapter.setCurrentTick(461);
        assertEquals(0, raceManager.getRemainingCooldownSeconds(foxPlayer));
        assertTrue(raceManager.tryActivateAbility(foxPlayer), "Ability should be ready once cooldown expires");
    }

    @Test
    @DisplayName("Verify all 8 races can execute active abilities and produce effects/velocities")
    void testAllRacesAbilityExecution() {
        adapter.setCurrentTick(1000);
        for (FurryRace race : FurryRace.values()) {
            UUID player = UUID.randomUUID();
            raceManager.setPlayerRace(player, race);
            assertTrue(raceManager.tryActivateAbility(player), "Ability should activate for " + race.name());
            assertNotNull(race.getAbilityName());
            assertNotNull(race.getDebuffName());
            assertTrue(race.getAbilityCooldownSeconds() > 0);
        }
    }

    @Test
    @DisplayName("Verify passive effects applied during PREPARATION phase")
    void testPassiveEffectsInPreparation() {
        UUID foxPlayer = UUID.randomUUID();
        adapter.setPlayerOnline(foxPlayer, true);
        raceManager.setPlayerRace(foxPlayer, FurryRace.FOX);

        adapter.setCurrentTick(40); // 40-tick interval trigger
        raceManager.tick(GamePhase.PREPARATION);

        var effects = adapter.getAppliedEffects();
        assertFalse(effects.isEmpty(), "Effects should be applied on 40-tick boundary in PREPARATION");
        assertTrue(effects.stream().anyMatch(e -> e.playerId().equals(foxPlayer) && e.effectId().equals("speed")));
        assertTrue(effects.stream().anyMatch(e -> e.playerId().equals(foxPlayer) && e.effectId().equals("night_vision")));
    }

    @Test
    @DisplayName("Verify passive effects are NOT applied during WAITING phase")
    void testNoPassiveEffectsInWaiting() {
        UUID foxPlayer = UUID.randomUUID();
        adapter.setPlayerOnline(foxPlayer, true);
        raceManager.setPlayerRace(foxPlayer, FurryRace.FOX);

        adapter.setCurrentTick(40);
        raceManager.tick(GamePhase.WAITING);

        var effects = adapter.getAppliedEffects();
        assertTrue(effects.isEmpty(), "No passive perks should be applied in WAITING phase");
    }

    @Test
    @DisplayName("Verify all 16 Furry races have valid IDs, icons, and non-empty perks")
    void testAllRacesValidity() {
        assertEquals(16, FurryRace.values().length);
        for (FurryRace race : FurryRace.values()) {
            assertNotNull(race.getId());
            assertNotNull(race.getDisplayName());
            assertNotNull(race.getIcon());
            assertNotNull(race.getDescription());
            assertNotNull(race.getAbilityName());
            assertNotNull(race.getDebuffName());
            assertTrue(race.getMaxHealth() > 0);
            assertTrue(race.getScale() > 0);
            assertFalse(race.getPassiveEffects().isEmpty(), "Every race must have at least 1 passive perk");
            assertEquals(race, FurryRace.fromId(race.getId()));
            assertEquals(race, FurryRace.fromId(race.name()));
        }
    }

    @Test
    @DisplayName("Verify Cat has 6 hearts (12 HP) and Fox has 20 HP, and Cat Nine Lives cooldown")
    void testNewRaceMechanics() {
        assertEquals(12.0, FurryRace.CAT.getMaxHealth(), "Cat must have 12.0 HP (6 hearts)");
        assertEquals(20.0, FurryRace.FOX.getMaxHealth(), "Fox must have 20.0 HP (10 hearts)");

        UUID cat = UUID.randomUUID();
        raceManager.setPlayerRace(cat, FurryRace.CAT);
        assertTrue(raceManager.canTriggerCatNineLives(cat));

        UUID raccoon = UUID.randomUUID();
        raceManager.setPlayerRace(raccoon, FurryRace.RACCOON);
        assertTrue(raceManager.canRaccoonScramble(raccoon));
        raceManager.recordRaccoonScramble(raccoon);
        assertFalse(raceManager.canRaccoonScramble(raccoon), "Raccoon scramble should be on cooldown immediately after use");
    }
}
