# Project: FurGame Server Mod (Fabric 1.21.1 / Java 21)

## Architecture
FurGame is a dedicated server-side Fabric mod for Minecraft 1.21.1 (Java 21) running the "Fur Games" 8-team x 4-player competitive match.
It operates without client-side mods (100% vanilla 1.21.1 client compatible) and without third-party server platforms (no Paper/Bukkit/NeoForge).

### Package and Module Structure
- `com.puffspark.furgame`: Mod initializer and server entrypoint (`FurGameServer`).
- `com.puffspark.furgame.config`: Configuration models, JSON/JSON5 loader, defaults (border 500x500, R=130, 2700s, disable trial chambers).
- `com.puffspark.furgame.lobby`: Custom dimension `furgame:lobby` registry, lobby spawn handling, pre-match containment.
- `com.puffspark.furgame.territory`: Pure mathematical geometry (`TerritoryBoundary`, `Vec2d`, 8 sectors at 45°, collision checks, nearest valid position projection).
- `com.puffspark.furgame.barrier`: `BlockDisplay` visual barrier manager (40 segment walls along 8 dividing rays, `furgame_barrier` tag, zero-leak cleanup).
- `com.puffspark.furgame.game`: Central `GameManager` state machine (`WAITING`, `STARTING`, `PREPARATION`, `WAR`, `FINISHED`), phase countdown timer, PvP toggling.
- `com.puffspark.furgame.team`: Team definitions (`team_1`..`team_8`), player roster, readiness, team elimination tracking.
- `com.puffspark.furgame.bed`: `BedManager`, vanilla bed tracking, block break listeners, respawn authorization.
- `com.puffspark.furgame.player`: Player lifecycle (join, disconnect, reconnect, spectator mode, inventory preservation).
- `com.puffspark.furgame.command`: `/teamgame` command tree, op level 2+ permissions validation.
- `com.puffspark.furgame.adapter`: `ServerAdapter` abstraction decoupling game logic from Minecraft runtime for headless testing.

