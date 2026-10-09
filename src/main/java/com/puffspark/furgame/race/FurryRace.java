package com.puffspark.furgame.race;

import java.util.List;

/**
 * Furry species / races available for participants in FurGame.
 * Includes active abilities, passive buffs, attributes, and balancing debuffs.
 */
public enum FurryRace {
    FOX("fox", "Лиса", "🦊", "§6",
        "Мастер иллюзий и скрытных атак Кицунэ. Уворот 15%, бесшумная скрытность на Shift. Способность: рывок на 9м с ослепляющей обманкой, гарантированный 100% уворот от следующего удара, невидимость и Удар из Тени (+4.0 урона).",
        "Иллюзорный Прорыв Кицунэ (Mirage Shift)",
        "Рывок на 9м вперед с ослепляющей иллюзией. Дарует невидимость, Сопротивление II, гарантированный уворот от следующего удара и Удар из Тени (+4.0 урона + замедление)!",
        18,
        "Дикий аппетит",
        "Расход сытости слегка ускорен при непрерывном спринте.",
        20.0, 0.12, 0.95,
        List.of(
            new RaceEffect("speed", 1, "Скорость II"),
            new RaceEffect("night_vision", 0, "Ночное зрение")
        ),
        false, false
    ),

    WOLF("wolf", "Волк", "🐺", "§7",
        "Стайный хищник. Усиливает союзников боевым воем и наводит страх на врагов дезориентирующим дебафом.",
        "Устрашающий вой (Terror Howl)",
        "Оглушает врагов в радиусе 14м дебафом (Тошнота, Слабость II, Замедление II на 4.5с), союзникам даёт Силу II и Скорость I на 8с.",
        24,
        "Стайная тоска",
        "Если рядом нет союзников своей команды (дистанция > 25м), получает Слабость I.",
        20.0, 0.10, 1.0,
        List.of(
            new RaceEffect("strength", 0, "Сила I"),
            new RaceEffect("resistance", 0, "Сопротивление I")
        ),
        false, false
    ),

    CAT("cat", "Кот", "🐱", "§e",
        "Хрупкий акробат (6 сердечек). Пассивно имеет '9 Жизней': при смертельном уроне спасается исцелением до 6 HP, кратким бессмертием на 1.5с, невидимостью и ускорением!",
        "Кошачий манёвр (Feline Leap)",
        "Акробатический прыжок назад с шипением: отталкивает врагов, даёт Скорость III и Плавное падение на 5с.",
        20,
        "Гидрофобия",
        "В воде или под дождём получает Замедление II и Слабость I.",
        12.0, 0.10, 0.92,
        List.of(
            new RaceEffect("jump_boost", 0, "Прыгучесть I"),
            new RaceEffect("speed", 0, "Скорость I")
        ),
        true, false
    ),

    BEAR("bear", "Медведь", "🐻", "§6",
        "Могучий лесной танк. Обладает огромным запасом здоровья и неудержимым сокрушительным разгоном.",
        "Неудержимый разгон (Rampaging Charge)",
        "Разгон вперёд по прямой на 2.5с: таранит врагов, нанося 8 ед. урона, раскидывая их в стороны, пробивая щиты и оглушая (стан на 2с). Имеет малую маневренность во время разгона!",
        28,
        "Тяжёлая неповоротливость",
        "Скорость передвижения снижена на 15%. Расход сытости увеличен в 1.5 раза.",
        26.0, 0.085, 1.15,
        List.of(
            new RaceEffect("resistance", 0, "Сопротивление I"),
            new RaceEffect("regeneration", 0, "Регенерация I")
        ),
        false, false
    ),

    RABBIT("rabbit", "Заяц", "🐰", "§f",
        "Невероятно мобильный прыгун. Пассивно имеет двойной прыжок в воздухе (восстанавливается при приземлении)!",
        "Сейсмический супер-прыжок (Colossal Stomp)",
        "Супер-прыжок высоко в небеса: при приземлении создаёт мощную ударную волну, станя (2с) и отталкивая врагов в радиусе 6м.",
        18,
        "Пугливое сердце",
        "Здоровье 18 HP (9 сердец). Получает увеличенный урон от взрывов.",
        18.0, 0.11, 0.88,
        List.of(
            new RaceEffect("jump_boost", 1, "Прыгучесть II"),
            new RaceEffect("speed", 0, "Скорость I")
        ),
        false, false
    ),

    DRAGON("dragon", "Дракон", "🐲", "§c",
        "Древний владыка огня. Иммунен к огню и лаве. Способен временно взмывать в парение с двойными прыжками.",
        "Драконье парение и пламя (Dragon Ascendancy)",
        "Взмывает в воздух на 10с с парением и двойными прыжками. Огненное дыхание бьёт на 5м с земли и на 10м в полёте!",
        24,
        "Водная уязвимость",
        "Вода и дождь наносят дракону периодический урон (1 HP каждые 2с) и Замедление.",
        20.0, 0.10, 1.08,
        List.of(
            new RaceEffect("fire_resistance", 0, "Огнестойкость"),
            new RaceEffect("strength", 0, "Сила I")
        ),
        false, true
    ),

