# FurGame Test Infrastructure & Strategy (TEST_INFRA.md)

## 1. Test Philosophy

### 1.1 Opaque-Box, Requirement-Driven Architecture
The testing architecture for **FurGame** is strictly **opaque-box** and **requirement-driven**:
- **Opaque-Box Boundary**: Tests interact exclusively with observable external interfaces: administrative and player commands (`/teamgame`), player lifecycle events (join, leave, disconnect, reconnect, death), boundary collision events, block break triggers, and time-tick progression. Tests never inspect or depend on private implementation fields, internal reflection, or hidden state.
- **Requirement-Driven Assertions**: Every expected value is directly derived from authoritative specifications in `ORIGINAL_REQUEST.md` (R1–R5) and interface contracts in `PROJECT.md`.
- **Decoupled Headless Simulation**: All game logic, territory trigonometric math, state transitions, bed mechanics, and barrier management are decoupled from heavy Minecraft server internals (Netty network stack, OpenGL rendering, Mojang data fixers, NBT file systems) via the `ServerAdapter` abstraction. This enables the entire 32-player match lifecycle to run in a headless JVM environment within `./gradlew test` in under 200 milliseconds.
- **Deterministic Reproducibility**: The simulation runs on a discrete virtual tick clock. Tests are 100% deterministic, eliminating timing flakiness, race conditions, or reliance on real-world system clocks.

### 1.2 Isolation and Zero-Side-Effect Cleanliness
- **Self-Contained Test State**: Each test instantiates a fresh `HeadlessSimulationEnvironment`, independent configuration, and clean adapter recordings. No state leaks across test boundaries.
- **Strict Leak Assertions**: Every test verifies that when a match concludes or resets, zero orphaned `BlockDisplay` entities remain, all players are routed to Lobby, and runtime caches are completely purged.

---

## 2. Feature Inventory & Test Tier Coverage (Tiers 1–4)

The test suite is structured across 4 distinct testing tiers:
- **Tier 1 — Feature Coverage**: Validates core functionality and primary happy paths (minimum 5 tests per feature).
- **Tier 2 — Boundary & Corner Cases**: Stress-tests domain limits, extreme coordinates, illegal commands, invalid rosters, and null/empty inputs (minimum 5 tests per feature).
- **Tier 3 — Cross-Feature Combinations**: Validates pairwise and multi-module interactions (e.g., bed breaking + player disconnect, phase change + collision clamp, command reload + active match).
- **Tier 4 — Real-World Application Scenarios**: Multi-step, end-to-end match scenarios simulating full user workflows from lobby to post-game reset.

