package com.puffspark.furgame.shop;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ShopManagerTest {

    @Test
    @DisplayName("Verify Shopkeeper catalog contains all tactical tiers and valid costs")
    void testShopCatalog() {
        List<ShopCatalog.ShopItem> items = ShopCatalog.getAllItems();

        assertNotNull(items);
        assertFalse(items.isEmpty(), "Shop catalog must not be empty");
        assertTrue(items.size() >= 12, "Must contain at least 12 trade offers across Iron, Gold, Diamonds, and Emeralds");

        // Verify Grappling Hook
        var hook = ShopCatalog.findById("grappling_hook");
        assertNotNull(hook);
        assertEquals(ShopCatalog.Currency.IRON, hook.primaryCurrency());
        assertEquals(12, hook.primaryAmount());

        // Verify Frost Bomb
        var frost = ShopCatalog.findById("frost_bomb");
        assertNotNull(frost);
        assertEquals(ShopCatalog.Currency.IRON, frost.primaryCurrency());
        assertEquals(8, frost.primaryAmount());

        // Verify Dust Arrow
        var dust = ShopCatalog.findById("dust_arrow");
        assertNotNull(dust);
        assertEquals(ShopCatalog.Currency.GOLD, dust.primaryCurrency());
        assertEquals(4, dust.primaryAmount());

        // Verify C4 Breach Charge
        var c4 = ShopCatalog.findById("breach_charge");
        assertNotNull(c4);
        assertEquals(ShopCatalog.Currency.GOLD, c4.primaryCurrency());
        assertEquals(12, c4.primaryAmount());

        // Verify Diamond items
        var vortex = ShopCatalog.findById("vortex_grenade");
        assertNotNull(vortex);
        assertEquals(ShopCatalog.Currency.DIAMOND, vortex.primaryCurrency());
        assertEquals(2, vortex.primaryAmount());

        var parry = ShopCatalog.findById("parry_ward");
        assertNotNull(parry);
        assertEquals(ShopCatalog.Currency.DIAMOND, parry.primaryCurrency());
        assertEquals(2, parry.primaryAmount());

        // Verify Traps
        var alarm = ShopCatalog.findById("alarm_trap");
        assertNotNull(alarm);
        assertEquals(ShopCatalog.Currency.IRON, alarm.primaryCurrency());
        assertEquals(4, alarm.primaryAmount());

        var snare = ShopCatalog.findById("web_snare");
        assertNotNull(snare);
        assertEquals(ShopCatalog.Currency.IRON, snare.primaryCurrency());
        assertEquals(6, snare.primaryAmount());

        var thorn = ShopCatalog.findById("thorn_trap");
        assertNotNull(thorn);
        assertEquals(ShopCatalog.Currency.IRON, thorn.primaryCurrency());
        assertEquals(8, thorn.primaryAmount());
        assertEquals(ShopCatalog.Currency.GOLD, thorn.secondaryCurrency());
        assertEquals(1, thorn.secondaryAmount());

        // Verify Emerald items
        var gapple = ShopCatalog.findById("golden_apple");
        assertNotNull(gapple);
        assertEquals(ShopCatalog.Currency.EMERALD, gapple.primaryCurrency());

        var anchor = ShopCatalog.findById("phase_anchor");
        assertNotNull(anchor);
        assertEquals(ShopCatalog.Currency.EMERALD, anchor.primaryCurrency());
        assertEquals(5, anchor.primaryAmount());
        assertTrue(anchor.displayName().contains("Фазовый Маяк"));

        // Verify glyph_core and recall_scroll are NOT in shop catalog
        assertNull(ShopCatalog.findById("glyph_core"), "glyph_core must be removed from shop");
        assertNull(ShopCatalog.findById("recall_scroll"), "recall_scroll must be removed from shop");
    }

    @Test
    @DisplayName("Verify ShopCategory tabs, slot maps, and catalog coverage")
    void testShopCategories() {
        assertEquals(7, ShopCatalog.ShopCategory.values().length, "Must have exactly 7 shop categories");

        for (ShopCatalog.ShopCategory cat : ShopCatalog.ShopCategory.values()) {
            assertNotNull(cat.getDisplayName());
            assertNotNull(cat.getIconId());
            assertFalse(cat.getItemIds().isEmpty(), "Category " + cat.name() + " must have items");

            var slotMap = ShopCatalog.getSlotItemMap(cat);
            assertNotNull(slotMap);
            assertEquals(cat.getItemIds().size(), slotMap.size(), "Slot map size must match item count");

            for (var entry : slotMap.entrySet()) {
                int slot = entry.getKey();
                String itemId = entry.getValue();

                assertTrue(slot >= 19 && slot <= 43, "Slot must be within shop interior (19..43), got " + slot);
                var shopItem = ShopCatalog.findById(itemId);
                assertNotNull(shopItem, "Item " + itemId + " in category " + cat.name() + " must exist in ShopCatalog");
                assertNotEquals("glyph_core", itemId);
                assertNotEquals("recall_scroll", itemId);
            }
        }
    }
}
