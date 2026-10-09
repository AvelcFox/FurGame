package com.puffspark.furgame.shop;

import com.puffspark.furgame.item.TacticalItemManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the immortal Shopkeeper Villagers at each team base:
 * - Spawns an immortal, silent, no-AI villager at each team base.
 * - Fills the villager's trade list with balanced tactical items for Iron, Gold, Diamonds, and Emeralds.
 * - Provides native, zero-mod vanilla Minecraft trading GUI.
 */
public class ShopManager {
    private final TeamManager teamManager;
    private final Map<String, UUID> teamShopkeeperUuids = new ConcurrentHashMap<>();

    public ShopManager(TeamManager teamManager) {
        this.teamManager = teamManager;
    }

    public void spawnShopkeepers(MinecraftServer server) {
        if (server == null || teamManager == null) return;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        removeShopkeepers(server);

        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean autoSpawn = fg != null && fg.getConfig() != null && fg.getConfig().isAutoSpawnShopkeepers();

        for (TeamData team : teamManager.getAllTeams()) {
            boolean hasCustom = team.hasCustomShop();
            if (!autoSpawn && !hasCustom) {
                // Auto-spawn disabled and admin hasn't set custom shopkeeper position
                continue;
            }

            double x;
            double y;
            double z;
            float yaw;

            if (hasCustom) {
                x = team.getShopX();
                y = team.getShopY();
                z = team.getShopZ();
                yaw = team.getShopYaw();
            } else {
                x = team.getBasePosition().x() + 2.0;
                z = team.getBasePosition().z() + 2.0;
                y = team.getBedY();
                yaw = 0.0f;

                // Find valid floor
                int topY = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) x, (int) z);
                if (topY > world.getBottomY()) {
                    y = topY;
                }
            }

