package com.puffspark.furgame.lobby;

import com.puffspark.furgame.race.FurryRace;
import com.puffspark.furgame.race.RaceArtifactManager;
import com.puffspark.furgame.race.RaceManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.*;

/**
 * Manages Bedwars/Hypixel-style interactive GUI menus in the Lobby:
 * - Race Selector GUI: 8 Furry Races with their artifact icons, stats, passives, and actives.
 * - Team Selector GUI: 8 colored teams with current rosters and occupancy (0/4).
 * - Lobby interactive quick-access items given upon joining the lobby world.
 */
public class LobbyGuiManager {
    public static final String TAG_LOBBY_ITEM = "furgame_lobby_item";

    private final RaceManager raceManager;
    private final TeamManager teamManager;

    public LobbyGuiManager(RaceManager raceManager, TeamManager teamManager) {
        this.raceManager = raceManager;
        this.teamManager = teamManager;
    }

    // -------------------------------------------------------------
    // Lobby Items
    // -------------------------------------------------------------

    public static ItemStack createRaceSelectorItem() {
        ItemStack stack = new ItemStack(Items.NETHER_STAR);
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lВыбор Расы §7(ПКМ)"));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("§7Нажмите ПКМ, чтобы открыть"),
                Text.literal("§7меню выбора вашей Фурри Расы!"),
                Text.literal("§8[Предмет Лобби]")
        )));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createTeamSelectorItem() {
        ItemStack stack = new ItemStack(Items.COMPASS);
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§lВыбор Команды §7(ПКМ)"));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("§7Нажмите ПКМ, чтобы выбрать"),
                Text.literal("§7свою команду на матч!"),
                Text.literal("§8[Предмет Лобби]")
        )));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createInfoBookItem() {
        ItemStack stack = new ItemStack(Items.BOOK);
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§lИнформация о Матче §7(ПКМ)"));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("§7Фаза Подготовки: 45 минут (добыча в секторе)"),
                Text.literal("§7Фаза Войны: падение барьеров и битва за кровати"),
                Text.literal("§7Центральный Алтарь: пробуждается в Войне"),
                Text.literal("§8[Предмет Лобби]")
        )));
        return stack;
    }

    public static boolean isLobbyItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var lore = stack.get(DataComponentTypes.LORE);
        if (lore != null) {
            for (Text line : lore.lines()) {
                if (line.getString().contains("[Предмет Лобби]")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean hasLobbyItems(ServerPlayerEntity player) {
        if (player == null) return false;
        var inv = player.getInventory();
        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean racesEnabled = fg == null || fg.getConfig() == null || fg.getConfig().isRacesEnabled();
        if (racesEnabled && !isLobbyItem(inv.getStack(0))) {
            return false;
        }
        if (!isLobbyItem(inv.getStack(4))) {
            return false;
        }
        if (!isLobbyItem(inv.getStack(8))) {
            return false;
        }
        return true;
    }

    public void giveLobbyItems(ServerPlayerEntity player) {
        if (player == null) return;
        var inv = player.getInventory();
        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean racesEnabled = fg == null || fg.getConfig() == null || fg.getConfig().isRacesEnabled();
        if (racesEnabled) {
            inv.setStack(0, createRaceSelectorItem());
        }
        inv.setStack(4, createTeamSelectorItem());
        inv.setStack(8, createInfoBookItem());
        inv.markDirty();
        player.playerScreenHandler.syncState();
        player.currentScreenHandler.syncState();
    }

    public static void clearLobbyItems(ServerPlayerEntity player) {
        if (player == null) return;
        var inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (isLobbyItem(inv.getStack(i))) {
                inv.setStack(i, ItemStack.EMPTY);
            }
        }
        inv.markDirty();
        player.currentScreenHandler.sendContentUpdates();
    }

    // -------------------------------------------------------------
    // Race Selector GUI (9x6 = 54 slots)
    // -------------------------------------------------------------

    private static final Map<Integer, FurryRace> RACE_SLOTS = new LinkedHashMap<>();
    static {
        // Row 1 (slots 10..17): 8 Base Races
        RACE_SLOTS.put(10, FurryRace.FOX);
        RACE_SLOTS.put(11, FurryRace.WOLF);
        RACE_SLOTS.put(12, FurryRace.CAT);
        RACE_SLOTS.put(13, FurryRace.BEAR);
        RACE_SLOTS.put(14, FurryRace.RABBIT);
        RACE_SLOTS.put(15, FurryRace.DRAGON);
        RACE_SLOTS.put(16, FurryRace.RACCOON);
        RACE_SLOTS.put(17, FurryRace.DEER);

        // Row 2 (slots 19..26): 8 Beta Races (Batch 1)
        RACE_SLOTS.put(19, FurryRace.ARCTIC_FOX);
        RACE_SLOTS.put(20, FurryRace.CROW);
        RACE_SLOTS.put(21, FurryRace.BADGER);
        RACE_SLOTS.put(22, FurryRace.GOAT);
        RACE_SLOTS.put(23, FurryRace.BEAVER);
        RACE_SLOTS.put(24, FurryRace.BAT);
        RACE_SLOTS.put(25, FurryRace.OTTER);
        RACE_SLOTS.put(26, FurryRace.LYNX);

        // Row 3 (slots 28..35): 8 Beta Races (Batch 2)
        RACE_SLOTS.put(28, FurryRace.TURTLE);
        RACE_SLOTS.put(29, FurryRace.OWL);
        RACE_SLOTS.put(30, FurryRace.SPIDER);
        RACE_SLOTS.put(31, FurryRace.SNAKE);
        RACE_SLOTS.put(32, FurryRace.BOAR);
        RACE_SLOTS.put(33, FurryRace.BEE);
        RACE_SLOTS.put(34, FurryRace.SKUNK);
        RACE_SLOTS.put(35, FurryRace.PANDA);
    }

    public void openRaceSelector(ServerPlayerEntity player) {
        com.puffspark.furgame.FurGameServer fg = com.puffspark.furgame.FurGameServer.getInstance();
        boolean racesEnabled = fg == null || fg.getConfig() == null || fg.getConfig().isRacesEnabled();
        if (!racesEnabled) {
            player.sendMessage(Text.literal("§cВыбор рас отключен администратором на этом матче!"), false);
            return;
        }

        SimpleInventory inv = new SimpleInventory(54);

        // Fill background with gray glass
        ItemStack bg = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        bg.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));
        for (int i = 0; i < 54; i++) {
            inv.setStack(i, bg.copy());
        }

        // Header framing (Row 0)
        ItemStack goldBlock = new ItemStack(Items.GOLD_BLOCK);
        goldBlock.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§l✦ РАСЫ ✦"));
        inv.setStack(0, goldBlock);
        inv.setStack(8, goldBlock.copy());

        ItemStack goldGlass = new ItemStack(Items.YELLOW_STAINED_GLASS_PANE);
        goldGlass.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§l✦ ВЫБОР ФУРРИ РАСЫ (24 КЛАССА) ✦"));
        for (int c = 1; c <= 7; c++) {
            inv.setStack(c, goldGlass.copy());
        }

        // Borders & Spacers (Dark glass)
        ItemStack darkPane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
        darkPane.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));
        int[] darkSlots = {
            9, 18, 27, 36, 37, 38, 39, 41, 42, 43, 44,
            46, 47, 48, 50, 51, 52
        };
        for (int slot : darkSlots) {
            inv.setStack(slot, darkPane.copy());
        }

        ItemStack banner = new ItemStack(Items.LIGHT_BLUE_STAINED_GLASS_PANE);
        banner.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§l✦ 24 СБАЛАНСИРОВАННЫЕ РАСЫ FURGAME ✦"));
        inv.setStack(40, banner);

        FurryRace currentRace = (raceManager != null) ? raceManager.getPlayerRace(player.getUuid()) : null;

        for (var entry : RACE_SLOTS.entrySet()) {
            int slot = entry.getKey();
            FurryRace race = entry.getValue();
            boolean isCurrent = race == currentRace;

            Item item = RaceArtifactManager.getArtifactItemForRace(race);
            ItemStack icon = new ItemStack(item);
            icon.set(DataComponentTypes.CUSTOM_NAME, Text.literal(race.getFormattedName() + (isCurrent ? " §a§l[ВЫБРАНА]" : "")));

            List<Text> lore = new ArrayList<>();
            lore.add(Text.literal("§7" + race.getDescription()));
            lore.add(Text.literal(""));
            lore.add(Text.literal("§b❤ Здоровье: §f" + ((int) race.getMaxHealth()) + " HP (" + ((int) race.getMaxHealth() / 2) + " сердец)"));
            lore.add(Text.literal("§e⚡ Способность: §f" + race.getAbilityName() + " §7(" + race.getAbilityCooldownSeconds() + "с)"));
            lore.add(Text.literal("   §7" + race.getAbilityDescription()));
            lore.add(Text.literal("§c⚠ Дебафф: §f" + race.getDebuffName() + " §7(" + race.getDebuffDescription() + ")"));
            lore.add(Text.literal(""));

            if (isCurrent) {
                lore.add(Text.literal("§a✔ Ваша текущая раса"));
                icon.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            } else {
                lore.add(Text.literal("§e▶ Нажмите ЛКМ, чтобы выбрать эту расу"));
            }

            icon.set(DataComponentTypes.LORE, new LoreComponent(lore));
            inv.setStack(slot, icon);
        }

        // Row 5: Navigation & Info
        ItemStack infoBook = new ItemStack(Items.BOOK);
        infoBook.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§lО Расах и Способностях"));
        infoBook.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Каждая раса имеет свои уникальные атрибуты,"),
            Text.literal("§7пассивные эффекты, активную способность"),
            Text.literal("§7и балансировочную слабость."),
            Text.literal("§7Способность активируется на [ПКМ] или клавишу ['F'].")
        )));
        inv.setStack(45, infoBook);

        ItemStack closeBtn = new ItemStack(Items.BARRIER);
        closeBtn.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§lЗакрыть меню (ESC)"));
        inv.setStack(49, closeBtn);

        ItemStack toTeams = new ItemStack(Items.COMPASS);
        toTeams.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§lВыбор Команды §7(Перейти)"));
        toTeams.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Нажмите, чтобы открыть меню"),
            Text.literal("§7выбора команды на матч"),
            Text.literal("§e▶ Нажмите ЛКМ")
        )));
        inv.setStack(53, toTeams);

        player.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, playerInv, p) -> {
            return new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X6, syncId, playerInv, inv, 6) {
                @Override
                public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clickingPlayer) {
                    if (slotIndex >= 0 && slotIndex < 54) {
                        if (clickingPlayer instanceof ServerPlayerEntity spe) {
                            if (slotIndex == 49) {
                                spe.closeHandledScreen();
                                return;
                            }
                            if (slotIndex == 53) {
                                openTeamSelector(spe);
                                return;
                            }
                            FurryRace chosen = RACE_SLOTS.get(slotIndex);
                            if (chosen != null) {
                                selectRace(spe, chosen);
                            }
                        }
                        this.sendContentUpdates();
                        return;
                    }
                    if (actionType == SlotActionType.QUICK_MOVE) return;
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
        }, Text.literal("§6§l✦ Выберите свою Фурри Расу ✦")));
    }

    private void selectRace(ServerPlayerEntity player, FurryRace race) {
        if (raceManager == null) return;
        raceManager.setPlayerRace(player.getUuid(), race);
        player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.2f, 1.2f);
        player.sendMessage(Text.literal("§a✔ Вы успешно выбрали расу: " + race.getFormattedName()), true);
        openRaceSelector(player); // refresh selection
    }

    // -------------------------------------------------------------
    // Team Selector GUI (9x6 = 54 slots)
    // -------------------------------------------------------------

    private static final Map<Integer, Integer> TEAM_SLOTS = new LinkedHashMap<>();
    static {
        TEAM_SLOTS.put(19, 0); // team_1
        TEAM_SLOTS.put(21, 1); // team_2
        TEAM_SLOTS.put(23, 2); // team_3
        TEAM_SLOTS.put(25, 3); // team_4
        TEAM_SLOTS.put(28, 4); // team_5
        TEAM_SLOTS.put(30, 5); // team_6
        TEAM_SLOTS.put(32, 6); // team_7
        TEAM_SLOTS.put(34, 7); // team_8
    }

    private static final Item[] TEAM_WOOLS = {
            Items.RED_WOOL, Items.BLUE_WOOL, Items.LIME_WOOL, Items.YELLOW_WOOL,
            Items.ORANGE_WOOL, Items.PURPLE_WOOL, Items.CYAN_WOOL, Items.MAGENTA_WOOL
    };

    public static String getOccupancyBar(int current, int max) {
        StringBuilder sb = new StringBuilder("§8[");
        for (int i = 0; i < max; i++) {
            if (i < current) {
                sb.append("§a■");
            } else {
                sb.append("§7□");
            }
        }
        sb.append("§8]");
        return sb.toString();
    }

    public void openTeamSelector(ServerPlayerEntity player) {
        if (teamManager == null) return;
        SimpleInventory inv = new SimpleInventory(54);

        ItemStack bg = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        bg.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));
        for (int i = 0; i < 54; i++) {
            inv.setStack(i, bg.copy());
        }

        // Header framing (Row 0)
        ItemStack lapisBlock = new ItemStack(Items.LAPIS_BLOCK);
        lapisBlock.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§l✦ КОМАНДЫ ✦"));
        inv.setStack(0, lapisBlock);
        inv.setStack(8, lapisBlock.copy());

        ItemStack blueGlass = new ItemStack(Items.LIGHT_BLUE_STAINED_GLASS_PANE);
        blueGlass.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b§l✦ ВЫБОР КОМАНДЫ ✦"));
        for (int c = 1; c <= 7; c++) {
            inv.setStack(c, blueGlass.copy());
        }

        // Borders & Spacers (Dark glass)
        ItemStack darkPane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
        darkPane.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§7 "));
        int[] darkSlots = {
            9, 17, 18, 20, 22, 24, 26,
            27, 29, 31, 33, 35, 36, 44,
            46, 47, 48, 50, 52
        };
        for (int slot : darkSlots) {
            inv.setStack(slot, darkPane.copy());
        }

        TeamData myTeam = teamManager.getPlayerTeam(player.getUuid());

        for (var entry : TEAM_SLOTS.entrySet()) {
            int slot = entry.getKey();
            int teamIndex = entry.getValue();
            String teamId = "team_" + (teamIndex + 1);
            TeamData team = teamManager.getTeam(teamId);
            if (team == null) continue;

            Item wool = (teamIndex >= 0 && teamIndex < TEAM_WOOLS.length) ? TEAM_WOOLS[teamIndex] : Items.WHITE_WOOL;
            ItemStack icon = new ItemStack(wool);

            boolean isCurrent = myTeam != null && myTeam.getId().equals(team.getId());
            int memberCount = team.getMembers().size();
            boolean isFull = memberCount >= 4;

            icon.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§l" + team.getDisplayName() + (isCurrent ? " §a§l[ВЫ В КОМАНДЕ]" : "")));

            List<Text> lore = new ArrayList<>();
            lore.add(Text.literal("§7Игроков: §e" + memberCount + "§7/§e4 " + getOccupancyBar(memberCount, 4)));
            lore.add(Text.literal("§7Участники отряда:"));
            if (team.getMembers().isEmpty()) {
                lore.add(Text.literal("  §8(пока никого нет, будьте первым!)"));
            } else {
                for (UUID memberUuid : team.getMembers()) {
                    var srv = player.getServer();
                    var memberPlayer = srv != null ? srv.getPlayerManager().getPlayer(memberUuid) : null;
                    String memberName = memberPlayer != null ? memberPlayer.getName().getString() : memberUuid.toString().substring(0, 8);
                    lore.add(Text.literal("  §f• " + memberName));
                }
            }
            lore.add(Text.literal(""));

            if (isCurrent) {
                lore.add(Text.literal("§a✔ Вы состоите в этой команде"));
                icon.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            } else if (isFull) {
                lore.add(Text.literal("§c✖ Команда заполнена (4/4)"));
            } else {
                lore.add(Text.literal("§e▶ Нажмите ЛКМ для присоединения"));
            }

            icon.set(DataComponentTypes.LORE, new LoreComponent(lore));
            inv.setStack(slot, icon);
        }

        // Row 5: Navigation & Controls
        ItemStack infoBook = new ItemStack(Items.BOOK);
        infoBook.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§lО Командах и Базах"));
        infoBook.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Каждая команда обороняет свою кровать на базе."),
            Text.literal("§7В Фазе Войны уничтожайте кровати соперников!"),
            Text.literal("§7Максимальный размер команды: 4 игрока.")
        )));
        inv.setStack(45, infoBook);

        ItemStack closeBtn = new ItemStack(Items.BARRIER);
        closeBtn.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§c§lЗакрыть меню (ESC)"));
        inv.setStack(49, closeBtn);

        ItemStack randomBtn = new ItemStack(Items.FIREWORK_ROCKET);
        randomBtn.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§e§l🎲 Случайный выбор команды"));
        randomBtn.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Нажмите для автоматического распределения"),
            Text.literal("§7в команду с наименьшим числом участников"),
            Text.literal("§e▶ Нажмите ЛКМ")
        )));
        inv.setStack(51, randomBtn);

        ItemStack toRaces = new ItemStack(Items.NETHER_STAR);
        toRaces.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§6§lВыбор Расы §7(Перейти)"));
        toRaces.set(DataComponentTypes.LORE, new LoreComponent(List.of(
            Text.literal("§7Нажмите, чтобы открыть меню"),
            Text.literal("§7выбора расы персонажа"),
            Text.literal("§e▶ Нажмите ЛКМ")
        )));
        inv.setStack(53, toRaces);

        player.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, playerInv, p) -> {
            return new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X6, syncId, playerInv, inv, 6) {
                @Override
                public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clickingPlayer) {
                    if (slotIndex >= 0 && slotIndex < 54) {
                        if (clickingPlayer instanceof ServerPlayerEntity spe) {
                            if (slotIndex == 49) {
                                spe.closeHandledScreen();
                                return;
                            }
                            if (slotIndex == 51) {
                                joinRandomTeam(spe);
                                return;
                            }
                            if (slotIndex == 53) {
                                openRaceSelector(spe);
                                return;
                            }
                            Integer teamIndex = TEAM_SLOTS.get(slotIndex);
                            if (teamIndex != null) {
                                joinTeamFromGui(spe, "team_" + (teamIndex + 1));
                            }
                        }
                        this.sendContentUpdates();
                        return;
                    }
                    if (actionType == SlotActionType.QUICK_MOVE) return;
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
        }, Text.literal("§b§l✦ Выберите свою Команду ✦")));
    }

    private void joinRandomTeam(ServerPlayerEntity player) {
        if (teamManager == null) return;
        TeamData bestTeam = null;
        int minCount = 4;
        for (int i = 0; i < 8; i++) {
            TeamData t = teamManager.getTeam("team_" + (i + 1));
            if (t != null && t.getMembers().size() < minCount) {
                minCount = t.getMembers().size();
                bestTeam = t;
            }
        }
        if (bestTeam != null) {
            joinTeamFromGui(player, bestTeam.getId());
        } else {
            player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            player.sendMessage(Text.literal("§c✖ Все команды уже заполнены!"), true);
        }
    }

    private void joinTeamFromGui(ServerPlayerEntity player, String teamId) {
        if (teamManager == null) return;
        TeamData team = teamManager.getTeam(teamId);
        if (team == null) return;

        TeamData current = teamManager.getPlayerTeam(player.getUuid());
        if (current != null && current.getId().equals(teamId)) {
            player.sendMessage(Text.literal("§a✔ Вы уже состоите в команде " + team.getDisplayName()), true);
            return;
        }

        if (team.getMembers().size() >= 4) {
            player.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            player.sendMessage(Text.literal("§c✖ Команда " + team.getDisplayName() + " заполнена!"), true);
            return;
        }

        teamManager.joinTeam(teamId, player.getUuid());
        player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.0f, 1.4f);
        player.sendMessage(Text.literal("§a✔ Вы вступили в команду: §l" + team.getDisplayName()), true);
        openTeamSelector(player); // refresh
    }

    public void showMatchGuide(ServerPlayerEntity player) {
        if (player == null) return;
        player.playSound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0f, 1.0f);
        player.sendMessage(Text.literal("§6§l═══════════ ПРАВИЛА И РУКОВОДСТВО МАТЧА ═══════════"));
        player.sendMessage(Text.literal("§e1. Фаза Подготовки (45 мин): §fБарьеры разделяют сектора. Добывайте ресурсы, покупайте снаряжение у Оружейника на базе!"));
        player.sendMessage(Text.literal("§e2. Свиток Возвращения (слот 17): §fТелепортация на базу при удержании или клике в инвентаре (6с каст)."));
        player.sendMessage(Text.literal("§e3. Глиф Укрепления (слот 16): §fДает неуязвимость вашей кровати на 25 секунд."));
        player.sendMessage(Text.literal("§e4. Фаза Войны: §fБарьеры падают! Ломайте кровати врагов. При живой кровати возрождение работает, при разбитой — окончательная смерть!"));
        player.sendMessage(Text.literal("§e5. Центральный Алтарь: §fВ центре карты во время Войны генерируются ценные изумруды с голографическим таймером."));
        player.sendMessage(Text.literal("§6§l══════════════════════════════════════════════════"));
    }
}