| # | Feature | Description | Milestone | Tier 1 (Functional) | Tier 2 (Boundary) | Tier 3 (Cross-Feature) | Tier 4 (E2E Scenario) |
|---|---------|-------------|-----------|----------------------|-------------------|------------------------|-----------------------|
| 1 | Gradle & Loom Setup | Java 21 & Fabric Loader build pipeline | M1 | Clean build, jar task, test task | Malformed build flags, JDK check | Gradle + Loom remapping | Full build verification |
| 2 | Decoupled Configuration | `config.json` loader with R5 defaults | M1 | Load defaults, parse custom JSON | Missing fields, extreme radii, NaN | Config + GameManager init | Match config customization |
| 3 | Lobby Dimension | `furgame:lobby` server-only dimension | M1 | Dimension registration, vanilla client type | Unknown dim fallback, null player | Dimension + Teleport adapter | Match start & return to lobby |
| 4 | Disable Trial Chambers | Worldgen override preventing structure gen | M1 | Feature disabled flag, registry check | Edge biome checks, deepslate depths | Config + Worldgen lifecycle | Pregame exploration safety |
| 5 | Mod Initializer | `FurGameServer` server entrypoint | M1 | Server start hook, event registration | Multiple init calls, null server | ModInit + Adapter binding | Full server boot simulation |
| 6 | Territory Math Model | `TerritoryBoundary` & `Vec2d` (8 sectors, 45°) | M2 | Sector angle checks, radius checks | Origin $(0,0)$, boundary lines, $R \ge 250$ | Territory + Collision checker | Movement across sectors |
| 7 | Sector Membership `isInside` | Angle and radius check without block lists | M2 | Points inside sectors 0–7 | Exactly on ray ($0^\circ, 45^\circ$), outside $R$ | Territory + Player position | Real-time position tracking |
| 8 | Vector Crossing `crossed` | Segment intersection with dividing rays | M2 | Ray crossings between adjacent sectors | Tangent trajectories, opposite sectors | Territory + Movement tick | Ender pearl flight crossing |
| 9 | Nearest Valid Position | Projection into sector interior with 1.0 margin | M2 | Clamping from adjacent sector | Out of world ($R > 250$), near origin | Territory + Snap-back action | Emergency teleport recovery |
| 10 | TerritoryBoundary Unit Tests | JUnit 5 unit tests for all 8 sectors | M2 | Sector coverage for $0^\circ \dots 315^\circ$ | Negative coordinates, float precision | Math + Vector crossing | Geometric simulation suite |
| 11 | `BlockDisplay` Barrier Manager | 40 tinted glass visual segments along 8 rays | M3 | Spawn 40 segments, verify coordinates | Zero radius, extreme heights, yaw calc | Barriers + ServerAdapter | Match visual containment |
| 12 | Barrier Lifecycle & Zero-Leak | Spawn at PREP, despawn at WAR, zero orphans | M3 | Spawn in PREP, despawn in WAR | Server crash cleanup, reload cleanup | Barrier + GamePhase transition | Zero orphaned entities audit |
| 13 | Server Collision Enforcement | 20 Hz tick check intercepting boundary exit | M3 | Block crossing in PREPARATION | Fast velocity, border sliding, clipping | Collision + Player move event | PREP phase containment |
| 14 | Emergency Snap-back | Reset velocity and clamp player back | M3 | Snap-back teleport event, velocity zeroed | Desync far outside, rapid pearl throw | Snap-back + Adapter teleport | Anti-cheat containment |
| 15 | Centralized `GameManager` | State machine: WAITING->STARTING->PREP->WAR->FIN | M4 | Valid state progression, getPhase | Invalid state transitions, double start | GameManager + All sub-managers | Full 9-step match lifecycle |
| 16 | Phase Preparation Timer | 45 min (2700s) server-tick countdown | M4 | 2700s countdown, tick decrement | Tick lag/skip, pause, fast-forward | Timer + Auto WAR transition | Full countdown simulation |
| 17 | Time Display | Action bar / chat broadcasts of prep time | M4 | Periodic broadcast intervals (10m, 5m, 1m) | 0 seconds edge, rapid tick intervals | Timer + Broadcast adapter | Player time awareness |
| 18 | `WAR` Phase Transition | Auto-transition, barrier despawn, PvP enabled | M4 | Transition trigger, barrier despawn | Trigger exactly at tick 54000 | Phase + PvP + Barrier | Transition step 5 simulation |
| 19 | Server PvP Control | PvP disabled in PREP, enabled in WAR | M4 | Block damage in PREP, allow in WAR | Friendly fire between teammates | PvP + TeamManager + Phase | Combat phase simulation |
| 20 | State Machine Unit Tests | JUnit 5 tests for state transitions | M4 | All 5 states and valid transitions | Out-of-order transitions rejected | State machine + Error handling | Robust state transition suite |
| 21 | Team Management | 8 teams of 4 players (`team_1`..`team_8`) | M5 | Assign 4 players to 8 teams (32 total) | Team overflow (>4), duplicate UUID | Team + Player lifecycle | Roster lock and tracking |
| 22 | Vanilla Bed Tracking | `BedManager` tracks base beds and breaks | M5 | Register 8 beds, verify initial state | Broken bed re-registration, null pos | Bed + BlockBreak event | Base defense mechanics |
| 23 | Bed Destruction Semantics | `bedAlive = false` disables respawn, keeps living | M5 | Break bed, verify bedAlive=false | Breaking already destroyed bed | Bed + Team status + Elimination | Bed destruction step 6 |
| 24 | Player Elimination | Death without bed converts to SPECTATOR | M5 | Kill player without bed -> SPECTATOR | Kill player with bed -> respawn alive | Player death + Bed status | Elimination step 7 |
| 25 | Team Elimination | Team eliminated when 0 active players remain | M5 | All 4 players dead without bed -> eliminated | 1 alive player preserves team | Team + Bed + GameManager | Team elimination step 8 |
| 26 | Victory & Match Finish | 1 team remaining triggers victory & lobby return | M5 | 7 teams eliminated -> 1 winner declared | Simultaneous last deaths, tiebreak | Victory + Reset + Lobby | Victory step 8 & 9 |
| 27 | `/teamgame` Admin Commands | `start`, `stop`, `reload`, `set` (op level 2+) | M6 | Execute start/stop/reload with op level 2 | Non-op (level 0/1) access denied | Command + GameManager | Admin control workflow |
| 28 | `/teamgame` Player Commands | `join`, `leave`, `status`, `teams`, `info` | M6 | Join team, query status, list teams | Join full team, leave during match | Command + TeamManager | Player self-service |
| 29 | Pre-Start Validation | Comprehensive validation before start | M6 | Validate 32 players, 8 teams, beds set | Underfilled teams, missing beds | Validation + Command start | Step 2 start validation |
| 30 | Late Join Handling | Unregistered joins during active match | M6 | Route to Lobby or SPECTATOR | Re-connect after being kicked | Player join + Active phase | Late spectator workflow |
| 31 | Reconnect in PREPARATION | Reconnect to team sector with state | M6 | Reconnect in PREP -> team base spawn | Inventory preservation check | Player lifecycle + PREP phase | Reconnect scenario |
| 32 | Reconnect in WAR | Reconnect to game if active, to spec if dead | M6 | Reconnect with active team -> position | Reconnect with eliminated team -> spec | Player lifecycle + WAR phase | Mid-war reconnect scenario |
| 33 | Reconnect in FINISHED | Routed to Lobby World | M6 | Reconnect after match -> Lobby spawn | Stale game state clearing | Player lifecycle + FINISHED phase | Post-game reconnect |
| 34 | Full Match Teardown & Reset | Complete reset ready for subsequent match | M6 | Return to WAITING, reset rosters/beds | Consecutive match execution | Reset + All sub-managers | Idempotent reset step 9 |
| 35 | E2E Headless Simulation | Full 32-player 9-step simulation test suite | M7 | Complete 9-step acceptance criteria | Injected failures, step variations | End-to-end all modules | Master E2E Simulation |
| 36 | Clean Gradle Build Verification | `./gradlew build` passes cleanly with Java 21 | M7 | Build, test, check, jar tasks pass | Non-zero exit on test failure | Full project compilation | Automated CI gate |
| 37 | Adversarial Hardening (Tier 5) | Challenger stress tests, boundary attacks | M8 | High-concurrency events, memory leaks | Pearl glitching, negative coordinates | Security + Forensic audit | Production readiness gate |

