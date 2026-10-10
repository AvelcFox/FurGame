package com.puffspark.furgame.race;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Manages permanent race artifacts kept in the 9th hotbar slot (index 8):
 * - Custom race artifact icon per race with enchantment glint.
 * - Shows vanilla item cooldown overlay (gray swipe-down).
 * - Instant ability trigger on Right-Click or on 'F' key (Swap Hand).
 * - Undroppable and protected from inventory loss.
 */
public class RaceArtifactManager {
    public static final int HOTBAR_SLOT_INDEX = 8; // 9th hotbar slot

    public static Item getArtifactItemForRace(FurryRace race) {
        if (race == null) return Items.NETHER_STAR;
        return switch (race) {
            case FOX -> Items.BLAZE_ROD;
            case WOLF -> Items.ECHO_SHARD;
            case CAT -> Items.FEATHER;
            case BEAR -> Items.NETHERITE_SCRAP;
            case RABBIT -> Items.RABBIT_FOOT;
            case DRAGON -> Items.DRAGON_BREATH;
            case RACCOON -> Items.RECOVERY_COMPASS;
            case DEER -> Items.STICK;
            case ARCTIC_FOX -> Items.SNOWBALL;
            case CROW -> Items.SPYGLASS;
            case BADGER -> Items.IRON_PICKAXE;
            case GOAT -> Items.GOAT_HORN;
            case BEAVER -> Items.OAK_LOG;
            case BAT -> Items.AMETHYST_SHARD;
            case OTTER -> Items.PRISMARINE_SHARD;
            case LYNX -> Items.SHEARS;
            case TURTLE -> Items.TURTLE_HELMET;
            case OWL -> Items.PHANTOM_MEMBRANE;
            case SPIDER -> Items.COBWEB;
            case SNAKE -> Items.POISONOUS_POTATO;
            case BOAR -> Items.PORKCHOP;
            case BEE -> Items.HONEYCOMB;
            case SKUNK -> Items.FERMENTED_SPIDER_EYE;
            case PANDA -> Items.BAMBOO;
        };
    }

    public static ItemStack createArtifactStack(FurryRace race) {
        if (race == null) return ItemStack.EMPTY;
        Item item = getArtifactItemForRace(race);
        ItemStack stack = new ItemStack(item, 1);

        String title = "§6§lАртефакт: " + race.getFormattedName() + " §7(ПКМ или 'F')";
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(title));

        List<Text> lore = new ArrayList<>();
        lore.add(Text.literal("§6⚡ Активная способность: §f" + race.getAbilityName()));
        lore.add(Text.literal("   §7" + race.getAbilityDescription()));
        lore.add(Text.literal("§c⚠ Балансировочный дебафф: §f" + race.getDebuffName()));
        lore.add(Text.literal("   §7" + race.getDebuffDescription()));
        lore.add(Text.literal("§b❤ Здоровье: §f" + ((int) race.getMaxHealth()) + " HP (" + ((int) race.getMaxHealth() / 2) + " сердец)"));
        lore.add(Text.literal("§a✔ Нажмите ПКМ или клавишу 'F' для активации"));
        lore.add(Text.literal("§8[Закреплённый артефакт расы]"));

        stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static boolean isRaceArtifact(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var lore = stack.get(DataComponentTypes.LORE);
        if (lore != null) {
            for (Text line : lore.lines()) {
                if (line.getString().contains("[Закреплённый артефакт расы]")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void ensureArtifactInSlot(ServerPlayerEntity player, FurryRace race) {
        if (player == null || race == null) return;
        var inv = player.getInventory();
        ItemStack current = inv.getStack(HOTBAR_SLOT_INDEX);

        if (!isRaceArtifact(current)) {
            // If another item was in slot 8, move it to free inventory slot
            if (!current.isEmpty()) {
                inv.offerOrDrop(current);
            }
            inv.setStack(HOTBAR_SLOT_INDEX, createArtifactStack(race));
        }
    }

    public static void syncCooldownSwipe(ServerPlayerEntity player, FurryRace race, int cooldownSeconds) {
        if (player == null || race == null) return;
        Item item = getArtifactItemForRace(race);
        player.getItemCooldownManager().set(item, cooldownSeconds * 20);
    }
}