            spawnVillagerAt(world, team.getId(), x, y, z, yaw);
        }
    }

    public void spawnOrMoveShopkeeper(ServerWorld world, String teamId, double x, double y, double z, float yaw) {
        if (world == null || teamId == null) return;
        UUID existingUuid = teamShopkeeperUuids.get(teamId);
        if (existingUuid != null) {
            net.minecraft.entity.Entity entity = world.getEntity(existingUuid);
            if (entity instanceof VillagerEntity villager && villager.isAlive()) {
                villager.teleport(world, x, y, z, Set.of(), yaw, 0.0f);
                return;
            }
        }
        spawnVillagerAt(world, teamId, x, y, z, yaw);
    }

    private void spawnVillagerAt(ServerWorld world, String teamId, double x, double y, double z, float yaw) {
        VillagerEntity villager = new VillagerEntity(EntityType.VILLAGER, world);
        villager.setPosition(x, y, z);
        villager.setYaw(yaw);
        villager.setBodyYaw(yaw);
        villager.setHeadYaw(yaw);
        villager.setInvulnerable(true);
        villager.setAiDisabled(true);
        villager.setSilent(true);
        villager.setCustomName(Text.literal("§6§lОружейник Базы §7(ПКМ)"));
        villager.setCustomNameVisible(true);
        villager.addCommandTag("furgame_shopkeeper");
        villager.addCommandTag("team_shop_" + teamId);

        // Populate custom trade offers
        populateTradeOffers(villager.getOffers());

        if (world.spawnEntity(villager)) {
            teamShopkeeperUuids.put(teamId, villager.getUuid());
        }
    }

    public static void populateTradeOffers(TradeOfferList offers) {
        offers.clear();

        // Tier 1: Iron Ingots (Basic utilities & combat consumables)
        // 1. Grappling Hook (12 Iron)
        offers.add(new TradeOffer(
            new TradedItem(Items.IRON_INGOT, 12),
            TacticalItemManager.createGrapplingHook(),
            999, 1, 0.05f
        ));

        // 2. Frost Bomb (8 Iron)
        offers.add(new TradeOffer(
            new TradedItem(Items.IRON_INGOT, 8),
            TacticalItemManager.createFrostBomb(),
            999, 1, 0.05f
        ));

        // 3. Smoke Canister (6 Iron)
        offers.add(new TradeOffer(
            new TradedItem(Items.IRON_INGOT, 6),
            TacticalItemManager.createSmokeCanister(),
            999, 1, 0.05f
        ));

        // 4. Scaffold Pod (6 Iron)
        offers.add(new TradeOffer(
            new TradedItem(Items.IRON_INGOT, 6),
            TacticalItemManager.createScaffoldPod(),
            999, 1, 0.05f
        ));

        // Tier 2: Iron + Gold (Fortification & Traps)
        // 5. Landmine (16 Iron + 2 Gold)
        offers.add(new TradeOffer(
            new TradedItem(Items.IRON_INGOT, 16),
            Optional.of(new TradedItem(Items.GOLD_INGOT, 2)),
            TacticalItemManager.createLandmine(),
            999, 1, 0.05f
        ));

        // 6. C4 Breach Charge (12 Gold + 1 TNT)
        offers.add(new TradeOffer(
            new TradedItem(Items.GOLD_INGOT, 12),
            Optional.of(new TradedItem(Items.TNT, 1)),
            TacticalItemManager.createBreachCharge(),
            999, 1, 0.05f
        ));

        // 7. Dust Arrow x2 (4 Gold)
        offers.add(new TradeOffer(
            new TradedItem(Items.GOLD_INGOT, 4),
            TacticalItemManager.createDustArrow(),
            999, 1, 0.05f
        ));

        // 8. Flashbang (6 Gold)
        offers.add(new TradeOffer(
            new TradedItem(Items.GOLD_INGOT, 6),
            TacticalItemManager.createFlashbang(),
            999, 1, 0.05f
        ));

        // 9. Decay Arrow x3 (10 Gold)
        offers.add(new TradeOffer(
            new TradedItem(Items.GOLD_INGOT, 10),
            TacticalItemManager.createDecayArrow(),
            999, 1, 0.05f
        ));

        // Tier 3: Diamonds (Ultimate Game Changers)
        // 10. Vortex Grenade (2 Diamonds)
        offers.add(new TradeOffer(
            new TradedItem(Items.DIAMOND, 2),
            TacticalItemManager.createVortexGrenade(),
            999, 1, 0.05f
        ));

        // 11. Parry Ward (2 Diamonds)
        offers.add(new TradeOffer(
            new TradedItem(Items.DIAMOND, 2),
            TacticalItemManager.createParryWard(),
            999, 1, 0.05f
        ));

        // Tier 4: Center Emeralds (Elite Combat Supplies)
        // 13. Golden Apple (2 Emeralds)
        offers.add(new TradeOffer(
            new TradedItem(Items.EMERALD, 2),
            new ItemStack(Items.GOLDEN_APPLE, 2),
            999, 1, 0.05f
        ));

        // 14. Ender Pearl (3 Emeralds)
        offers.add(new TradeOffer(
            new TradedItem(Items.EMERALD, 3),
            new ItemStack(Items.ENDER_PEARL, 1),
            999, 1, 0.05f
        ));
    }

    public void removeShopkeepers(MinecraftServer server) {
        if (server == null) return;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        for (UUID uuid : teamShopkeeperUuids.values()) {
            var entity = world.getEntity(uuid);
            if (entity != null) {
                entity.discard();
            }
        }
        teamShopkeeperUuids.clear();
    }

    // ---------------------------------------------------------
    // Bedwars-style Tabbed 54-Slot Chest GUI Shop
    // ---------------------------------------------------------

    private final Map<UUID, ShopCatalog.ShopCategory> playerActiveTabs = new ConcurrentHashMap<>();

    public static Item getCategoryIconItem(ShopCatalog.ShopCategory cat) {
        return switch (cat.getIconId()) {
            case "nether_star" -> Items.NETHER_STAR;
            case "feather" -> Items.FEATHER;
            case "iron_sword" -> Items.IRON_SWORD;
            case "tnt" -> Items.TNT;
            case "shield" -> Items.SHIELD;
            case "anvil" -> Items.ANVIL;
            case "emerald" -> Items.EMERALD;
            case "compass" -> Items.COMPASS;
            default -> Items.CHEST;
        };
    }

    public void openShop(ServerPlayerEntity player) {
        SimpleInventory shopInv = new SimpleInventory(54);

        // Fill background with dark gray glass panes
        ItemStack bg = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        bg.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));
        for (int i = 0; i < 54; i++) {
            shopInv.setStack(i, bg.copy());
        }

        ItemStack borderPane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
        borderPane.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));

        // Outer borders
        shopInv.setStack(0, borderPane.copy());
        shopInv.setStack(9, borderPane.copy());
        shopInv.setStack(17, borderPane.copy());
        shopInv.setStack(18, borderPane.copy());
        shopInv.setStack(26, borderPane.copy());
        shopInv.setStack(27, borderPane.copy());
        shopInv.setStack(35, borderPane.copy());
        shopInv.setStack(36, borderPane.copy());
        shopInv.setStack(44, borderPane.copy());
        shopInv.setStack(46, borderPane.copy());
        shopInv.setStack(51, borderPane.copy());

        // Row 0: Category Tabs (Slots 1..7)
        ShopCatalog.ShopCategory activeCat = playerActiveTabs.getOrDefault(player.getUuid(), ShopCatalog.ShopCategory.QUICK_BUY);
        ShopCatalog.ShopCategory[] categories = ShopCatalog.ShopCategory.values();

        for (int i = 0; i < categories.length && i < 7; i++) {
            ShopCatalog.ShopCategory cat = categories[i];
            boolean isActive = (cat == activeCat);

            ItemStack tabItem = new ItemStack(getCategoryIconItem(cat));
            tabItem.set(DataComponentTypes.CUSTOM_NAME, Text.literal((isActive ? "§a§l▶ " : "§e§l") + cat.getDisplayName()));

            List<Text> tabLore = new ArrayList<>();
            tabLore.add(Text.literal("§7Товаров в разделе: §f" + cat.getItemIds().size()));
            if (isActive) {
                tabLore.add(Text.literal("§a✔ Активная вкладка"));
                tabItem.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            } else {
                tabLore.add(Text.literal("§e▶ Нажмите ЛКМ для перехода"));
            }
            tabItem.set(DataComponentTypes.LORE, new LoreComponent(tabLore));
            shopInv.setStack(1 + i, tabItem);

            // Row 1: Under-tab indicator (Slots 10..16)
            if (isActive) {
                ItemStack lime = new ItemStack(Items.LIME_STAINED_GLASS_PANE);
                lime.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§a▲ " + cat.getDisplayName() + " ▲"));
                shopInv.setStack(10 + i, lime);
            } else {
                ItemStack gray = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
                gray.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7" + cat.getDisplayName()));
                shopInv.setStack(10 + i, gray);
            }
        }

        // Slot 8: Close Button
        ItemStack closeTop = new ItemStack(Items.BARRIER);
        closeTop.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§lЗакрыть меню (ESC)"));
        shopInv.setStack(8, closeTop);

        // Content Area: Rows 2, 3, 4 (Slots 19..25, 28..34, 37..43)
        // Clear interior to air so items stand out cleanly
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 7; c++) {
                shopInv.setStack(19 + r * 9 + c, ItemStack.EMPTY);
            }
        }

        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean tacticalEnabled = fg == null || fg.getConfig() == null || fg.getConfig().isTacticalItemsEnabled();

        Map<Integer, String> slotMap = ShopCatalog.getSlotItemMap(activeCat);
        for (var entry : slotMap.entrySet()) {
            int slot = entry.getKey();
            String itemId = entry.getValue();
            var shopItem = ShopCatalog.findById(itemId);
            if (shopItem != null) {
                if (!tacticalEnabled && !itemId.equals("golden_apple") && !itemId.equals("ender_pearl")) {
                    ItemStack disabled = new ItemStack(Items.BARRIER);
                    disabled.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§l" + shopItem.displayName() + " §7(Отключен)"));
                    disabled.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                        Text.literal("§7Тактические предметы отключены"),
                        Text.literal("§7на этом матче администратором.")
                    )));
                    shopInv.setStack(slot, disabled);
                } else {
                    shopInv.setStack(slot, createDisplayItem(shopItem, player));
                }
            }
        }

        // Row 5: Status, Wallet & Controls
        // Slot 45: Info book
        ItemStack infoBook = new ItemStack(Items.BOOK);
        infoBook.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§lОружейная Лавка Базы"));
        infoBook.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Нажмите ЛКМ на предмет для покупки"),
            Text.literal("§7Ресурсы списываются из вашего инвентаря"),
            Text.literal("§7Переключайте категории во вкладках сверху!")
        )));
        shopInv.setStack(45, infoBook);

        // Slots 47..50: Player currency counters
        int ironCount = countItem(player, Items.IRON_INGOT);
        int goldCount = countItem(player, Items.GOLD_INGOT);
        int diaCount = countItem(player, Items.DIAMOND);
        int emeCount = countItem(player, Items.EMERALD);

        ItemStack ironStack = new ItemStack(Items.IRON_INGOT);
        ironStack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§f§lЖелезо: §e" + ironCount + " шт."));
        shopInv.setStack(47, ironStack);

        ItemStack goldStack = new ItemStack(Items.GOLD_INGOT);
        goldStack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lЗолото: §e" + goldCount + " шт."));
        shopInv.setStack(48, goldStack);

        ItemStack diaStack = new ItemStack(Items.DIAMOND);
        diaStack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§lАлмазы: §e" + diaCount + " шт."));
        shopInv.setStack(49, diaStack);

        ItemStack emeStack = new ItemStack(Items.EMERALD);
        emeStack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§a§lИзумруды: §e" + emeCount + " шт."));
        shopInv.setStack(50, emeStack);

        // Slot 52: Team Status
        ItemStack teamStatus = new ItemStack(Items.SHIELD);
        if (fg != null && fg.getTeamManager() != null) {
            var team = fg.getTeamManager().getPlayerTeam(player.getUuid());
            if (team != null) {
                List<Text> statusLore = new ArrayList<>();
                statusLore.add(Text.literal("§7Команда: §f" + team.getDisplayName()));
                statusLore.add(Text.literal("§7Кровать базы: " + (team.isBedAlive() ? "§aЦела ✔" : "§cУНИЧТОЖЕНА ✖")));
                statusLore.add(Text.literal("§7Игроков в команде: §e" + team.getMembers().size()));
                teamStatus.set(DataComponentTypes.LORE, new LoreComponent(statusLore));
            }
        }
        teamStatus.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lСтатус Команды"));
        shopInv.setStack(52, teamStatus);

        // Slot 53: Close button
        ItemStack closeBtn = new ItemStack(Items.BARRIER);
        closeBtn.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§lЗакрыть меню (ESC)"));
        shopInv.setStack(53, closeBtn);

        player.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, playerInv, p) -> {
            return new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X6, syncId, playerInv, shopInv, 6) {
                @Override
                public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clickingPlayer) {
                    if (slotIndex >= 0 && slotIndex < 54) {
                        if (clickingPlayer instanceof ServerPlayerEntity spe) {
                            handleShopClick(spe, slotIndex);
                        }
                        this.sendContentUpdates();
                        return;
                    }
                    if (actionType == SlotActionType.QUICK_MOVE) {
                        return;
                    }
                    super.onSlotClick(slotIndex, button, actionType, clickingPlayer);
                }

                @Override
                public ItemStack quickMove(PlayerEntity player, int slot) {
                    return ItemStack.EMPTY;
                }

                @Override
                public boolean canUse(PlayerEntity player) {
                    return true;
                }
            };
        }, Text.literal("§6§l✦ Оружейная Лавка ✦")));
    }

    private void handleShopClick(ServerPlayerEntity player, int slotIndex) {
        if (slotIndex == 8 || slotIndex == 53) {
            player.closeHandledScreen();
            return;
        }

        // Category tab navigation (Row 0: slots 1..7, Row 1: slots 10..16)
        int tabIdx = -1;
        if (slotIndex >= 1 && slotIndex <= 7) {
            tabIdx = slotIndex - 1;
        } else if (slotIndex >= 10 && slotIndex <= 16) {
            tabIdx = slotIndex - 10;
        }

        if (tabIdx >= 0 && tabIdx < ShopCatalog.ShopCategory.values().length) {
            ShopCatalog.ShopCategory newCat = ShopCatalog.ShopCategory.values()[tabIdx];
            playerActiveTabs.put(player.getUuid(), newCat);
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
            openShop(player);
            return;
        }

        ShopCatalog.ShopCategory currentCat = playerActiveTabs.getOrDefault(player.getUuid(), ShopCatalog.ShopCategory.QUICK_BUY);
        Map<Integer, String> slotMap = ShopCatalog.getSlotItemMap(currentCat);
        String itemId = slotMap.get(slotIndex);
        if (itemId == null) return;

        var shopItem = ShopCatalog.findById(itemId);
        if (shopItem == null) return;

        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean tacticalEnabled = fg == null || fg.getConfig() == null || fg.getConfig().isTacticalItemsEnabled();
        if (!tacticalEnabled && !itemId.equals("golden_apple") && !itemId.equals("ender_pearl")) {
            player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            player.sendMessage(Text.literal("§c✖ Тактические предметы отключены администратором!"), true);
            return;
        }

        TeamData playerTeam = (fg != null && fg.getTeamManager() != null) ? fg.getTeamManager().getPlayerTeam(player.getUuid()) : null;

        // Upgrade-specific restrictions
        if (itemId.equals("team_forge")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.getGeneratorLevel() >= 3) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Генератор базы уже улучшен до максимального III уровня!"), true);
                return;
            }
        } else if (itemId.equals("team_alarm")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.isBaseAlarmActive()) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Сигнализация базы уже активна! Сработает при входе врага."), true);
                return;
            }
        } else if (itemId.equals("bed_fatigue_trap")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.isBedFatigueTrapActive()) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Ловушка кровати уже активна! Сработает при приближении врага."), true);
                return;
            }
        } else if (itemId.equals("team_sharpness")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.isSharpnessActive()) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Заточка клинков уже улучшена!"), true);
                return;
            }
        } else if (itemId.equals("team_protection")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.getProtectionLevel() >= 2) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Броня команды уже улучшена до максимального II уровня!"), true);
                return;
            }
        } else if (itemId.equals("team_haste")) {
            if (playerTeam == null) {
                player.sendMessage(Text.literal("§c✖ Вы должны состоять в команде для покупки улучшений!"), true);
                return;
            }
            if (playerTeam.isForgeHasteActive()) {
                player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(Text.literal("§c✖ Спешка генератора уже активна!"), true);
                return;
            }
        }

        Item priItem = getItemForCurrency(shopItem.primaryCurrency());
        int priAmount = shopItem.primaryAmount();

        Item secItem = shopItem.secondaryCurrency() != null ? getItemForCurrency(shopItem.secondaryCurrency()) : null;
        int secAmount = shopItem.secondaryAmount();

        if (countItem(player, priItem) < priAmount || (secItem != null && countItem(player, secItem) < secAmount)) {
            player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            player.sendMessage(Text.literal("§c✖ Недостаточно ресурсов для покупки §e" + shopItem.displayName() + "§c!"), true);
            return;
        }

        // Deduct currencies
        deductItem(player, priItem, priAmount);
        if (secItem != null) {
            deductItem(player, secItem, secAmount);
        }

        // Apply team upgrade or give item
        if (itemId.equals("team_forge")) {
            playerTeam.setGeneratorLevel(playerTeam.getGeneratorLevel() + 1);
            notifyTeamUpgrade(playerTeam, player, "Кузница Базы (" + playerTeam.getGeneratorLevel() + " ур.)");
        } else if (itemId.equals("team_alarm")) {
            playerTeam.setBaseAlarmActive(true);
            notifyTeamUpgrade(playerTeam, player, shopItem.displayName());
        } else if (itemId.equals("bed_fatigue_trap")) {
            playerTeam.setBedFatigueTrapActive(true);
            notifyTeamUpgrade(playerTeam, player, shopItem.displayName());
        } else if (itemId.equals("team_sharpness")) {
            playerTeam.setSharpnessActive(true);
            notifyTeamUpgrade(playerTeam, player, shopItem.displayName());
        } else if (itemId.equals("team_protection")) {
            playerTeam.setProtectionLevel(playerTeam.getProtectionLevel() + 1);
            notifyTeamUpgrade(playerTeam, player, shopItem.displayName() + " " + playerTeam.getProtectionLevel() + " ур.");
        } else if (itemId.equals("team_haste")) {
            playerTeam.setForgeHasteActive(true);
            notifyTeamUpgrade(playerTeam, player, shopItem.displayName());
        } else {
            // Create & give purchased tactical/standard item
            ItemStack purchased = createShopStack(shopItem);
            player.getInventory().offerOrDrop(purchased);
            player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
            player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.8f, 1.5f);
            player.sendMessage(Text.literal("§a✔ Куплено: §f" + shopItem.displayName()), true);
        }

        // Reopen to refresh canAfford colors and currency counters
        openShop(player);
    }

    private void notifyTeamUpgrade(TeamData team, ServerPlayerEntity buyer, String upgradeName) {
        if (team == null || buyer == null) return;
        MinecraftServer server = buyer.getServer();
        if (server == null) return;

        for (UUID memberId : team.getMembers()) {
            ServerPlayerEntity member = server.getPlayerManager().getPlayer(memberId);
            if (member != null) {
                member.playSound(SoundEvents.BLOCK_ANVIL_USE, 0.8f, 1.2f);
                member.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.4f);
                member.sendMessage(Text.literal("§a🏰 §l[Улучшение Базы] §e" + buyer.getName().getString() + " §aприобрел: §f" + upgradeName + "§a!"), false);
            }
        }
    }

    private ItemStack createDisplayItem(ShopCatalog.ShopItem shopItem, ServerPlayerEntity player) {
        ItemStack base = createShopStack(shopItem).copy();
        Item priItem = getItemForCurrency(shopItem.primaryCurrency());
        int priHave = countItem(player, priItem);
        boolean canAfford = priHave >= shopItem.primaryAmount();

        if (shopItem.secondaryCurrency() != null) {
            Item secItem = getItemForCurrency(shopItem.secondaryCurrency());
            int secHave = countItem(player, secItem);
            if (secHave < shopItem.secondaryAmount()) {
                canAfford = false;
            }
        }

        List<Text> lore = new ArrayList<>();
        lore.add(Text.literal("§7" + shopItem.description()));
        lore.add(Text.literal(""));
        StringBuilder costStr = new StringBuilder("§eСтоимость: §f" + shopItem.primaryAmount() + " " + getCurrencyName(shopItem.primaryCurrency()));
        if (shopItem.secondaryCurrency() != null) {
            costStr.append(" §f+ §f").append(shopItem.secondaryAmount()).append(" ").append(getCurrencyName(shopItem.secondaryCurrency()));
        }
        lore.add(Text.literal(costStr.toString()));
        lore.add(Text.literal(""));
        if (canAfford) {
            lore.add(Text.literal("§a▶ Нажмите ЛКМ для покупки"));
        } else {
            lore.add(Text.literal("§c✖ Недостаточно ресурсов"));
        }
        base.set(DataComponentTypes.LORE, new LoreComponent(lore));
        return base;
    }

    public static ItemStack createShopStack(ShopCatalog.ShopItem item) {
        return switch (item.id()) {
            case "golden_apple" -> new ItemStack(Items.GOLDEN_APPLE, 2);
            case "ender_pearl" -> new ItemStack(Items.ENDER_PEARL, 1);
            case "team_forge" -> {
                ItemStack stack = new ItemStack(Items.FURNACE);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lКузница Базы (Генератор)"));
                yield stack;
            }
            case "team_alarm" -> {
                ItemStack stack = new ItemStack(Items.BELL);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lСигнализация Базы"));
                yield stack;
            }
            case "bed_fatigue_trap" -> {
                ItemStack stack = new ItemStack(Items.TRIPWIRE_HOOK);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§lЛовушка Кровати"));
                yield stack;
            }
            case "team_sharpness" -> {
                ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§lЗаточка Клинков I"));
                yield stack;
            }
            case "team_protection" -> {
                ItemStack stack = new ItemStack(Items.DIAMOND_CHESTPLATE);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§lУкрепленная Броня I"));
                yield stack;
            }
            case "team_haste" -> {
                ItemStack stack = new ItemStack(Items.GOLDEN_PICKAXE);
                stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§lСпешка Генератора I"));
                yield stack;
            }
            default -> TacticalItemManager.createItem(item.id());
        };
    }

    public static Item getItemForCurrency(ShopCatalog.Currency currency) {
        return switch (currency) {
            case IRON -> Items.IRON_INGOT;
            case GOLD -> Items.GOLD_INGOT;
            case DIAMOND -> Items.DIAMOND;
            case EMERALD -> Items.EMERALD;
        };
    }

    public static String getCurrencyName(ShopCatalog.Currency currency) {
        return switch (currency) {
            case IRON -> "Железо";
            case GOLD -> "Золото";
            case DIAMOND -> "Алмазы";
            case EMERALD -> "Изумруды";
        };
    }

    public static int countItem(ServerPlayerEntity player, Item item) {
        int count = 0;
        for (ItemStack s : player.getInventory().main) {
            if (s.isOf(item)) count += s.getCount();
        }
        return count;
    }

    public static boolean deductItem(ServerPlayerEntity player, Item item, int amount) {
        if (countItem(player, item) < amount) return false;
        int remaining = amount;
        for (int i = 0; i < player.getInventory().main.size() && remaining > 0; i++) {
            ItemStack s = player.getInventory().main.get(i);
            if (s.isOf(item)) {
                int take = Math.min(s.getCount(), remaining);
                s.decrement(take);
                remaining -= take;
            }
        }
        return true;
    }
}
