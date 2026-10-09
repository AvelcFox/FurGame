package com.puffspark.furgame.shop;

import java.util.List;

/**
 * Data catalog of all tactical items available at the team base shop,
 * their costs (Iron, Gold, Diamonds, Emeralds), and tier classification.
 * Decoupled from heavy Minecraft runtime so it can be verified in headless unit tests.
 */
public class ShopCatalog {
    public enum Currency {
        IRON,
        GOLD,
        DIAMOND,
        EMERALD
    }

    public record ShopItem(
        String id,
        String displayName,
        Currency primaryCurrency,
        int primaryAmount,
        Currency secondaryCurrency,
        int secondaryAmount,
        String description
    ) {
        public ShopItem(String id, String displayName, Currency currency, int amount, String description) {
            this(id, displayName, currency, amount, null, 0, description);
        }
    }

    private static final List<ShopItem> ITEMS = List.of(
        // Tier 1: Iron
        new ShopItem("grappling_hook", "Тактический Крюк-Кошка", Currency.IRON, 12, "Подтягивает к блоку зацепа (до 18м), 8 зарядов (КД 4с)"),
        new ShopItem("frost_bomb", "Ледяная Бомба", Currency.IRON, 8, "Тушит лаву/огонь, обращает воду в лед, замораживает врагов на 2.5с (КД 8с)"),
        new ShopItem("smoke_canister", "Дымовая Шашка", Currency.IRON, 6, "Облако дыма на 12с; дает постоянную невидимость союзникам до первого действия или дастов (КД 30с)"),
        new ShopItem("launch_pad", "Штурмовой Батут", Currency.IRON, 8, "Запуск через стены и уступы без урона от падения"),
        new ShopItem("phoenix_wing", "Глайдер Феникса", Currency.IRON, 12, "Дает плавное парение и мощный рывок вперед на 8с (КД 15с)"),
        new ShopItem("fire_flask", "Огнесмесь (Молотов)", Currency.IRON, 10, "Разлив огня 4х4 на 7с для контроля проходов (КД 12с)"),
        new ShopItem("oil_flask", "Склянка со Смолой", Currency.IRON, 8, "Разливает скользкую смолу (блок прыжков), взрывается от огня (КД 10с)"),
        new ShopItem("zipline_cable", "Зиплайн-Пушка", Currency.IRON, 12, "Стреляет тросом до 25м для быстрого спуска по воздуху (КД 8с)"),
        new ShopItem("alarm_trap", "Сигнализация Базы", Currency.IRON, 4, "Бьет в набат, оповещает команду и подсвечивает врага на 10с"),
        new ShopItem("web_snare", "Паутинная Растяжка", Currency.IRON, 6, "Взрыв паутины под врагом, Замедление IV и Утомление III на 5с"),

        // Tier 2: Iron + Gold
        new ShopItem("thorn_trap", "Шипастый Капкан", Currency.IRON, 8, Currency.GOLD, 1, "Капкан: приковывает врага на 2.5с и накладывает кровотечение"),
        new ShopItem("landmine", "Противопехотная Мина", Currency.IRON, 16, Currency.GOLD, 2, "7 урона + замедление, задержка взрыва 0.6с"),
        new ShopItem("breach_charge", "Пробивной Заряд C4", Currency.GOLD, 12, "Таймер 5с писка, пробивает брешь 2х2х2"),
        new ShopItem("dust_powder", "Пыль Раскрытия (Дасты)", Currency.GOLD, 4, "Подсвечивает всех врагов в радиусе 18м на 12с, замедляет невидимых на 20% (КД 20с)"),
        new ShopItem("dust_arrow", "Стрела-Дасты (x2)", Currency.GOLD, 4, "Снимает невидимость и подсвечивает врагов в радиусе 16м на 12с"),
        new ShopItem("flashbang", "Светошумовая", Currency.GOLD, 6, "Ослепляет на 2.5с врагов, смотрящих на гранату ближе 6м (КД 10с)"),
        new ShopItem("shadow_step", "Теневой Шаг", Currency.GOLD, 6, "Мгновенный телепорт на 8м вперед сквозь препятствия (КД 12с)"),
        new ShopItem("meat_hook", "Крюк Мясника", Currency.GOLD, 8, "Притягивает врага к вам (до 16м), 3.5 урона (КД 15с)"),
        new ShopItem("ricochet_glaive", "Рикошетная Чакра", Currency.GOLD, 6, "Клинок: 5 урона и отскакивает в 2 ближайших врагов (КД 12с)"),
        new ShopItem("force_repulsor", "Кинетический Репульсор", Currency.GOLD, 8, "Ударная волна 6м, сдувает врагов в бездну (КД 16с)"),
        new ShopItem("emp_grenade", "ЭМИ-Граната", Currency.GOLD, 6, "Взрыв 7м: обезвреживает ловушки, сбивает щиты и снимает баффы (КД 15с)"),
        new ShopItem("holo_decoy", "Голо-Приманка", Currency.GOLD, 4, "Создает бегущую иллюзию игрока на 6с, отвлекая врагов (КД 20с)"),
        new ShopItem("decay_arrow", "Стрелы Разложения (x16)", Currency.GOLD, 14, "Комплект 16 стрел. Снижают лечение и регенерацию цели на 50% на 5с"),
        new ShopItem("seismic_slam", "Сейсмический Молот", Currency.GOLD, 16, "Ударная волна 8м, подброс и снятие щитов на 3с (КД 20с)"),
        new ShopItem("thunder_maul", "Громовой Молот", Currency.GOLD, 14, "Удар грома: стан на 2с по области 5.5м (включая союзников!) (КД 25с)"),
        new ShopItem("wind_dome", "Купол Ветров", Currency.GOLD, 12, "Купол 6м вокруг вас на 8с, движется вместе с вами и сдувает все стрелы (КД 25с)"),

        // Tier 3: Diamonds
        new ShopItem("vortex_grenade", "Вортекс-Граната (Black Hole)", Currency.DIAMOND, 2, "Стягивает всех врагов в центр на 3.5с (КД 20с)"),
        new ShopItem("parry_ward", "Шипастый Оберег (Терновник)", Currency.DIAMOND, 2, "Щит шипов на 9с: возвращает 80% полученного урона во врага (КД 25с)"),
        new ShopItem("silence_orb", "Сфера Безмолвия", Currency.DIAMOND, 2, "Сфера 6м на 6с: блокирует способности и тактические предметы (КД 25с)"),

        // Tier 4: Center Emeralds
        new ShopItem("golden_apple", "Золотое Яблоко (x2)", Currency.EMERALD, 2, "2 золотых яблока для боя"),
        new ShopItem("ender_pearl", "Эндер-Жемчуг", Currency.EMERALD, 3, "Телепортация на поле боя"),
        new ShopItem("swap_translocator", "Фазовый Обменник", Currency.EMERALD, 4, "Снаряд перестановки: меняет вас местами с пораженным врагом! (КД 20с)"),
        new ShopItem("healing_totem", "Тотем Исцеления", Currency.EMERALD, 3, "Тотем на 12с: восстанавливает здоровье союзникам в радиусе 6м раз в секунду"),
        new ShopItem("orbital_strike", "Орбитальный Удар (Sunstrike)", Currency.EMERALD, 4, "Солнечный луч 5м: 9 урона и огонь без разрушения блоков базы (КД 20с)"),
        new ShopItem("bloodlust_flask", "Эликсир Берсерка", Currency.EMERALD, 3, "Скорость III, Сила II, Спешка II на 8с, потеря HP и запрет лечения (КД 30с)"),
        new ShopItem("phase_anchor", "Квантовый Фазовый Маяк", Currency.EMERALD, 5, "Элитный маяк: телепорт к точке установки из любой точки, очищение дебафов, взрыв на месте ухода, +4 золотых сердца"),

        // Base & Bed Upgrades (Purchased per team)
        new ShopItem("team_forge", "Кузница Базы (Генератор)", Currency.DIAMOND, 4, "Открывает и прокачивает автоматический генератор железа и золота на базе (до 3 ур.)"),
        new ShopItem("team_alarm", "Сигнализация Базы", Currency.DIAMOND, 1, "Бьет в набат и подсвечивает врага при входе на базу. Одноразовая до активации!"),
        new ShopItem("bed_fatigue_trap", "Ловушка Кровати", Currency.DIAMOND, 2, "Накладывает Утомление III на врага ближе 10м к кровати. Одноразовая до активации!"),
        new ShopItem("team_sharpness", "Заточка Клинков", Currency.DIAMOND, 4, "Постоянная Острота I на все мечи для всей команды"),
        new ShopItem("team_protection", "Укрепленная Броня", Currency.DIAMOND, 2, "Постоянная Защита на всю броню команды (до 2 ур.)"),

        // 32 New Items [BETA]
        // Tier 1: Iron
        new ShopItem("return_seed", "Семя Возвращения [BETA]", Currency.IRON, 8, "Точка возврата на 30с. Телепорт назад (до 20м), +2 HP"),
        new ShopItem("scout_firefly", "Светлячок-Разведчик [BETA]", Currency.IRON, 6, "Летит на 12м, освещает путь и подсвечивает ловушки на 8с"),
        new ShopItem("respite_crystal", "Кристалл Передышки [BETA]", Currency.IRON, 10, "Каст 3с без движения: +4 HP (прерывается уроном)"),
        new ShopItem("runic_patch", "Руническая Заплатка [BETA]", Currency.IRON, 8, "Щит поглощения 4 HP на 4 секунды"),
        new ShopItem("vigor_shroom", "Гриб Бодрости [BETA]", Currency.IRON, 6, "Снимает замедление/утомление, дает Скорость I на 4с"),
        new ShopItem("trail_compass", "Компас Обратного Следа [BETA]", Currency.IRON, 5, "Указывает направление на атаковавшего врага на 10с"),
        new ShopItem("anchor_stone", "Камень Якоря [BETA]", Currency.IRON, 10, "Снижает отбрасывание на 70% на 3 секунды"),
        new ShopItem("pocket_barricade", "Карманная Баррикада [BETA]", Currency.IRON, 12, "Создает 3 блока укрытия перед вами на 20с"),

        // Tier 2: Gold
        new ShopItem("sapper_beetle", "Жук-Сапёр [BETA]", Currency.GOLD, 5, "Ползет на 8м и обезвреживает 1 мину/ловушку врага"),
        new ShopItem("tempo_hourglass", "Песочные Часы Темпа [BETA]", Currency.GOLD, 6, "Спешка I и быстрое использование предметов на 5с"),
        new ShopItem("warning_bell", "Колокол Тревоги [BETA]", Currency.GOLD, 4, "Звонит и оповещает команду при враге ближе 6м"),
        new ShopItem("diversion_mirror", "Зеркало Отвода [BETA]", Currency.GOLD, 7, "Зеркальная иллюзия на 2с и рывок (КД 20с)"),
        new ShopItem("thorn_seed", "Семя Шипов [BETA]", Currency.GOLD, 6, "Колючие заросли 3х3 на 12с (1 урона/с и замедление)"),
        new ShopItem("second_wind_spark", "Искра Второго Дыхания [BETA]", Currency.GOLD, 8, "При получении урона дает Скорость II и реген на 2с"),
        new ShopItem("magnetic_disk", "Магнитный Диск [BETA]", Currency.GOLD, 7, "Притягивает выпавшие ресурсы в 5м (КД 15с)"),
        new ShopItem("light_step_elixir", "Эликсир Лёгкого Шага [BETA]", Currency.GOLD, 6, "6с бесшумного бега, игнор замедления и защита от падений"),

        // Tier 3: Diamonds
        new ShopItem("portable_barrier", "Переносной Барьер [BETA]", Currency.DIAMOND, 3, "Защитная стена 3х3 на 6 секунд"),
        new ShopItem("phase_lantern", "Фазовый Фонарь [BETA]", Currency.DIAMOND, 2, "Подсвечивает вражеские блоки в 10м на 5с (КД 25с)"),
        new ShopItem("discharge_cell", "Разрядный Накопитель [BETA]", Currency.DIAMOND, 3, "Кинетический разряд: +2 урона и сильный толчок"),
        new ShopItem("last_chance_flower", "Цветок Последнего Шанса [BETA]", Currency.DIAMOND, 4, "При <25% HP: лечит 3 HP, очищает slow и дает стойкость"),
        new ShopItem("courier_drone", "Дрон-Курьер [BETA]", Currency.DIAMOND, 3, "Отправляет до 8 ресурсов в сундук базы (до 25м)"),
        new ShopItem("stability_crystal", "Кристалл Устойчивости [BETA]", Currency.DIAMOND, 2, "Иммунитет к замедлениям и отбрасыванию на 5с"),
        new ShopItem("camouflaging_seed", "Семя Маскировки [BETA]", Currency.DIAMOND, 2, "Маскирует под окружение на 15с при неподвижности"),
        new ShopItem("hunter_chronometer", "Хронометр Охотника [BETA]", Currency.DIAMOND, 2, "Показывает таймеры ловушек и щитов в 12м (КД 25с)"),

        // Tier 4: Center Emeralds
        new ShopItem("squad_heart", "Сердце Отряда [BETA]", Currency.EMERALD, 3, "Аура лечения 2 HP/с союзникам в 6м на 8с"),
        new ShopItem("phoenix_egg", "Яйцо Феникса [BETA]", Currency.EMERALD, 3, "Тотем 20с: союзники получают Скорость II при возрождении"),
        new ShopItem("rewind_sigil", "Печать Отката [BETA]", Currency.EMERALD, 2, "Снимает все дебаффы, полученные за последние 3с"),
        new ShopItem("shelter_tree", "Древо Убежища [BETA]", Currency.EMERALD, 4, "Купол убежища 10с с регенерацией союзников"),
        new ShopItem("observer_mask", "Маска Наблюдателя [BETA]", Currency.EMERALD, 2, "Показывает точное HP видимых врагов на 8с (КД 20с)"),
        new ShopItem("portable_portal", "Портативный Портал [BETA]", Currency.EMERALD, 4, "Связывает 2 портальных узла до 12м на 10с"),
        new ShopItem("last_stand_ward", "Оберег Последнего Рубежа [BETA]", Currency.EMERALD, 2, "80% защиты от отбрасывания и 4 золотых сердца на 6с"),
        new ShopItem("recall_beacon", "Маяк Возвращения [BETA]", Currency.EMERALD, 3, "Полевой маяк на 30с: союзник может телепортироваться на базу")
    );