    RACCOON("raccoon", "Енот", "🦝", "§8",
        "Хитрый вор и мастер диверсий. Добывает блоки молниеносно, крадёт ресурсы и ослепляет врагов дымом!",
        "Дымовая бомба и Хаос (Pocket Chaos)",
        "Взрыв дыма ослепляет врагов на 2.5с, дезориентирует тошнотой и крадёт до 8 шт. железа!",
        20,
        "Светобоязнь",
        "На открытом дневном солнце получает Слабость I. Ночью и в пещерах не имеет штрафов.",
        20.0, 0.10, 0.90,
        List.of(
            new RaceEffect("haste", 1, "Спешка II"),
            new RaceEffect("night_vision", 0, "Ночное зрение")
        ),
        false, false
    ),

    DEER("deer", "Олень", "🦌", "§2",
        "Благородный лесной спринтер. Мощно таранит противников, сбивая их рогами, и исцеляет союзников.",
        "Рогатый таран (Antler Ram & Stun)",
        "Таран вперёд на 12м: оглушает (стан на 1.5с) и сбивает врагов с ног! Снимает негативные эффекты с союзников и восстанавливает 4 HP.",
        20,
        "Клаустрофобия",
        "Глубоко под землёй (Y < 55) получает Слабость I и Утомление. Силен на открытых лесах и равнинах.",
        20.0, 0.10, 1.05,
        List.of(
            new RaceEffect("speed", 1, "Скорость II"),
            new RaceEffect("regeneration", 0, "Регенерация I")
        ),
        false, false
    ),

    ARCTIC_FOX("arctic_fox", "Песец [BETA]", "❄", "§b",
        "Полярный призрак снегов. Имеет повышенную стойкость к замедлению и ночное зрение. Способность: плотная снежная завеса «Белая мгла», скрывающая союзников.",
        "Белая мгла (Whiteout Veil)",
        "Создает снежную завесу радиусом 7м на 6с: враги слепнут и замедляются, а Песец видит сквозь пургу. На открытых пространствах длится 4с.",
        24,
        "Уязвимость к огню",
        "Получает на 50% больше урона от огня, горения и лавы.",
        20.0, 0.10, 0.95,
        List.of(
            new RaceEffect("night_vision", 0, "Ночное зрение")
        ),
        false, false
    ),

    CROW("crow", "Ворон [BETA]", "🦅", "§8",
        "Всевидящий воздушный разведчик. Видит следы перемещений врагов. Способность запускает призрачного ворона, помечающего цели сквозь стены.",
        "Крылатый дозор (Phantom Raven)",
        "Запускает призрачного ворона вперед на 18м: подсвечивает силуэты всех врагов в радиусе 5м по пути полета на 4 секунды.",
        26,
        "Хрупкость в дуэли",
        "Наносит на 15% меньше базового урона оружием в ближнем бою.",
        20.0, 0.105, 0.95,
        List.of(
            new RaceEffect("speed", 0, "Скорость I")
        ),
        false, false
    ),

    BADGER("badger", "Барсук [BETA]", "🦡", "§6",
        "Специалист штурма и взлома фортификаций. Копает блоки быстрее обычного. Способность находит брешь в стенах, ускоряя их пробитие в 2 раза.",
        "Слабое место (Breach Mark)",
        "Помечает участок стены 3х3 на 5 секунд: все блоки в этой области ломаются инструментами вдвое быстрее.",
        28,
        "Тяжёлая поступь",
        "Базовая скорость слегка снижена (-5%), нет бонусов к мобильности.",
        22.0, 0.095, 1.05,
        List.of(
            new RaceEffect("haste", 0, "Спешка I")
        ),
        false, false
    ),

    GOAT("goat", "Козёл [BETA]", "🐐", "§f",
        "Горный скалолаз и гроза узких мостов. Получает на 50% меньше урона от падения. Способность: стремительный наскок, сбрасывающий врага далеко назад.",
        "Горный наскок (Mountain Ram)",
        "Стремительный таранный рывок на 7м вперед: сбивает первого врага с ног и отбрасывает его на 4 метра назад (звук копыт перед рывком).",
        20,
        "Шумный разгон",
        "Рывок имеет звуковую задержку подготовки (0.4с стук копыт).",
        20.0, 0.10, 1.0,
        List.of(
            new RaceEffect("jump_boost", 0, "Прыгучесть I")
        ),
        false, false
    ),

    BEAVER("beaver", "Бобр [BETA]", "🪵", "§e",
        "Мастер-инженер и архитектор плотин. Устанавливает блоки на 15% быстрее. Способность экстренно укрепляет соседние блоки до прочности камня.",
        "Экстренное укрепление (Fortify Dam)",
        "Укрепляет до 6 соседних установленных блоков на 10 секунд, наделяя их повышенной прочностью и сопротивлением взрывам.",
        30,
        "Уязвимость кровати",
        "Способность укрепляет только строительные блоки, не защищая кровать напрямую.",
        20.0, 0.10, 1.0,
        List.of(
            new RaceEffect("resistance", 0, "Сопротивление I")
        ),
        false, false
    ),