---

## 3. Test Architecture

### 3.1 Test Runner Invocation
All tests are executed via Gradle using the JUnit 5 platform:
```bash
# Execute entire test suite (Tiers 1-4)
./gradlew test

# Execute E2E Simulation tests only
./gradlew test --tests "com.puffspark.furgame.e2e.*"

# Execute specific canonical match lifecycle simulation
./gradlew test --tests "com.puffspark.furgame.e2e.GameLifecycleSimulationTest"
```

### 3.2 Pass/Fail Semantics
- **Zero Assertion Tolerances**: Any unexpected state transition, unhandled exception, or mismatched game mode immediately fails the test.
- **Fail-Fast Build Integrity**: Tests execute within Gradle's standard test lifecycle. A single test failure returns exit code `1`, halting CI/CD pipelines.
- **Leak Detection & Assertions**:
  1. *Entity Leak Check*: `adapter.getActiveBarriersCount() == 0` is strictly enforced after transitioning to `WAR` and after match reset in `FINISHED`.
  2. *Player Mode Check*: All 32 players must be in `SURVIVAL` or `ADVENTURE` in the Lobby after match teardown; no dangling `SPECTATOR` states in Lobby.
  3. *State Reset Check*: All 8 teams reset to `eliminated = false`, beds restored to initial coordinates, prep timer reset to 2700s.

### 3.3 Headless Simulation Engine Architecture
The headless simulation engine decouples the game rules and match orchestration from Minecraft's heavy server engine:

