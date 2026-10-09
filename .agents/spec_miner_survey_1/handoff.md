# Handoff Report: Specification Mining & Requirements Survey

**Author**: `spec_miner_survey_1`  
**Date**: 2026-09-24  
**Task**: Exhaustive requirements and behavioral specification extraction from `/home/avelc/projects/FurGame/ORIGINAL_REQUEST.md`.  
**Output Report**: `/home/avelc/projects/FurGame/.agents/spec_miner_survey_1/report.md`  

---

## 1. Observation

Direct observations from `/home/avelc/projects/FurGame/ORIGINAL_REQUEST.md`:
- **Line 5**: `"Разработка серверного Minecraft-мода на Fabric 1.21.1 (Java 21) для соревновательного события «Игры Фур» (8 команд по 4 игрока) с полным игровым циклом: лобби, радиальные секторальные территории, визуальные барьеры на BlockDisplay, фазы PREPARATION и WAR, уничтожение кроватей, выбывание и автоматический возврат в лобби."`
- **Line 13**: `"Централизованный GameManager со строгим переходом фаз: WAITING → STARTING → PREPARATION → WAR → FINISHED → возврат в Lobby."`
- **Line 14**: `"Изоляция Lobby World от Game World: кастомное серверное измерение furgame:lobby (с корректной регистрацией данных для поддержки ванильных клиентов 1.21.1 без модов) и minecraft:overworld для матча."`
- **Line 16**: `"Команды: 8 команд по 4 игрока, стабильные ID (team_1..team_8), фиксация состава в матче, готовность."`
- **Line 17**: `"Административные команды под неймспейсом /teamgame (start, stop, status, teams, reload, team set/join/leave/info) с детальной валидацией перед стартом."`
- **Line 20**: `"Математический класс TerritoryBoundary, разбивающий карту на 8 секторов из центральной точки с шагом 45° (0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°) без хранения списков блоков."`
- **Line 21**: `"Серверный контроль коллизий в фазе PREPARATION: предотвращение выхода за границу сектора, аварийный возврат игрока внутрь при десинхронизации, телепортах или эндер-жемчуге."`
- **Line 22**: `"Визуализация границ через BlockDisplay сущности (сегментированные барьеры с масштабированием), спавнящиеся на время PREPARATION и полностью удаляемые при переходе в WAR."`
- **Line 25**: `"Таймер фазы PREPARATION на 45 минут (2700 секунд), основанный на тиках сервера с защитой от рассинхронизации и отображением времени игрокам."`
- **Line 26**: `"Автоматический переход в WAR: удаление барьеров, снятие ограничений на перемещение, включение PvP, широковещательное оповещение."`
- **Line 29**: `"Использование стандартных ванильных кроватей, отслеживаемых BedManager на стартовых координатах баз команд."`
- **Line 30**: `"Разрушение кровати (bedAlive = false) лишает команду права на возрождение, но не выбивает живых игроков."`
- **Line 31**: `"При гибели игрока команды с разрушенной кроватью он исключается из матча (переход в Spectator)."`
- **Line 32**: `"Когда в команде не остаётся активных игроков, команда устраняется (eliminated = true)."`
- **Line 33**: `"При остатке ровно 1 команды объявляется победа, подводится итог и все игроки возвращаются в лобби."`
- **Line 36**: `"/teamgame admin commands (/teamgame start/stop/reload/set) require op level 2+. Player commands (join/leave/status) accessible to regular players."`
- **Line 37**: `"Вход во время активного матча: Если незарегистрированный игрок подключается во время PREPARATION или WAR, он либо остаётся в лобби, либо переводится в SPECTATOR в игровом мире."`
- **Line 38-41**: `"Дисконнект и перезаход: Во время PREPARATION: игрок возвращается в свой сектор команды с сохранением инвентаря и состояния. Во время WAR: если кровать жива (bedAlive = true) или игрок ещё не был устранён, он возвращается в игру на свою позицию; если команда была полностью устранена за время его отсутствия, он переводится в SPECTATOR. После завершения матча (FINISHED): любой зашедший игрок направляется в Lobby World."`
- **Line 42**: `"Полное разделение неизменяемой конфигурации (config.json/JSON5) и динамического runtime-состояния матча."`
- **Line 44-47**: `"Игровой мир: граница 500 × 500 (радиус 250 блоков от центра X: 0, Z: 0). Расположение баз/спавнов команд: удаление R = 130 блоков от центра под углами 0°, 45°, ..., 315°, что обеспечивает ровно ~100 блоков между соседними базами (угол 45°)... а также 120 блоков тылового пространства до границы мира... Отключение Trial Chambers и длительность фазы подготовки (2700 сек)."`
- **Line 53-55**: `AC Build: Gradle build Fabric Loader 1.21.1, Java 21, modules (game, lobby, team, territory, barrier, bed, player, command, config), decoupled config.`
- **Line 58-59**: `AC Unit Tests: TerritoryBoundary JUnit tests (isInside, crossed, getNearestValidPosition across 8 sectors) and GameManager state machine tests.`
- **Line 62-72**: `AC E2E Simulation: 9 lifecycle simulation steps and zero orphaned BlockDisplay entities.`