    public static List<ShopItem> getAllItems() {
        return ITEMS;
    }

    public static ShopItem findById(String id) {
        for (ShopItem item : ITEMS) {
            if (item.id().equalsIgnoreCase(id)) {
                return item;
            }
        }
        return null;
    }

    public enum ShopCategory {
        QUICK_BUY("⭐ Быстрый доступ", "nether_star", List.of(
            "grappling_hook", "launch_pad", "breach_charge", "phoenix_wing", "meat_hook", "force_repulsor",
            "dust_powder", "parry_ward", "shadow_step", "swap_translocator", "golden_apple", "phase_anchor",
            "return_seed", "runic_patch", "sapper_beetle", "last_chance_flower"
        )),
        MOBILITY("🪶 Мобильность", "feather", List.of(
            "grappling_hook", "launch_pad", "smoke_canister", "phoenix_wing", "shadow_step", "zipline_cable",
            "return_seed", "light_step_elixir", "diversion_mirror", "portable_portal", "recall_beacon"
        )),
        COMBAT("⚔ Оружие и Стрелы", "iron_sword", List.of(
            "dust_powder", "decay_arrow", "flashbang", "frost_bomb", "seismic_slam", "thunder_maul", "emp_grenade",
            "meat_hook", "ricochet_glaive", "force_repulsor", "discharge_cell", "second_wind_spark", "last_chance_flower",
            "rewind_sigil", "runic_patch", "vigor_shroom", "anchor_stone", "stability_crystal"
        )),
        SIEGE("💣 Осада и Взрывчатка", "tnt", List.of(
            "breach_charge", "fire_flask", "seismic_slam", "landmine", "emp_grenade", "oil_flask",
            "pocket_barricade", "sapper_beetle", "portable_barrier", "tempo_hourglass", "courier_drone"
        )),
        DEFENSE("🛡 Ловушки и Оборона", "shield", List.of(
            "web_snare", "thorn_trap", "landmine", "wind_dome", "parry_ward", "vortex_grenade", "holo_decoy",
            "oil_flask", "silence_orb", "scout_firefly", "warning_bell", "thorn_seed", "phase_lantern",
            "hunter_chronometer", "camouflaging_seed", "respite_crystal", "trail_compass"
        )),
        UPGRADES("🏰 Улучшения Базы", "anvil", List.of(
            "team_forge", "team_alarm", "bed_fatigue_trap", "team_sharpness", "team_protection"
        )),
        CENTER("💎 Реликвии Центра", "emerald", List.of(
            "golden_apple", "ender_pearl", "swap_translocator", "healing_totem", "orbital_strike", "bloodlust_flask",
            "phase_anchor", "squad_heart", "phoenix_egg", "rewind_sigil", "shelter_tree", "observer_mask",
            "portable_portal", "last_stand_ward", "recall_beacon", "magnetic_disk"
        ));