```
┌─────────────────────────────────────────────────────────────┐
│                 HeadlessSimulationEnvironment               │
├─────────────────────────────────────────────────────────────┤
│  - Virtual Tick Clock (20 Hz, discrete manual advancing)    │
│  - 32 Simulated Players across 8 Teams                      │
│  - Event Queue: Commands, Block Breaks, Deaths, Movement    │
│  - Territory Geometry Validator (TerritoryBoundary)         │
└──────────────────────────────┬──────────────────────────────┘
                               │ Dispatches Actions
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                         GameManager                         │
│  (WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED)    │
├──────────────────────────────┬──────────────────────────────┤
│  - BedManager                │  - TeamManager               │
│  - BarrierManager            │  - Phase Timer (2700s)       │
└──────────────────────────────┬──────────────────────────────┘
                               │ Records Side-Effects
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                   RecordingTestServerAdapter                │
├─────────────────────────────────────────────────────────────┤
│  - Captures: broadcasts, titles, sounds, teleport events     │
│  - Tracks: player game modes, spawned/active barriers       │
│  - Provides: instant queryable assertions for test cases    │
└─────────────────────────────────────────────────────────────┘
```

#### Key Capabilities of `RecordingTestServerAdapter`:
1. **Teleport Recording**: Captures destination world key, coordinates $(x, y, z)$, yaw, pitch, and timestamps.
2. **Barrier Entity Tracking**: Tracks barrier segments spawned with coordinates, angles, and length; verifies despawn commands.
3. **Player Mode Tracking**: Maps player UUIDs to active game modes (`ADVENTURE`, `SURVIVAL`, `SPECTATOR`).
4. **Message & Sound Auditing**: Logs all chat messages, titles, subtitles, and sound effects broadcast by the server.

---

## 4. Real-World Application Scenarios (Tier 4)

### Scenario 4.1: Canonical 8-Team 32-Player Tournament (The 9-Step Lifecycle)
- **Step 1: Lobby Setup**: 8 teams (`team_1` to `team_8`) populated with 4 players each (32 total players) residing in Lobby World (`furgame:lobby`).
- **Step 2: Start Validation**: Operator issues `/teamgame start`. System validates 8 teams, exactly 4 players per team, valid bed locations. Phase transitions `WAITING -> STARTING -> PREPARATION`.
- **Step 3: Base Teleportation**: All 32 players teleported to their team's base coordinates ($R = 130$ blocks from center at angles $22.5^\circ + k \times 45^\circ$) in `minecraft:overworld`.
- **Step 4: PREPARATION Phase Enforcement**:
  - Exactly 40 `BlockDisplay` barrier segments spawned along the 8 radial dividing rays.
  - Movement across sector boundaries blocked; attempts snap back inside with velocity reset.
  - PvP damage disabled between all players.
- **Step 5: WAR Phase Transition**:
  - Timer advances 45 minutes (54,000 ticks). Phase shifts to `WAR`.
  - All 40 barrier segments despawned; active barrier count drops to 0.
  - Movement boundaries removed; players can traverse the entire 500x500 map.
  - PvP enabled between enemy players; friendly fire remains disabled.
  - Broadcast title and war sound emitted.
- **Step 6: Bed Destruction Mechanics**:
  - Team 2's bed destroyed by an enemy player. `BedManager` marks `bedAlive = false` for `team_2`.
  - Alive players of Team 2 remain active and continue fighting.
- **Step 7: Final Death Elimination**:
  - Player from Team 2 dies while bed is destroyed.
  - Player is converted to `SPECTATOR` mode and marked as eliminated.
- **Step 8: Sequential Elimination & Victory Declaration**:
  - Remaining 3 players of Team 2 eliminated. Team 2 marked `eliminated = true`.
  - Beds of Teams 3 through 8 destroyed and all their players eliminated.
  - Exactly 1 team (`team_1`) remains alive. Winner declared; transition to `FINISHED`.
- **Step 9: Post-Game Teardown & Reset**:
  - All 32 players returned to Lobby World (`furgame:lobby`).
  - Active barrier count verified as exactly 0 (no orphaned entities).
  - Runtime state completely reset, ready for an immediate subsequent match.

### Scenario 4.2: Aggressive Bed Rush & Rapid Elimination
- Early in the `WAR` phase, multiple teams launch simultaneous attacks.
- Three beds are broken within 60 seconds.
- Players with intact beds respawn normally at base; players whose beds were broken are eliminated immediately upon death.
- Validates concurrent bed destruction events and correct independent respawn authorization.