### Code Layout
```
/home/avelc/projects/FurGame/
├── build.gradle
├── settings.gradle
├── gradle.properties
├── src/
│   ├── main/
│   │   ├── java/com/puffspark/furgame/
│   │   │   ├── FurGameServer.java
│   │   │   ├── adapter/
│   │   │   ├── barrier/
│   │   │   ├── bed/
│   │   │   ├── command/
│   │   │   ├── config/
│   │   │   ├── game/
│   │   │   ├── lobby/
│   │   │   ├── player/
│   │   │   ├── team/
│   │   │   └── territory/
│   │   └── resources/
│   │       ├── fabric.mod.json
│   │       ├── furgame.mixins.json
│   │       └── data/furgame/dimension/lobby.json
│   └── test/
│       └── java/com/puffspark/furgame/
│           ├── territory/TerritoryBoundaryTest.java
│           ├── game/GameManagerTest.java
│           └── e2e/GameLifecycleSimulationTest.java
```

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Gradle & Fabric Loom Setup | Java 21, Fabric Loader 0.16.9, Loom, clean build pipeline | M1 | AC Line 53 |
| 2 | Decoupled Configuration | `config.json` with border 500x500 (R=250), base R=130, 2700s prep | M1 | R5, AC Line 55 |
| 3 | Lobby Dimension `furgame:lobby` | Data pack dimension definition with overworld type for vanilla 1.21.1 clients | M1 | R1, AC Line 54 |
| 4 | Disable Trial Chambers | Worldgen / structure configuration override | M1 | R5 Line 47 |
| 5 | Mod Initializer | `FurGameServer` dedicated server entrypoint | M1 | R1, AC Line 53 |
| 6 | Territory Math Model | Pure Java `TerritoryBoundary` & `Vec2d` for 8 sectors at 45° step | M2 | R2 Line 20 |
| 7 | Sector Membership `isInside` | Angle and radius check without storing block lists | M2 | R2, AC Line 58 |
| 8 | Vector Crossing `crossed` | Segment intersection with dividing rays and borders | M2 | R2, AC Line 58 |
| 9 | Nearest Valid Position | Projection into sector interior with 1.0 block buffer margin | M2 | R2, AC Line 58 |
| 10 | TerritoryBoundary Unit Tests | Comprehensive JUnit 5 tests across all 8 sectors | M2 | AC Line 58 |
| 11 | `BlockDisplay` Barrier Manager | 40 tinted glass visual segments along 8 dividing rays | M3 | R2 Line 22 |
| 12 | Barrier Lifecycle & Zero-Leak | Spawn at PREPARATION, despawn at WAR, zero orphaned entities | M3 | R2, AC Line 72 |
| 13 | Server Collision Enforcement | 20 Hz tick check intercepting boundary violation in PREPARATION | M3 | R2 Line 21 |
| 14 | Emergency Snap-back | Reset velocity and clamp player back on desync/pearls/teleport | M3 | R2 Line 21 |
| 15 | Centralized `GameManager` | State machine: WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED | M4 | R1 Line 13 |
| 16 | Phase Preparation Timer | 45 min / 2700s server-tick timer with desync protection | M4 | R3 Line 25 |
| 17 | Time Display | Action bar / chat broadcasts of remaining prep time | M4 | R3 Line 25 |
| 18 | `WAR` Phase Transition | Auto-transition, barrier despawn, movement uncapped, broadcast | M4 | R3 Line 26 |
| 19 | Server PvP Control | PvP disabled in PREPARATION, enabled in WAR | M4 | R3 Line 26 |
| 20 | State Machine Unit Tests | JUnit 5 tests verifying valid transitions and rejection of invalid ones | M4 | AC Line 59 |
| 21 | Team Management | 8 teams of 4 players, stable IDs `team_1`..`team_8`, roster lock | M5 | R1 Line 16 |
| 22 | Vanilla Bed Tracking | `BedManager` tracks base beds and listens to block breaks | M5 | R4 Line 29 |
| 23 | Bed Destruction Semantics | `bedAlive = false` disables respawn, keeps living players in match | M5 | R4 Line 30 |
| 24 | Player Elimination | Death without active bed converts player to SPECTATOR | M5 | R4 Line 31 |
| 25 | Team Elimination | Team eliminated when 0 active players remain | M5 | R4 Line 32 |
| 26 | Victory & Match Finish | 1 team remaining triggers victory, summary, and lobby return | M5 | R4 Line 33 |
| 27 | `/teamgame` Admin Commands | `start`, `stop`, `reload`, `set` requiring op level 2+ | M6 | R5 Line 36 |
| 28 | `/teamgame` Player Commands | `join`, `leave`, `status`, `teams`, `info` accessible to all | M6 | R5 Line 36 |
| 29 | Pre-Start Validation | Comprehensive validation before allowing `/teamgame start` | M6 | R1 Line 17, AC Line 59 |
| 30 | Late Join Handling | Unregistered joins during active match routed to lobby or spectator | M6 | R5 Line 37 |
| 31 | Reconnect in PREPARATION | Player reconnects to own team sector with inventory and state | M6 | R5 Line 39 |
| 32 | Reconnect in WAR | Reconnect to game if team active, to spectator if eliminated | M6 | R5 Line 40 |
| 33 | Reconnect in FINISHED | Routed to Lobby World | M6 | R5 Line 41 |
| 34 | Full Match Teardown & Reset | Complete state reset ready for immediate subsequent match | M6 | R5 Line 48, AC Line 71 |
| 35 | E2E Headless Simulation Test | Full 32-player 9-step simulation test suite | M7 | AC Line 62-71 |
| 36 | Clean Gradle Build Verification | `./gradlew build` passes cleanly with Java 21 | M7 | AC Line 53 |
| 37 | Adversarial Hardening (Tier 5) | Challenger stress tests, boundary attacks, leak audits | M8 | Dual Track Tier 5 |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| M1 | Build & Foundation | Gradle, Loom, Config system, Lobby dimension JSON, Mod initializer | none | IN_PROGRESS |
| M2 | Mathematical Geometry | `TerritoryBoundary`, `Vec2d`, 8 sectors (45°), JUnit unit tests | M1 | PLANNED |
| M3 | Barriers & Collision | `BlockDisplay` 40-segment wall, tick collision & emergency return | M1, M2 | PLANNED |
| M4 | Game State Machine & Timers | `GameManager` (5 states), 45m timer, PvP control, state machine tests | M1 | PLANNED |
| M5 | Beds, Teams & Elimination | `TeamManager`, `BedManager`, bed breaks, elimination, spectator, victory | M1, M4 | PLANNED |
| M6 | Player Lifecycle & Commands | `/teamgame` tree, op level 2+, disconnect/reconnect, clean teardown | M4, M5 | PLANNED |
| M7 | Final E2E Simulation & Verification | Pass 100% E2E test suite (Tiers 1-4), `./gradlew build` | M1..M6, TEST_READY | PLANNED |
| M8 | Adversarial Coverage Hardening | Tier 5 challenger stress tests, forensic audit clean verdict | M7 | PLANNED |

## Interface Contracts
### `com.puffspark.furgame.territory.TerritoryBoundary`
```java
public final class TerritoryBoundary {
    public TerritoryBoundary(double centerX, double centerZ, double outerRadius);
    public boolean isInside(double x, double z, int sectorId);
    public boolean crossed(double x1, double z1, double x2, double z2, int sectorId);
    public Vec2d getNearestValidPosition(double x, double z, int sectorId);
    public int getSectorIndex(double x, double z);
    public Vec2d getBasePosition(int sectorId, double radius);
}
```

### `com.puffspark.furgame.game.GameManager`
```java
public interface GameManager {
    GameState getState();
    void startGame();
    void stopGame();
    void tick();
    long getRemainingPrepSeconds();
    void handlePlayerDeath(UUID playerId);
    void handlePlayerDisconnect(UUID playerId);
    void handlePlayerReconnect(UUID playerId);
}
```

### `com.puffspark.furgame.bed.BedManager`
```java
public interface BedManager {
    void registerBed(int teamIndex, BlockPos headPos, BlockPos footPos);
    boolean isBedAlive(int teamIndex);
    boolean onBlockBreak(ServerWorld world, BlockPos pos, ServerPlayerEntity player);
    void reset();
}
```

### `com.puffspark.furgame.barrier.BarrierManager`
```java
public interface BarrierManager {
    void spawnBarriers(ServerWorld world);
    void clearAllBarriers(ServerWorld world);
    boolean areBarriersActive();
}
```