        private final String displayName;
        private final String iconId;
        private final List<String> itemIds;

        ShopCategory(String displayName, String iconId, List<String> itemIds) {
            this.displayName = displayName;
            this.iconId = iconId;
            this.itemIds = itemIds;
        }

        public String getDisplayName() { return displayName; }
        public String getIconId() { return iconId; }
        public List<String> getItemIds() { return itemIds; }
    }

    public static java.util.Map<Integer, String> getSlotItemMap(ShopCategory category) {
        java.util.Map<Integer, String> map = new java.util.LinkedHashMap<>();
        List<String> items = category.getItemIds();
        int total = items.size();

        int row1Count = Math.min(total, 7);
        int row1Offset = (7 - row1Count) / 2;
        for (int i = 0; i < row1Count; i++) {
            map.put(19 + row1Offset + i, items.get(i));
        }

        if (total > 7) {
            int row2Count = Math.min(total - 7, 7);
            int row2Offset = (7 - row2Count) / 2;
            for (int i = 0; i < row2Count; i++) {
                map.put(28 + row2Offset + i, items.get(7 + i));
            }
        }

        if (total > 14) {
            int row3Count = Math.min(total - 14, 7);
            int row3Offset = (7 - row3Count) / 2;
            for (int i = 0; i < row3Count; i++) {
                map.put(37 + row3Offset + i, items.get(14 + i));
            }
        }

        return map;
    }
}