### Scenario 4.3: Disconnect & Reconnect Under Pressure
- **Case A (PREPARATION)**: A player disconnects during `PREPARATION`. The match continues. The player reconnects before `WAR` and is returned to their team's sector base with inventory intact.
- **Case B (WAR with Bed Alive)**: A player disconnects during `WAR` while their bed is alive. On reconnect, they spawn at their team base in `SURVIVAL` mode.
- **Case C (WAR with Team Eliminated)**: A player disconnects, and while offline, their bed is destroyed and all teammates eliminated. On reconnect, the player is routed directly to `SPECTATOR` mode.
- **Case D (Late Joiner)**: An unassigned player joins the server during active `WAR`. The player is routed to `SPECTATOR` mode without being assigned to any team.

### Scenario 4.4: Boundary Violation Stress & Anti-Glitch Snap-Back
- During `PREPARATION`, simulated players attempt:
  - Normal walking across dividing rays.
  - High-speed movement across rays.
  - Throwing ender pearls across sector boundaries.
- The server detects boundary intersection via `TerritoryBoundary.crossed()`, cancels unauthorized movement, and projects the player back into their sector interior with a safe 1.0-block safety margin.

### Scenario 4.5: Last Two Teams Bed Trade & Decisive Showdown
- Both surviving teams (`team_1` and `team_2`) have their beds destroyed simultaneously.
- Neither team can respawn.
- As players fall in combat, eliminated rosters decrease until exactly one player from `team_1` secures the final kill.
- Game immediately detects the last team standing and triggers victory without delay.

### Scenario 4.6: Back-to-Back Match Reset & Idempotency
- A full match completes (Steps 1–9).
- A second match is configured immediately with different player rosters.
- The `/teamgame start` command is validated and executed.
- Verifies that no stale state, leftover bed coordinates, lingering spectators, or orphaned entities from the previous match affect the subsequent game.

---

## 5. Coverage Thresholds

| Test Tier | Description | Minimum Threshold | Status |
|-----------|-------------|-------------------|--------|
| **Tier 1** | Feature Coverage (Primary behavior & happy paths) | $\ge 5$ tests per feature | **ENFORCED** |
| **Tier 2** | Boundary & Corner Cases (Extreme coords, illegal actions) | $\ge 5$ tests per feature | **ENFORCED** |
| **Tier 3** | Cross-Feature Combinations (Pairwise matrix interactions) | Complete pairwise matrix | **ENFORCED** |
| **Tier 4** | Real-World Application Scenarios (Multi-step E2E matches) | All 6 scenarios automated | **ENFORCED** |

---

## 6. Implementation Verification Matrix

| Acceptance Criteria Step | Verified By Test Method | Observable Verification Assertion |
|--------------------------|-------------------------|-----------------------------------|
| **Step 1: 8 teams, 32 players in Lobby** | `testStep1_LobbyTeamsAndRosterSetup()` | 8 teams present, 4 players/team, all in Lobby dimension |
| **Step 2: /teamgame start validation** | `testStep2_TeamGameStartValidation()` | Validation passes; phase shifts `WAITING -> PREPARATION` |
| **Step 3: Base teleportation** | `testStep3_TeleportAllPlayersToBases()` | 32 teleport events; base coords match $R = 130$ sector angles |
| **Step 4: PREPARATION barriers & PvP off** | `testStep4_PreparationBarriersAndPvpDisabled()` | 40 barrier segments active; cross-sector moves blocked; PvP false |
| **Step 5: WAR transition & barriers removed** | `testStep5_WarTransitionAndBarriersDespawned()` | Barriers count == 0; PvP true; friendly fire false; broadcast sent |
| **Step 6: Bed destruction simulation** | `testStep6_BedDestructionSemantics()` | `bedAlive == false`; team living players still in match |
| **Step 7: Player death without bed** | `testStep7_PlayerDeathWithoutBedElimination()` | Victim game mode -> `SPECTATOR`; player marked eliminated |
| **Step 8: Elimination of 7 teams & victory** | `testStep8_SevenTeamsEliminatedOneWinner()` | 7 teams eliminated; 1 winning team declared; phase -> `FINISHED` |
| **Step 9: Teardown & return to Lobby** | `testStep9_MatchFinishTeardownAndLobbyReturn()` | 32 players teleported to Lobby; zero orphaned barriers; state reset |
| **Zero Orphaned Barriers Audit** | `testZeroOrphanedBarriersAudit()` | Active barriers == 0 across all phase transitions and match resets |