---

## 2. Logic Chain

1. **Platform Constraints**: Observation (Line 5, 14, 53) establishes that the mod is strictly server-side on Fabric 1.21.1 and Java 21. Because vanilla clients without mods must connect and enter `furgame:lobby`, the custom dimension must rely solely on server-side data pack / codec registry that vanilla clients can understand without missing client-side assets.
2. **State Machine Integrity**: Observations (Line 13, 25, 26, 33, 59) define a deterministic, five-state progression:
   `WAITING` (validation & lobby) $\rightarrow$ `STARTING` (teleportation, bed registration, BlockDisplay barrier spawn) $\rightarrow$ `PREPARATION` (45 min tick countdown, PvP disabled, sector collision) $\rightarrow$ `WAR` (barriers despawned, PvP enabled, bed destruction active) $\rightarrow$ `FINISHED` (winner declared, state teardown, lobby return).
   Illegal transitions must be prohibited, and `/teamgame stop` acts as an escape valve resetting to `WAITING`.
3. **Territory Mathematics**: Observations (Line 20, 21, 44, 45, 58) mandate that `TerritoryBoundary` is purely algorithmic, computing polar angles $\theta$ and radial distances $r$ from `(0, 0)`. Storing block lists is forbidden. Given base radius $R = 130$ and angular step $45^\circ$, the chord distance between adjacent bases is $2 \times 130 \times \sin(22.5^\circ) \approx 99.5 \approx 100$ blocks, with rear space $250 - 130 = 120$ blocks extending to the 500×500 world border.
4. **Collision & Exploit Prevention**: Observation (Line 21) mandates that boundary violations via Ender Pearls, Chorus Fruits, vehicles, or network desync during `PREPARATION` must be intercepted and clamped back inside using `getNearestValidPosition()`.
5. **Bed & Elimination Semantics**: Observations (Line 29-33, 68-70) specify that vanilla bed blocks are monitored by `BedManager`. Destroying a bed sets `bedAlive = false` but does NOT kill living players. Elimination occurs only when a player dies without an active bed, switching them to `SPECTATOR`. A team is eliminated when living members drop to 0. When 1 team remains, victory is triggered.
6. **Player Lifecycle & Permissions**: Observations (Line 36-41) dictate strict separation of administrative commands (Op level 2+) from player commands, as well as deterministic reconnect behavior preserving inventory and state across phases.
7. **Clean Teardown**: Observations (Line 22, 48, 71, 72) require complete entity despawn (no lingering `BlockDisplay` entities) and complete in-memory runtime reset so subsequent matches can run without server restarts.

---

## 3. Caveats

- **World Generation Features**: The request specifies disabling Trial Chambers. The exact mechanism (e.g. data pack structure tags vs mixin on structure generator) can be selected during M1, but the requirement is absolute.
- **Friendly Bed Breaking**: The request states that breaking a bed sets `bedAlive = false`. Whether friendly fire on beds is permitted or prevented by `BedManager` should be safely handled (prevented or counted as bed destruction); standard BedWars convention prevents teammates from breaking their own bed.
- **Single-Player Testing**: In headless/unit test environments, 32 player slots must be mockable or simulated via GameTest/headless mock players.
- No other caveats; all requirements in `ORIGINAL_REQUEST.md` have been fully probed and mapped.

---

## 4. Conclusion

All requirements, architectural boundaries, game rules, mathematical formulas, command permissions, reconnect protocols, and acceptance criteria have been comprehensively extracted, verified, and documented.
The complete analytical specification report is available at:
`/home/avelc/projects/FurGame/.agents/spec_miner_survey_1/report.md`.
The team can now proceed to architecture formulation (`PROJECT.md`), milestone definition, and dual-track implementation.

---

## 5. Verification Method

To independently verify the findings in this report:
1. **Source Inspection**: Compare `/home/avelc/projects/FurGame/.agents/spec_miner_survey_1/report.md` against `/home/avelc/projects/FurGame/ORIGINAL_REQUEST.md` line by line.
2. **Formula Verification**:
   - Adjacent base distance: $2 \times 130 \times \sin(22.5^\circ) = 99.497... \approx 100$ blocks.
   - Rear territory distance: $250 - 130 = 120$ blocks.
   - Preparation duration: $45 \times 60 = 2700$ seconds = $2700 \times 20 = 54,000$ ticks.
3. **Acceptance Criteria Verification**: Confirm that all 10 acceptance criteria items in `ORIGINAL_REQUEST.md` (lines 53-73) are mapped 1-to-1 in Section 8 of `report.md`.
4. **Invalidation Conditions**: If `ORIGINAL_REQUEST.md` is updated with different player counts, sector counts, or durations, the corresponding constants in `report.md` must be updated.
