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
        new ShopItem("respite_crystal", "Кристалл Передышки [BETA]", Currency.IRON, 8, "Каст 3с без движения: +4 HP (прерывается уроном)"),
        new ShopItem("runic_patch", "Руническая Заплатка [BETA]", Currency.IRON, 8, "Щит поглощения 4 HP на 4 секунды"),
        new ShopItem("vigor_shroom", "Гриб Бодрости [BETA]", Currency.IRON, 6, "Снимает замедление/утомление, дает Скорость I на 4с"),
        new ShopItem("trail_compass", "Компас Обратного Следа [BETA]", Currency.IRON, 5, "Указывает направление на атаковавшего врага на 10с"),
        new ShopItem("anchor_stone", "Камень Якоря [BETA]", Currency.IRON, 8, "Снижает отбрасывание на 70% на 3 секунды"),
        new ShopItem("pocket_barricade", "Карманная Баррикада [BETA]", Currency.IRON, 8, "Создает 3 блока укрытия перед вами на 20с"),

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
        new ShopItem("rewind_sigil", "Печать Отката [BETA]", Currency.EMERALD, 3, "Снимает все дебаффы, полученные за последние 3с"),
        new ShopItem("shelter_tree", "Древо Убежища [BETA]", Currency.EMERALD, 4, "Купол убежища 10с с регенерацией союзников"),
        new ShopItem("observer_mask", "Маска Наблюдателя [BETA]", Currency.EMERALD, 3, "Показывает точное HP видимых врагов на 8с (КД 20с)"),
        new ShopItem("portable_portal", "Портативный Портал [BETA]", Currency.EMERALD, 4, "Связывает 2 портальных узла до 12м на 10с"),
        new ShopItem("last_stand_ward", "Оберег Последнего Рубежа [BETA]", Currency.EMERALD, 3, "80% защиты от отбрасывания и 4 золотых сердца на 6с"),
        new ShopItem("recall_beacon", "Маяк Возвращения [BETA]", Currency.EMERALD, 3, "Полевой маяк на 30с: союзник может телепортироваться на базу"),

        // Brand New Tactical Items (Batch 2) [BETA]
        // Tier 1 (Iron)
        new ShopItem("soft_feather", "Мягкое Перо [BETA]", Currency.IRON, 4, "Снижает урон от следующего падения на 50% в течение 10с"),
        new ShopItem("bandage_pack", "Бинтовой Набор [BETA]", Currency.IRON, 6, "Восстанавливает 2 HP в течение 4с вне боя"),
        new ShopItem("rebound_stone", "Камень Отскока [BETA]", Currency.IRON, 5, "При падении с высоты отскакивает на 2 блока вверх"),
        new ShopItem("emergency_bridge", "Экстренный Мост [BETA]", Currency.IRON, 8, "Создает временную дорожку из 4 блоков шерсти на 8с"),
        new ShopItem("signal_flare", "Сигнальная Ракета [BETA]", Currency.IRON, 4, "Подсвечивает врагов в радиусе 10м на 4с"),
        new ShopItem("tracker_chalk", "Маркировочный Мел [BETA]", Currency.IRON, 4, "Оставляет светящийся след за врагом в течение 6с"),
        new ShopItem("trap_jammer", "Глушилка Ловушек [BETA]", Currency.IRON, 6, "Временно отключает обнаруженную ловушку на 8с"),
        new ShopItem("folding_shelter", "Складное Укрытие [BETA]", Currency.IRON, 6, "Устанавливает защитный щит из 2 блоков на 10с"),
        new ShopItem("dash_tonic", "Тоник Рывка [BETA]", Currency.IRON, 6, "Дает импульс вперед на 3 блока и Скорость I на 2с"),
        new ShopItem("sticky_gel", "Липкий Гель [BETA]", Currency.IRON, 5, "Замедляет наступившего врага на 20% на 3с"),
        new ShopItem("quench_powder", "Огнетушащий Порошок [BETA]", Currency.IRON, 4, "Мгновенно тушит горение в радиусе 3м"),
        new ShopItem("cushion_pad", "Амортизирующая Подушка [BETA]", Currency.IRON, 5, "Полностью гасит урон от падения для 1 прыжка"),
        new ShopItem("mimic_block", "Блок-Обманка [BETA]", Currency.IRON, 4, "Устанавливает фальшивый блок, исчезающий при контакте"),
        new ShopItem("resource_collector", "Сборщик Ресурсов [BETA]", Currency.IRON, 7, "Автоматически подбирает выпавшие ресурсы в 4м на 8с"),
        new ShopItem("spring_trap", "Пружинный Капкан [BETA]", Currency.IRON, 5, "Подбрасывает наступившего врага на 3 блока вверх"),

        // Tier 2 (Gold)
        new ShopItem("tracker_dart", "Следящий Дротик [BETA]", Currency.GOLD, 5, "Снаряд: подсвечивает цель на 8с и дает +5% скорости союзникам"),
        new ShopItem("disruption_net", "Сеть Помех [BETA]", Currency.GOLD, 6, "Накладывает Слабость I и замедляет использование предметов на 3с"),
        new ShopItem("false_siren", "Ложная Сирена [BETA]", Currency.GOLD, 4, "Звук тревоги на базе врага, дезориентирует на 5с"),
        new ShopItem("corrosive_flask", "Едкая Склянка [BETA]", Currency.GOLD, 7, "Снижает прочность временных укреплений в 3х3 на 50%"),
        new ShopItem("smoke_tag", "Дымовая Метка [BETA]", Currency.GOLD, 6, "Дым: союзники внутри получают невидимость на 3с"),
        new ShopItem("bridge_cutter", "Разрушитель Мостов [BETA]", Currency.GOLD, 5, "Быстро разрушает до 3 блоков шерстяного моста"),
        new ShopItem("pain_bolt", "Шоковый Болт [BETA]", Currency.GOLD, 6, "Снаряд: наносит 3 урона и сбивает спринт врага на 2с"),
        new ShopItem("echo_beacon", "Эхо-Маячок [BETA]", Currency.GOLD, 5, "Показывает направление на врага в 20м (3 раза)"),
        new ShopItem("anti_portal_ward", "Антипортальный Оберег [BETA]", Currency.GOLD, 6, "Блокирует телепортацию врагов в радиусе 8м на 10с"),
        new ShopItem("illusory_runner", "Иллюзорный Бегун [BETA]", Currency.GOLD, 5, "Создает бегущую тень вперед на 15м"),
        new ShopItem("noise_capsule", "Шумовая Капсула [BETA]", Currency.GOLD, 4, "Создает звуки шагов и ударов в точке падения на 6с"),
        new ShopItem("trail_obscurer", "Заметатель Следов [BETA]", Currency.GOLD, 5, "Скрывает следы и свечение владельца на 8с"),
        new ShopItem("rescue_rope", "Спасательный Канат [BETA]", Currency.GOLD, 6, "Притягивает раненого союзника на 6 блоков"),
        new ShopItem("tripwire_alarm", "Растяжка-Сигнализатор [BETA]", Currency.GOLD, 5, "При пересечении издает звон и подсвечивает врага"),
        new ShopItem("purifying_capsule", "Очищающая Капсула [BETA]", Currency.GOLD, 6, "Снимает 1 негативный эффект и дает 1 HP"),

        // Tier 3 (Diamonds)
        new ShopItem("gravity_wedge", "Гравитационный Клин [BETA]", Currency.DIAMOND, 3, "Блокирует прыжки врагов в радиусе 4м на 3с"),
        new ShopItem("prismatic_shield", "Призматический Щит [BETA]", Currency.DIAMOND, 3, "Поглощает до 5 ед. урона эффектов на 4с"),
        new ShopItem("revelation_pulse", "Импульс Откровения [BETA]", Currency.DIAMOND, 2, "Раскрывает невидимых врагов и ловушки в 14м на 5с"),
        new ShopItem("anchor_mine", "Якорная Мина [BETA]", Currency.DIAMOND, 3, "Приковывает врага к месту на 1.5с"),
        new ShopItem("seismic_charge", "Сейсмический Заряд [BETA]", Currency.DIAMOND, 3, "Сдувает врагов с моста ударной волной в 4м"),
        new ShopItem("resistance_standard", "Штандарт Стойкости [BETA]", Currency.DIAMOND, 3, "Союзники в 5м получают Сопротивление I на 8с"),
        new ShopItem("phase_cloak", "Фазовая Плащ-Накидка [BETA]", Currency.DIAMOND, 4, "Невидимость на 3с; выход с ударом +2 урона"),
        new ShopItem("kinetic_boots", "Кинетические Сапоги [BETA]", Currency.DIAMOND, 3, "Превращают урон от падения в ударную волну"),
        new ShopItem("splitting_orb", "Дробящаяся Сфера [BETA]", Currency.DIAMOND, 3, "Разлетается на 3 осколка по 1.5 урона"),
        new ShopItem("stabilizer_beacon", "Маяк Стабилизации [BETA]", Currency.DIAMOND, 2, "Предотвращает отбрасывание союзников в 6м на 6с"),
        new ShopItem("sapper_pulse", "Импульс Сапёра [BETA]", Currency.DIAMOND, 3, "Уничтожает до 2 ловушек врагов в 8м"),
        new ShopItem("insurance_capsule", "Страховочная Капсула [BETA]", Currency.DIAMOND, 3, "При падении в бездну спасает 50% ценных ресурсов"),
        new ShopItem("reversal_rune", "Руна Обращения [BETA]", Currency.DIAMOND, 3, "Отражает следующий негативный эффект обратно"),
        new ShopItem("vulnerability_pulse", "Импульс Уязвимости [BETA]", Currency.DIAMOND, 3, "Враги в 6м получают +1 урона от всех источников на 4с"),
        new ShopItem("adrenaline_injector", "Адреналиновый Инжектор [BETA]", Currency.DIAMOND, 3, "При HP < 30% дает Скорость II и Сопротивление I на 4с"),

        // Tier 4 (Emeralds)
        new ShopItem("retribution_crystal", "Кристалл Возмездия [BETA]", Currency.EMERALD, 3, "При сломе кровати накладывает Подсветку на врагов на 15с"),
        new ShopItem("eagle_command", "Орлиный Приказ [BETA]", Currency.EMERALD, 4, "Подсвечивает базу врага и защитников на 8с"),
        new ShopItem("unity_standard", "Штандарт Единства [BETA]", Currency.EMERALD, 3, "Союзникам на базе: Регенерация I и Спешка I на 12с"),
        new ShopItem("last_step_ward", "Оберег Последнего Шага [BETA]", Currency.EMERALD, 5, "При летальном уроне: 1 HP и рывок назад на 5м"),
        new ShopItem("null_field_prism", "Призма Нулевого Поля [BETA]", Currency.EMERALD, 4, "Блокирует тактические предметы в 5м на 6с"),
        new ShopItem("storm_core", "Штормовое Ядро [BETA]", Currency.EMERALD, 4, "Грозовой фронт 6м: 4 урона и сбивание щитов"),
        new ShopItem("distant_rift", "Дальний Разлом [BETA]", Currency.EMERALD, 4, "Односторонний проход вперед на 10м сквозь тонкие стены"),
        new ShopItem("supply_generator", "Полевой Генератор [BETA]", Currency.EMERALD, 3, "Генерирует 4 железа каждые 3с в течение 18с"),
        new ShopItem("fortification_totem", "Тотем Фортификации [BETA]", Currency.EMERALD, 4, "Увеличивает прочность блоков защиты кровати на 20с"),
        new ShopItem("interception_prism", "Призма Перехвата [BETA]", Currency.EMERALD, 3, "Уничтожает до 3 вражеских снарядов в 6м"),
        new ShopItem("hunter_swarm", "Охотничий Рой [BETA]", Currency.EMERALD, 4, "Рой насекомых: преследует цель 5с, замедляя и нанося урон"),
        new ShopItem("trap_neutralizer", "Нейтрализатор Периметра [BETA]", Currency.EMERALD, 3, "Отключает все вражеские ловушки в 12м на 8с"),
        new ShopItem("gravity_core", "Гравитационное Ядро [BETA]", Currency.EMERALD, 4, "Стягивает врагов в радиусе 6м и замедляет на 2с"),
        new ShopItem("breach_brand", "Штурмовое Клеймо [BETA]", Currency.EMERALD, 4, "3 быстрых удара киркой ломают блоки мгновенно"),
        new ShopItem("cooldown_crystal", "Кристалл Концентрации [BETA]", Currency.EMERALD, 3, "Сокращает перезарядку расовой способности на 10с")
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
            "return_seed", "runic_patch", "sapper_beetle", "last_chance_flower", "soft_feather", "bandage_pack"
        )),
        MOBILITY("🪶 Мобильность", "feather", List.of(
            "grappling_hook", "launch_pad", "smoke_canister", "phoenix_wing", "shadow_step", "zipline_cable",
            "return_seed", "light_step_elixir", "diversion_mirror", "portable_portal", "recall_beacon",
            "dash_tonic", "emergency_bridge", "kinetic_boots", "distant_rift"
        )),
        COMBAT("⚔ Оружие и Стрелы", "iron_sword", List.of(
            "dust_powder", "decay_arrow", "flashbang", "frost_bomb", "seismic_slam", "thunder_maul", "emp_grenade",
            "meat_hook", "ricochet_glaive", "force_repulsor", "discharge_cell", "second_wind_spark", "last_chance_flower",
            "rewind_sigil", "runic_patch", "vigor_shroom", "anchor_stone", "stability_crystal",
            "pain_bolt", "splitting_orb"
        )),
        SIEGE("💣 Осада и Взрывчатка", "tnt", List.of(
            "breach_charge", "fire_flask", "seismic_slam", "landmine", "emp_grenade", "oil_flask",
            "pocket_barricade", "sapper_beetle", "portable_barrier", "tempo_hourglass", "courier_drone",
            "bridge_cutter", "seismic_charge", "breach_brand"
        )),
        DEFENSE("🛡 Ловушки и Оборона", "shield", List.of(
            "web_snare", "thorn_trap", "landmine", "wind_dome", "parry_ward", "vortex_grenade", "holo_decoy",
            "oil_flask", "silence_orb", "scout_firefly", "warning_bell", "thorn_seed", "phase_lantern",
            "hunter_chronometer", "camouflaging_seed", "respite_crystal", "trail_compass",
            "folding_shelter", "anti_portal_ward", "fortification_totem"
        )),
        UPGRADES("🏰 Улучшения Базы", "anvil", List.of(
            "team_forge", "team_alarm", "bed_fatigue_trap", "team_sharpness", "team_protection"
        )),
        CENTER("💎 Реликвии Центра", "emerald", List.of(
            "golden_apple", "ender_pearl", "swap_translocator", "healing_totem", "orbital_strike", "bloodlust_flask",
            "phase_anchor", "squad_heart", "phoenix_egg", "rewind_sigil", "shelter_tree", "observer_mask",
            "portable_portal", "last_stand_ward", "recall_beacon", "magnetic_disk",
            "null_field_prism", "storm_core", "cooldown_crystal", "eagle_command"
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
