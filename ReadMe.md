# FurGame — Серверный мод для Minecraft 1.21.1 (Fabric)

Серверный соревновательный мод для игрового события «Игры Фур».
Разработан на **Fabric 1.21.1 (Java 21)** под пакетом **`com.puffspark.furgame`**.
Полностью совместим с чистыми ванильными клиентами Minecraft 1.21.1 (не требует установки мода на клиенте).

---

## 🎮 Концепция матча
* **32 игрока, 8 команд по 4 игрока** (`team_1` ... `team_8`).
* **Lobby World (`furgame:lobby`)**: Отдельное измерение ожидания и распределения по командам.
* **Game World (`minecraft:overworld`)**: Процедурный мир, разделенный на 8 радиальных секторов (шаг 45° от центра 0, 0).
* **Стейт-машина матча**:
  `WAITING` → `STARTING` → `PREPARATION` (45 минут) → `WAR` → `FINISHED` → возврат в Lobby.
* **Визуальные барьеры**: 40 сегментов `BlockDisplay` (тонированное стекло) вдоль разделительных лучей, полностью удаляемые при наступлении фазы `WAR`.
* **Серверный контроль границ**: математический класс `TerritoryBoundary` проверяет пересечение границ в реальном времени и выполняет аварийный возврат (snap-back) при попытках прорыва.
* **Механика кроватей**: Стандартные ванильные кровати на базах команд. Снос кровати отключает респавн, но живые игроки продолжают матч.
* **Элиминация и Победа**: Гибель без активной кровати переводит игрока в `SPECTATOR`. Выбывание последней команды объявляет победу и возвращает всех в лобби.

---

## 🛠 Архитектура пакетов (`com.puffspark.furgame`)

* `FurGameServer`: Главный серверный инициализатор Fabric, регистрация событий тиков, урона, сноса блоков и жизненного цикла.
* `com.puffspark.furgame.game`: Стейт-машина (`GamePhase`), центральный `GameManager`, таймер и координация фаз.
* `com.puffspark.furgame.territory`: Математическая геометрия (`TerritoryBoundary`, `Vec2d`) для 8 радиальных секторов без хранения списков блоков.
* `com.puffspark.furgame.barrier`: Управление сущностями `BlockDisplay` (`BarrierVisualManager`) с гарантией отсутствия утечек.
* `com.puffspark.furgame.team`: Управление командами (`TeamManager`, `TeamData`), регистрация, ограничение по 4 игрока.
* `com.puffspark.furgame.bed`: Отслеживание ванильных кроватей (`BedManager`).
* `com.puffspark.furgame.command`: Командная строка `/teamgame` на Brigadier с проверкой прав оператора.
* `com.puffspark.furgame.config`: Конфигурация (`FurGameConfig`, `ConfigLoader`), отвязанная от runtime-состояния.
* `com.puffspark.furgame.lobby`: Регистрация кастомного серверного измерения `furgame:lobby`.
* `com.puffspark.furgame.adapter`: Абстракция `ServerAdapter` и реализация `FabricServerAdapter`.

---

## 📜 Команды (`/teamgame`)

### Для игроков:
* `/teamgame status` — отображает текущую фазу матча, оставшееся время подготовки и число активных команд.
* `/teamgame teams` — список всех 8 команд, текущий состав (X/4) и статус кровати.
* `/teamgame team join <team_id>` — вступить в команду (например, `/teamgame team join team_1`).
* `/teamgame team leave` — покинуть текущую команду.
* `/teamgame team info <team_id>` — подробная информация о составе и статусе команды.

### Для администраторов (OP level 2+):
* `/teamgame start` — запуск матча с полной валидацией (проверка наличия 8 команд по 4 человека и живых кроватей).
* `/teamgame start force` — **запуск в дебаг-режиме** (игнорирует требования 8 команд по 4 игрока, можно тестировать в одиночку).
* `/teamgame skip` (или `/teamgame war`) — **мгновенный пропуск подготовки** и переход в фазу `WAR` (снятие барьеров и включение PvP).
* `/teamgame timer set <секунды>` — установить оставшееся время подготовки (например, `/teamgame timer set 5`).
* `/teamgame tp lobby [игрок]` — телепортация в Lobby World (`furgame:lobby`).
* `/teamgame tp game [игрок]` — телепортация в Game World (`minecraft:overworld` на базу команды).
* `/teamgame tp bed [игрок|команда] [команда]` — телепортация к кровати своей команды (или указанной команды/игрока).
* `/teamgame beds spawn` — физически заспавнить цветные кровати всех 8 команд на их базах прямо сейчас.
* `/teamgame lobby setspawn` — установить точку спавна лобби на текущую позицию игрока и сохранить в конфиг.
* `/teamgame lobby auto [true|false]` — переключение автоматического спавна в лобби при входе на сервер.
* `/teamgame team setspawn <team_id>` — установить точку спавна базы команды на позицию игрока и сохранить в конфиг.
* `/teamgame team setbed <team_id>` — установить координаты кровати команды на позицию игрока и сохранить в конфиг.
* `/teamgame stop` — принудительная остановка матча, удаление барьеров и возврат всех участников в лобби.
* `/teamgame team set <player> <team_id>` — принудительно назначить игрока в команду.
* `/teamgame reload` — перезагрузка конфигурации из `config/furgame.json`.

---

## ⚙ Конфигурация (`config/furgame.json`)
Генерируется автоматически при первом запуске:
```json
{
  "worldBorder": {
    "centerX": 0.0,
    "centerZ": 0.0,
    "radius": 250.0
  },
  "baseDistance": 130.0,
  "phases": {
    "startingDurationSeconds": 10,
    "preparationDurationSeconds": 2700,
    "finishedDurationSeconds": 30
  },
  "lobby": {
    "dimensionKey": "furgame:lobby",
    "spawnX": 0.5,
    "spawnY": 65.0,
    "spawnZ": 0.5,
    "spawnYaw": 0.0,
    "spawnPitch": 0.0,
    "autoTeleportOnJoin": true
  },
  "gameDimension": "minecraft:overworld",
  "disableTrialChambers": true,
  "maxPlayersPerTeam": 4,
  "totalTeams": 8
}
```

---

## 🚀 Сборка и тестирование

Сборка jar-мода:
```bash
./gradlew build
```
Готовый артефакт: `build/libs/furgame-1.0.0.jar`.

Запуск тестов:
```bash
./gradlew test
```
Тестовый набор включает:
1. `TerritoryBoundaryTest`: проверка математики принадлежности секторов, проекций и пересечений.
2. `GameManagerTest`: проверка стейт-машины, фаз, элиминации и возврата в лобби.
3. `GameLifecycleSimulationTest`: полный 9-шаговый E2E-тест матча на 32 игрока.
4. `ScenarioBarrierCollisionTest`: проверка блокировки и экстренного возврата (snap-back).
5. `ScenarioBedRushTest`: одновременный раш и снос кроватей.
6. `ScenarioDisconnectReconnectTest`: дисконнекты, перезаходы и логика наблюдателей.
7. `ScenarioBackToBackMatchTest`: проверка повторных матчей подряд с нулевой утечкой сущностей.
8. `Tier3CrossFeatureMatrixTest`: кросс-функциональные матричные тесты.
