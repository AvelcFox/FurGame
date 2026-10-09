package com.puffspark.furgame.item;

import java.util.List;

/**
 * Metadata and specifications for all custom tactical items in FurGame.
 * Decoupled from Minecraft entity/item instantiation for headless testing.
 */
public class TacticalItemCatalog {
    public record ItemSpec(
        String id,
        String name,
        String summary,
        boolean isConsumable
    ) {}

    private static final List<ItemSpec> SPECS = List.of(
        new ItemSpec("frost_bomb", "Ледяная Бомба", "Тушит огонь/лаву, обращает воду в лед, замораживает врагов на 2.5с", true),
        new ItemSpec("dust_arrow", "Пыль Раскрытия (Дасты)", "Распыляет пыль в радиусе 18м: подсвечивает врагов на 12с и замедляет невидимых на 20%", true),
        new ItemSpec("grappling_hook", "Тактический Крюк-Кошка", "Подтягивает к блоку зацепа (до 18м), 8 зарядов", false),
        new ItemSpec("breach_charge", "Пробивной Заряд C4", "Таймер 5с писка, пробивает брешь 2х2х2", true),
        new ItemSpec("landmine", "Противопехотная Мина", "7 урона + замедление, задержка взрыва 0.6с", true),
        new ItemSpec("smoke_canister", "Дымовая Шашка", "Облако дыма на 12с; дает невидимость союзникам, спадающую при дастах или взгляде врага вблизи (7м)", true),
        new ItemSpec("vortex_grenade", "Вортекс-Граната", "Стягивает врагов в радиусе 5м в центр на 2с", true),
        new ItemSpec("flashbang", "Светошумовая", "Ослепляет на 2.5с смотрящих на гранату врагов", true),
        new ItemSpec("parry_ward", "Зеркальный Оберег", "Окно парирования 2.5с: полностью блокирует урон и отражает 100% назад во врага", false),
        new ItemSpec("decay_arrow", "Стрелы Разложения", "Снижают лечение и регенерацию цели на 50% на 5с", true),
        new ItemSpec("scaffold_pod", "Штурмовой Трап", "Шест строительных лесов высотой 8 блоков", true),
        new ItemSpec("glyph_core", "Ядро Глифа Укрепления", "18 секунд неуязвимости кровати (КД 100с)", true),
        new ItemSpec("recall_scroll", "Свиток Возвращения", "Каст 6с телепортации на базу команды (прерывается уроном)", true),
        new ItemSpec("launch_pad", "Штурмовой Батут", "Запускает игрока высоко вперед через стены без урона от падения", true),
        new ItemSpec("wind_dome", "Купол Ветров", "Защитная сфера 6м вокруг игрока на 8с, движется вместе с вами и сдувает вражеские стрелы", true),
        new ItemSpec("seismic_slam", "Сейсмический Молот", "Ударная волна на 8м, подбрасывает врагов и отключает щиты на 3с", false),
        new ItemSpec("thunder_maul", "Громовой Молот", "Удар грома: стан на 2с по области 5.5м (включая союзников!), 4 урона", false),
        new ItemSpec("phoenix_wing", "Глайдер Феникса", "Дает плавное парение и мощный рывок вперед на 8с", true),
        new ItemSpec("shadow_step", "Теневой Шаг", "Мгновенный телепорт на 8м вперед сквозь препятствия", false),
        new ItemSpec("emp_grenade", "ЭМИ-Граната", "Взрыв 7м: обезвреживает вражеские ловушки, сбивает щиты и снимает баффы", true),
        new ItemSpec("holo_decoy", "Голо-Приманка", "Создает бегущую иллюзию игрока на 6с, отвлекая врагов и активируя ловушки", true),
        new ItemSpec("healing_totem", "Тотем Исцеления", "Устанавливает тотем на 12с: лечит и восстанавливает союзников в радиусе 6м раз в секунду", true),
        new ItemSpec("swap_translocator", "Фазовый Обменник", "Снаряд перестановки: при попадании во врага меняет вас с ним местами!", true),
        new ItemSpec("fire_flask", "Огнесмесь (Молотов)", "Разлив греческого огня 4х4 на 7с для перекрытия проходов", true),
        new ItemSpec("phase_anchor", "Квантовый Фазовый Маяк", "Ставит маяк возврата (45с); клик по детонатору: возврат со взрывной волной, снятие дебафов и +4 золотых сердца", true),
        new ItemSpec("alarm_trap", "Сигнализация Базы", "При приближении врага на 4м бьет в набат, оповещает команду и подсвечивает врага на 10с", true),
        new ItemSpec("web_snare", "Паутинная Растяжка", "Взрыв липкой паутины под ногами врага: паутина, Замедление IV и Утомление III на 5с", true),
        new ItemSpec("thorn_trap", "Шипастый Капкан", "Замаскированный капкан: приковывает врага на 2.5с и накладывает глубокое кровотечение", true),
        new ItemSpec("meat_hook", "Крюк Мясника", "Притягивает пораженного врага прямо к вам (до 16м), 3.5 урона", true),
        new ItemSpec("ricochet_glaive", "Рикошетная Чакра", "Бросаемый клинок: 5 урона и отскакивает в 2 ближайших врагов", true),
        new ItemSpec("oil_flask", "Склянка со Смолой", "Разливает скользкую смолу (блок прыжков), взрывается при контакте с огнем", true),
        new ItemSpec("force_repulsor", "Кинетический Репульсор", "Коническая ударная волна 6м, с огромной силой сдувает врагов", false),
        new ItemSpec("silence_orb", "Сфера Безмолвия", "Сфера 6м на 6с: блокирует способности рас и тактические предметы", true),
        new ItemSpec("zipline_cable", "Зиплайн-Пушка", "Стреляет тросом до 25м, позволяя мгновенно переехать по воздуху", false),
        new ItemSpec("orbital_strike", "Орбитальный Удар (Sunstrike)", "Солнечный луч 5м: 9 урона и огонь без разрушения блоков базы", true),
        new ItemSpec("bloodlust_flask", "Эликсир Берсерка", "Скорость III, Сила II, Спешка II на 8с, но потеря HP и запрет лечения", true),

        // 32 New Tactical Items [BETA]
        // Tier 1 (Iron)
        new ItemSpec("return_seed", "Семя Возвращения [BETA]", "Фиксирует точку возврата на 30с. Повторный клик телепортирует обратно (до 20м), +2 HP", true),
        new ItemSpec("scout_firefly", "Светлячок-Разведчик [BETA]", "Летит вперед на 12м, освещает путь и подсвечивает вражеские ловушки на 8с", true),
        new ItemSpec("respite_crystal", "Кристалл Передышки [BETA]", "Каст 3с без движения: восстанавливает 4 HP (прерывается уроном)", true),
        new ItemSpec("runic_patch", "Руническая Заплатка [BETA]", "Дает щит поглощения 4 HP на 4 секунды", true),
        new ItemSpec("vigor_shroom", "Гриб Бодрости [BETA]", "Снимает замедление и утомление, дает Скорость I на 4с", true),
        new ItemSpec("trail_compass", "Компас Обратного Следа [BETA]", "Указывает направление на последнего атаковавшего вас врага на 10с", true),
        new ItemSpec("anchor_stone", "Камень Якоря [BETA]", "Снижает получаемое отбрасывание на 70% на 3 секунды", true),
        new ItemSpec("pocket_barricade", "Карманная Баррикада [BETA]", "Мгновенно создает 3 временных блока укрытия перед вами на 20с", true),

        // Tier 2 (Gold)
        new ItemSpec("sapper_beetle", "Жук-Сапёр [BETA]", "Ползет вперед на 8м и обезвреживает 1 мину или ловушку врага", true),
        new ItemSpec("tempo_hourglass", "Песочные Часы Темпа [BETA]", "Дает Спешку I и ускоренное использование предметов на 5с", true),
        new ItemSpec("warning_bell", "Колокол Тревоги [BETA]", "Устанавливается на блок: звонит и оповещает при приближении врага на 6м", true),
        new ItemSpec("diversion_mirror", "Зеркало Отвода [BETA]", "Создает зеркальную копию-иллюзию на 2с с рывком вперед", false),
        new ItemSpec("thorn_seed", "Семя Шипов [BETA]", "Создает колючие заросли 3х3 на 12с (1 урона/с и замедление врагов)", true),
        new ItemSpec("second_wind_spark", "Искра Второго Дыхания [BETA]", "При получении урона в течение 8с дает Скорость II и регенерацию на 2с", true),
        new ItemSpec("magnetic_disk", "Магнитный Диск [BETA]", "Притягивает все выпавшие ресурсы в радиусе 5м к игроку", false),
        new ItemSpec("light_step_elixir", "Эликсир Лёгкого Шага [BETA]", "6с бесшумного бега, игнорирование замедления окружения и защита от падений", true),

        // Tier 3 (Diamonds)
        new ItemSpec("portable_barrier", "Переносной Барьер [BETA]", "Создает защитную стену 3х3 на 6 секунд", true),
        new ItemSpec("phase_lantern", "Фазовый Фонарь [BETA]", "Подсвечивает недавние вражеские блоки в радиусе 10м на 5с", false),
        new ItemSpec("discharge_cell", "Разрядный Накопитель [BETA]", "Заряжает следующую атаку кинетическим разрядом (+2 урона и отбрасывание)", true),
        new ItemSpec("last_chance_flower", "Цветок Последнего Шанса [BETA]", "Используется при <25% HP: восстанавливает 3 HP, очищает замедление и дает стойкость", true),
        new ItemSpec("courier_drone", "Дрон-Курьер [BETA]", "Отправляет до 8 ресурсов из инвентаря в сундук базы (до 25м)", true),
        new ItemSpec("stability_crystal", "Кристалл Устойчивости [BETA]", "Дает иммунитет к замедлениям и отбрасыванию на 5с", true),
        new ItemSpec("camouflaging_seed", "Семя Маскировки [BETA]", "Маскирует под окружение на 15с при неподвижности", true),
        new ItemSpec("hunter_chronometer", "Хронометр Охотника [BETA]", "Показывает таймеры ловушек и щитов врагов в радиусе 12м на 6с", false),

        // Tier 4 (Emeralds)
        new ItemSpec("squad_heart", "Сердце Отряда [BETA]", "Пульсирует аурой лечения 2 HP/с союзникам в радиусе 6м на 8с", true),
        new ItemSpec("phoenix_egg", "Яйцо Феникса [BETA]", "Тотем на 20с: союзники, погибшие в 6м, получают Скорость II и щит при возрождении", true),
        new ItemSpec("rewind_sigil", "Печать Отката [BETA]", "Снимает все отрицательные эффекты, полученные за последние 3с", true),
        new ItemSpec("shelter_tree", "Древо Убежища [BETA]", "Создает купол убежища на 10с с регенерацией союзников", true),
        new ItemSpec("observer_mask", "Маска Наблюдателя [BETA]", "Отображает точное здоровье всех видимых врагов на 8с", false),
        new ItemSpec("portable_portal", "Портативный Портал [BETA]", "Создает два портальных узла на расстоянии до 12м на 10с", true),
        new ItemSpec("last_stand_ward", "Оберег Последнего Рубежа [BETA]", "Дает 80% сопротивления отбрасыванию и 4 золотых сердца на 6с", true),
        new ItemSpec("recall_beacon", "Маяк Возвращения [BETA]", "Устанавливает полевой маяк на 30с: клик союзника запускает каст ТП на базу", true)
    );

    public static List<ItemSpec> getAllSpecs() {
        return SPECS;
    }

    public static ItemSpec findById(String id) {
        if ("dust_powder".equalsIgnoreCase(id)) id = "dust_arrow";
        for (ItemSpec spec : SPECS) {
            if (spec.id().equalsIgnoreCase(id)) {
                return spec;
            }
        }
        return null;
    }
}
