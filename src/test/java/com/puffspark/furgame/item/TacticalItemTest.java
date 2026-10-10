package com.puffspark.furgame.item;

import com.puffspark.furgame.race.FurryRace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class TacticalItemTest {

    @Test
    @DisplayName("Verify all tactical item specifications exist and have non-empty metadata")
    void testItemSpecs() {
        List<TacticalItemCatalog.ItemSpec> specs = TacticalItemCatalog.getAllSpecs();

        assertNotNull(specs);
        assertEquals(128, specs.size(), "Must have exactly 128 tactical item specifications (36 base + 32 beta batch 1 + 60 beta batch 2)");

        for (TacticalItemCatalog.ItemSpec spec : specs) {
            assertNotNull(spec.id());
            assertNotNull(spec.name());
            assertNotNull(spec.summary());
            assertFalse(spec.id().isBlank());
            assertFalse(spec.name().isBlank());
        }
    }

    @Test
    @DisplayName("Verify specific critical items exist in catalog")
    void testCriticalItemSpecs() {
        var frost = TacticalItemCatalog.findById("frost_bomb");
        assertNotNull(frost);
        assertTrue(frost.name().contains("Ледяная"));

        var dust = TacticalItemCatalog.findById("dust_arrow");
        assertNotNull(dust);
        assertTrue(dust.name().contains("Дасты"));

        var c4 = TacticalItemCatalog.findById("breach_charge");
        assertNotNull(c4);
        assertTrue(c4.name().contains("C4"));

        var glyph = TacticalItemCatalog.findById("glyph_core");
        assertNotNull(glyph);
        assertTrue(glyph.name().contains("Глифа"));

        var pad = TacticalItemCatalog.findById("launch_pad");
        assertNotNull(pad);
        assertTrue(pad.name().contains("Батут"));

        var dome = TacticalItemCatalog.findById("wind_dome");
        assertNotNull(dome);
        assertTrue(dome.name().contains("Купол"));

        var hammer = TacticalItemCatalog.findById("seismic_slam");
        assertNotNull(hammer);
        assertTrue(hammer.name().contains("Сейсмический"));

        var thunder = TacticalItemCatalog.findById("thunder_maul");
        assertNotNull(thunder);
        assertTrue(thunder.name().contains("Громовой"));

        var wing = TacticalItemCatalog.findById("phoenix_wing");
        assertNotNull(wing);
        assertTrue(wing.name().contains("Феникса"));

        var step = TacticalItemCatalog.findById("shadow_step");
        assertNotNull(step);
        assertTrue(step.name().contains("Теневой"));

        var emp = TacticalItemCatalog.findById("emp_grenade");
        assertNotNull(emp);
        assertTrue(emp.name().contains("ЭМИ"));

        var decoy = TacticalItemCatalog.findById("holo_decoy");
        assertNotNull(decoy);
        assertTrue(decoy.name().contains("Приманка"));

        var totem = TacticalItemCatalog.findById("healing_totem");
        assertNotNull(totem);
        assertTrue(totem.name().contains("Тотем"));

        var swap = TacticalItemCatalog.findById("swap_translocator");
        assertNotNull(swap);
        assertTrue(swap.name().contains("Обменник"));

        var alarm = TacticalItemCatalog.findById("alarm_trap");
        assertNotNull(alarm);
        assertTrue(alarm.name().contains("Сигнализация"));

        var web = TacticalItemCatalog.findById("web_snare");
        assertNotNull(web);
        assertTrue(web.name().contains("Растяжка"));

        var thorn = TacticalItemCatalog.findById("thorn_trap");
        assertNotNull(thorn);
        assertTrue(thorn.name().contains("Капкан"));

        var flask = TacticalItemCatalog.findById("fire_flask");
        assertNotNull(flask);
        assertTrue(flask.name().contains("Огнесмесь"));

        var anchor = TacticalItemCatalog.findById("phase_anchor");
        assertNotNull(anchor);
        assertTrue(anchor.name().contains("Маяк"));

        var hook = TacticalItemCatalog.findById("meat_hook");
        assertNotNull(hook);
        assertTrue(hook.name().contains("Крюк"));

        var glaive = TacticalItemCatalog.findById("ricochet_glaive");
        assertNotNull(glaive);
        assertTrue(glaive.name().contains("Чакра"));

        var oil = TacticalItemCatalog.findById("oil_flask");
        assertNotNull(oil);
        assertTrue(oil.name().contains("Смолой"));

        var repulsor = TacticalItemCatalog.findById("force_repulsor");
        assertNotNull(repulsor);
        assertTrue(repulsor.name().contains("Репульсор"));

        var silence = TacticalItemCatalog.findById("silence_orb");
        assertNotNull(silence);
        assertTrue(silence.name().contains("Безмолвия"));

        var zipline = TacticalItemCatalog.findById("zipline_cable");
        assertNotNull(zipline);
        assertTrue(zipline.name().contains("Зиплайн"));

        var orbital = TacticalItemCatalog.findById("orbital_strike");
        assertNotNull(orbital);
        assertTrue(orbital.name().contains("Орбитальный"));

        var bloodlust = TacticalItemCatalog.findById("bloodlust_flask");
        assertNotNull(bloodlust);
        assertTrue(bloodlust.name().contains("Берсерка"));

        // Verify some Tier 1-4 Beta items
        var returnSeed = TacticalItemCatalog.findById("return_seed");
        assertNotNull(returnSeed);
        assertTrue(returnSeed.name().contains("[BETA]"));

        var sapper = TacticalItemCatalog.findById("sapper_beetle");
        assertNotNull(sapper);
        assertTrue(sapper.name().contains("[BETA]"));

        var barrier = TacticalItemCatalog.findById("portable_barrier");
        assertNotNull(barrier);
        assertTrue(barrier.name().contains("[BETA]"));

        var squadHeart = TacticalItemCatalog.findById("squad_heart");
        assertNotNull(squadHeart);
        assertTrue(squadHeart.name().contains("[BETA]"));

        var recallBeacon = TacticalItemCatalog.findById("recall_beacon");
        assertNotNull(recallBeacon);
        assertTrue(recallBeacon.name().contains("[BETA]"));
    }

    @Test
    @DisplayName("Verify all 24 Furry races have abilities and debuffs")
    void testRaceSpecs() {
        assertEquals(24, FurryRace.values().length);
        for (FurryRace race : FurryRace.values()) {
            assertNotNull(race.getId());
            assertNotNull(race.getAbilityName());
            assertNotNull(race.getDebuffName());
            assertTrue(race.getAbilityCooldownSeconds() > 0);
        }
    }
}