    BAT("bat", "Летучая Мышь [BETA]", "🦇", "§5",
        "Эхолокатор и ночной охотник. Ночное зрение и планирование при падении. Способность испускает ультразвуковой импульс, раскрывая врагов сквозь стены.",
        "Эхоимпульс (Sonar Pulse)",
        "Ультразвуковая волна радиусом 12м сквозь любые стены: на 3 секунды подсвечивает силуэты всех врагов и игроков в невидимости.",
        22,
        "Хрупкое тело",
        "Здоровье снижено до 18 HP (9 сердец).",
        18.0, 0.11, 0.85,
        List.of(
            new RaceEffect("night_vision", 0, "Ночное зрение"),
            new RaceEffect("speed", 0, "Скорость I")
        ),
        false, false
    ),

    OTTER("otter", "Выдра [BETA]", "🦦", "§3",
        "Спасатель и повелитель водных потоков. Быстро плавает под водой. Способность создает мощную водяную струю, отталкивающую врагов и спасающую союзников.",
        "Спасательный поток (Rescue Current)",
        "Направленная водяная волна на 8м: сдувает преследующих врагов назад, а союзников подталкивает вперед и снимает с них замедление.",
        25,
        "Без прямого лечения",
        "Способность спасает перемещением, но не восстанавливает здоровье.",
        20.0, 0.105, 0.95,
        List.of(
            new RaceEffect("speed", 0, "Скорость I"),
            new RaceEffect("water_breathing", 0, "Подводное дыхание")
        ),
        false, false
    ),

    LYNX("lynx", "Рысь [BETA]", "🐾", "§c",
        "Хищный засадник лесов. Наносит повышенный урон первым ударом из засады. Способность помечает жертву, давая скорость при ее преследовании.",
        "Метка добычи (Hunter's Mark)",
        "Отмечает врага на 8 секунд (до 15м): Рысь видит его следы сквозь стены и получает Скорость II при беге в сторону помеченной цели.",
        24,
        "Предупреждающий рык",
        "Цель слышит рычание и видит предупреждение о том, что на неё объявлена охота.",
        20.0, 0.11, 0.95,
        List.of(
            new RaceEffect("speed", 0, "Скорость I")
        ),
        false, false
    );

    private final String id;
    private final String displayName;
    private final String icon;
    private final String colorCode;
    private final String description;
    private final String abilityName;
    private final String abilityDescription;
    private final int abilityCooldownSeconds;
    private final String debuffName;
    private final String debuffDescription;
    private final double maxHealth;
    private final double movementSpeed;
    private final double scale;
    private final List<RaceEffect> passiveEffects;
    private final boolean fallDamageImmune;
    private final boolean fireImmune;

    FurryRace(String id, String displayName, String icon, String colorCode,
              String description, String abilityName, String abilityDescription,
              int abilityCooldownSeconds, String debuffName, String debuffDescription,
              double maxHealth, double movementSpeed, double scale,
              List<RaceEffect> passiveEffects, boolean fallDamageImmune, boolean fireImmune) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.colorCode = colorCode;
        this.description = description;
        this.abilityName = abilityName;
        this.abilityDescription = abilityDescription;
        this.abilityCooldownSeconds = abilityCooldownSeconds;
        this.debuffName = debuffName;
        this.debuffDescription = debuffDescription;
        this.maxHealth = maxHealth;
        this.movementSpeed = movementSpeed;
        this.scale = scale;
        this.passiveEffects = passiveEffects;
        this.fallDamageImmune = fallDamageImmune;
        this.fireImmune = fireImmune;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getIcon() {
        return icon;
    }

    public String getColorCode() {
        return colorCode;
    }

    public String getDescription() {
        return description;
    }

    public String getAbilityName() {
        return abilityName;
    }

    public String getAbilityDescription() {
        return abilityDescription;
    }

    public int getAbilityCooldownSeconds() {
        return abilityCooldownSeconds;
    }

    public String getDebuffName() {
        return debuffName;
    }

    public String getDebuffDescription() {
        return debuffDescription;
    }

    public double getMaxHealth() {
        return maxHealth;
    }

    public double getMovementSpeed() {
        return movementSpeed;
    }

    public double getScale() {
        return scale;
    }

    public List<RaceEffect> getPassiveEffects() {
        return passiveEffects;
    }

    public boolean isFallDamageImmune() {
        return fallDamageImmune;
    }

    public boolean isFireImmune() {
        return fireImmune;
    }

    public String getFormattedName() {
        return colorCode + icon + " " + displayName + "§r";
    }

    public static FurryRace fromId(String id) {
        if (id == null) return null;
        for (FurryRace race : values()) {
            if (race.id.equalsIgnoreCase(id) || race.name().equalsIgnoreCase(id)) {
                return race;
            }
        }
        return null;
    }
}
