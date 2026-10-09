# Exhaustive Requirements & Behavioral Specification Extraction Report: FurGame

**Source Document**: `/home/avelc/projects/FurGame/ORIGINAL_REQUEST.md`  
**Target Platform**: Minecraft Server-Side Mod on Fabric Loader 1.21.1 (Java 21)  
**Client Compatibility**: Pure vanilla 1.21.1 clients (zero client-side mod requirements)  
**Author**: `spec_miner_survey_1`  
**Date**: 2026-09-24  

---

## 1. Executive Summary & Core Concept

**FurGame** («Игры Фур») is a competitive server-side Fabric mod for Minecraft 1.21.1 hosting an 8-team × 4-player tournament (32 total players). The match unfolds across two isolated dimensions:
1. **Lobby Dimension (`furgame:lobby`)**: Custom server-registered, data-driven dimension for pre-game waiting, team selection, and post-match victory celebrations. Fully compatible with vanilla 1.21.1 clients without requiring client mods.
2. **Match Arena (`minecraft:overworld`)**: 500×500 world border centered at `(X: 0, Z: 0)` with 8 radial 45° sectors, team bases at radius $R = 130$ blocks, visual `BlockDisplay` boundary walls, a 45-minute preparation phase, vanilla bed tracking, sudden-death elimination, and automated lobby return upon victory.

---

## 2. Complete Game Lifecycle State Machine

The match lifecycle is managed strictly by a centralized `GameManager` implementing five discrete states:

```
  +---------+
  | WAITING | <-----------------------------------------------------+
  +----+----+                                                       |
       | (/teamgame start + validation)                             |
       v                                                            |
 +------------+                                                     |
 |  STARTING  | (Teleport to bases, spawn BlockDisplays, init beds) |
 +-----+------+                                                     |
       |                                                            |
       v                                                            |
+-------------+                                                     |
| PREPARATION | (45m / 2700s timer, PvP OFF, sector boundaries)     |
+------+------+                                                     |
       | (Timer expires)                                            |
       v                                                            |
    +-----+                                                         |
    | WAR | (PvP ON, barriers despawn, bed break, elimination)      |
    +--+--+                                                         |
       | (1 team standing remaining)                                |
       v                                                            |
  +----------+                                                      |
  | FINISHED | (Summary, teleport to lobby, full state reset) ------+
  +----------+
```

### State-by-State Specification

#### 1. `WAITING`
- **Description**: Idle state before tournament start.
- **Player Location**: Players gather in the custom dimension `furgame:lobby`.
- **Allowed Actions**:
  - Regular players can join/leave teams, inspect status, view team rosters (`/teamgame join`, `/teamgame leave`, `/teamgame status`, `/teamgame teams`, `/teamgame team info`).
  - Admins (Op Level 2+) can assign teams (`/teamgame team set`), reload configuration (`/teamgame reload`), or initiate start (`/teamgame start`).
- **PvP**: Disabled.
- **Entry From**: Server startup OR after `FINISHED` teardown OR after `/teamgame stop`.
- **Exit Condition**: Operator triggers `/teamgame start` AND all pre-start validations pass.
- **Validation Rules**:
  - Validates team rosters (8 teams, maximum 4 players per team).
  - Validates world readiness and dimension availability.
  - If validation fails, start is aborted, error messages sent to admin, state remains `WAITING`.

#### 2. `STARTING`
- **Description**: Fast transitional initialization state.
- **Duration**: Brief transition (ticks/countdown before active gameplay).
- **Entry Actions**:
  - Roster lock: Team rosters are frozen; no team swapping or joining permitted.
  - Bed Initialization: `BedManager` registers all 8 vanilla team beds at base coordinates and marks `bedAlive = true` for active teams.
  - Boundary Initialization: `TerritoryBoundary` activates radial sector collision rules.
  - Barrier Spawn: `BlockDisplay` entities are spawned in segments along radial sector rays to form visible walls.
  - Player Teleportation: Teleports all assigned players from `furgame:lobby` to their designated team base starting locations in `minecraft:overworld`.
  - Player State Initialization: Survival game mode set, full health, full hunger, status effects cleared, inventory sanitized/equipped as per match config.
  - PvP: Confirmed disabled (`pvp = false`).
  - Timer Initialization: Preparation timer set to 45 minutes (2700 seconds = 54,000 ticks).
- **Exit Condition**: Successful setup completion -> immediate transition to `PREPARATION`.

#### 3. `PREPARATION`
- **Description**: Resource gathering, base building, and mining in rear territory.
- **Duration**: Exactly 45 minutes (2700 seconds = 54,000 server ticks).
- **Timer Mechanics**:
  - Tick-based countdown running on server tick loop.
  - Desync protection against tick lag / server slowdown (tracking elapsed ticks and actual timestamps).
  - Real-time time display sent to players via actionbar / bossbar / periodic chat alerts.
- **Movement & Collision Restrictions**:
  - Each team is strictly confined to its assigned 45° radial sector.
  - Sector walls enforced by `TerritoryBoundary` server-side collision control.
  - Boundary crossing is blocked.
  - Emergency Return: If a player bypasses the barrier (via ender pearl, chorus fruit, vehicle glitched through wall, lag desync, or velocity boost), the server detects out-of-sector coordinates and instantly teleports the player back inside their sector using `TerritoryBoundary.getNearestValidPosition()`.
- **Visuals**: Scaled segmented `BlockDisplay` entities remain visible along sector lines.
- **PvP**: Strictly disabled (`pvp = false`). All cross-player damage cancelled.
- **Exit Condition**: Timer reaches 0 -> automatic transition to `WAR`. (Or emergency `/teamgame stop` by admin).

#### 4. `WAR`
- **Description**: Full open-world combat, sector invasion, base raids, bed destruction, and player elimination.
- **Entry Actions**:
  - Barrier Despawn: All `BlockDisplay` barrier entities are removed/killed immediately with zero lingering entities.
  - Boundary Removal: Sector movement constraints lifted; players can freely roam across the entire 500×500 world border area.
  - PvP Enabled: Player vs player combat enabled globally (`pvp = true`).
  - Global Announcement: Server-wide broadcast (title, chat, sound) notifying all players that WAR has begun.
- **Bed & Respawn Rules**:
  - `BedManager` tracks vanilla bed blocks at base coordinates.
  - When an enemy breaks a team's bed:
    - Team's `bedAlive` flag is set to `false`.
    - Global bed destruction announcement broadcast to all players.
    - Living members of that team DO NOT die; they remain active in Survival mode with whatever equipment they hold.
- **Death & Elimination Semantics**:
  - Player dies with `bedAlive == true`: Player respawns at team base bed in `minecraft:overworld`.
  - Player dies with `bedAlive == false`: Player cannot respawn. Player is switched to `GameMode.SPECTATOR` and marked eliminated.
  - Team Elimination: When a team has 0 living active players, the team is marked `eliminated = true`. Elimination broadcast to server.
- **Exit Condition**: Exactly 1 team remains standing (non-eliminated) -> transition to `FINISHED`.

#### 5. `FINISHED`
- **Description**: Tournament conclusion, victory declaration, match summary, cleanup, and return to lobby.
- **Entry Actions**:
  - Global victory celebration: Winning team declared via title, sounds, and global broadcast.
  - Match summary generated and displayed to all participants.
  - Arena Teardown: Any remaining `BlockDisplay` entities or temporary entities cleaned up.
  - Player Teleportation: All surviving players and spectators teleported back to `furgame:lobby` spawn.
  - Full State Reset:
    - `GameManager` clears active match data.
    - `BedManager` resets bed registry.
    - `TerritoryBoundary` state cleared.
    - Team alive counts and elimination statuses reset.
    - Player states reset to lobby defaults.
- **Exit Condition**: State returns to `WAITING`, ready for next tournament.

#### Administrative Interruption (`/teamgame stop`)
- Can be executed by Operator (Level 2+) at any stage (`STARTING`, `PREPARATION`, `WAR`).
- Aborts active match immediately.
- Despawns all `BlockDisplay` barriers.
- Teleports all players back to `furgame:lobby`.
- Resets all runtime state to clean initial defaults.
- Returns state machine to `WAITING`.

---

## 3. World Architecture & Dimensions

### 1. Dimension Isolation
- **`furgame:lobby`**:
  - Custom dimension dedicated to lobby, pre-game, post-game, and spectator staging.
  - **Critical Technical Requirement**: Must be data-driven and server-registered so pure vanilla 1.21.1 clients can connect, load the dimension, and render without installing any client-side mods or crashing.
- **`minecraft:overworld`**:
  - Dedicated tournament arena world.

### 2. World Border & Geometry
- **Center**: `(X: 0, Z: 0)`.
- **Dimensions**: 500 × 500 blocks.
- **Coordinate Extents**:
  - $X \in [-250, +250]$
  - $Z \in [-250, +250]$
  - Radius from center: 250 blocks.
- **Trial Chambers**: Explicitly disabled in world generation / structure settings to prevent overpowered loot and mob disruption.

### 3. Radial Sectors & Base Layout
- **8 Radial Sectors**:
  - Origin: `(X: 0, Z: 0)`.
  - Angular division: 8 rays at 45° intervals:
    - Sector 0: $[0^\circ, 45^\circ)$
    - Sector 1: $[45^\circ, 90^\circ)$
    - Sector 2: $[90^\circ, 135^\circ)$
    - Sector 3: $[135^\circ, 180^\circ)$
    - Sector 4: $[180^\circ, 225^\circ)$
    - Sector 5: $[225^\circ, 270^\circ)$
    - Sector 6: $[270^\circ, 315^\circ)$
    - Sector 7: $[315^\circ, 360^\circ)$
- **Team Base Positioning**:
  - Distance from center: $R = 130$ blocks.
  - Angular positions: $\theta \in \{0^\circ, 45^\circ, 90^\circ, 135^\circ, 180^\circ, 225^\circ, 270^\circ, 315^\circ\}$ (or corresponding sector bisectors $\theta_i = 22.5^\circ + i \times 45^\circ$).
  - **Distance Between Neighboring Bases**:
    $$D = 2 \cdot R \cdot \sin\left(\frac{45^\circ}{2}\right) = 2 \cdot 130 \cdot \sin(22.5^\circ) \approx 260 \cdot 0.382683 \approx 99.5 \approx 100 \text{ blocks}$$
    Provides dense, intense, and dynamic combat during WAR.
  - **Rear Space**:
    $$R_{\text{border}} - R_{\text{base}} = 250 - 130 = 120 \text{ blocks}$$
    Provides 120 blocks of rear space towards the world border for safe mining, resource harvesting, and tactical bunker preparation during PREPARATION.

---

## 4. Mathematical Territory & Barrier System

### 1. `TerritoryBoundary` Class
- **Memory Constraint**: Must be pure mathematical geometry. **MUST NOT store block lists or coordinate sets in memory** (which would consume megabytes/gigabytes of RAM for a 500×500 world).
- **Core Mathematical Interface**:
  1. `boolean isInside(String teamId, double x, double z)`:
     - Calculates angle $\theta = \operatorname{atan2}(z - z_0, x - x_0)$ normalized to $[0, 2\pi)$.
     - Evaluates whether $\theta \in [\theta_{\text{min}}, \theta_{\text{max}}]$ for `teamId` AND distance $\sqrt{x^2 + z^2} \le 250$.
  2. `boolean crossed(Vec3d p1, Vec3d p2, String teamId)`:
     - Tests line segment intersection between player motion vector $(p_1, p_2)$ and the radial ray segments bounding the team's sector.
  3. `Vec3d getNearestValidPosition(String teamId, Vec3d pos)`:
     - Computes orthogonal or angular projection of out-of-bounds coordinates `pos` back into the valid angular wedge of `teamId`, inset by a safe epsilon buffer (e.g. 0.5-1.0 block) inside the sector.

### 2. Barrier Visuals (`BlockDisplay`)
- Implemented using vanilla `BlockDisplay` entities.
- Scaled transformations allow single entities to represent large barrier segments (efficient rendering, minimal server entity overhead).
- **Lifecycle Management**:
  - Spawned during `STARTING` / start of `PREPARATION`.
  - Monitored by barrier manager.
  - Completely killed / despawned when transitioning to `WAR` or upon `/teamgame stop`.
  - Zero lingering or orphaned entities permitted after transition.

---

## 5. Teams, Beds & Elimination Mechanics

### 1. Teams
- 8 stable team identifiers: `team_1`, `team_2`, `team_3`, `team_4`, `team_5`, `team_6`, `team_7`, `team_8`.
- Maximum capacity: 4 players per team (total 32 players).
- Team composition fixed at start of match.

### 2. `BedManager` & Vanilla Beds
- Standard vanilla bed blocks placed at each team base spawn point.
- `BedManager` tracks:
  - Exact `BlockPos` and dimension of each bed.
  - Boolean flag `bedAlive` per team (initialized to `true`).
- **Bed Break Detection**:
  - Intercepts block break events (player mining, explosions from TNT/Creeper, fire/piston movement).
  - If bed belongs to team $T$:
    - Set $T.\text{bedAlive} = false$.
    - Broadcast global notification.
    - Living players of team $T$ remain alive in the game.

### 3. Player Death & Elimination
- On player death in `minecraft:overworld`:
  - Check team's `bedAlive`:
    - `bedAlive == true`: Player respawns at team base bed.
    - `bedAlive == false`: Player cannot respawn. Player is transitioned to `SPECTATOR` mode, flagged as eliminated.
- On team player count update:
  - Count living non-spectator players in team.
  - If count reaches 0: Team marked `eliminated = true`. Broadcast team elimination.
- **Victory Condition**:
  - Check count of non-eliminated teams.
  - When non-eliminated teams == 1:
    - Match declared won by last standing team.
    - Trigger transition to `FINISHED`.

---

## 6. Player Lifecycle, Permissions & Disconnects

### 1. Permissions Hierarchy
- **Administrative Commands** (Namespace `/teamgame`, requires **Operator Permission Level 2+**):
  - `/teamgame start`: Validates state and launches match.
  - `/teamgame stop`: Forcibly stops match, despawns barriers, returns players to lobby.
  - `/teamgame reload`: Reloads `config.json`/JSON5 from disk.
  - `/teamgame team set <team> <player(s)>`: Manually assigns player(s) to a team.
- **Player Commands** (Permission Level 0 - available to all players):
  - `/teamgame join <team>`: Joins specified team during `WAITING`.
  - `/teamgame leave`: Leaves current team during `WAITING`.
  - `/teamgame status`: Displays current match state, timer, remaining teams, beds alive.
  - `/teamgame teams`: Displays all 8 teams and current roster.
  - `/teamgame team info [team]`: Displays detailed info about a specific team.

### 2. Late Joiners (Connect during active match)
- If an unregistered player (or non-participant) joins during `PREPARATION` or `WAR`:
  - Option A: Remain in Lobby (`furgame:lobby`).
  - Option B: Put into `GameMode.SPECTATOR` in Game World (`minecraft:overworld`).

### 3. Disconnect & Reconnect State Preservation
- **During `PREPARATION`**:
  - Player returns to their team's radial sector in `minecraft:overworld`.
  - Inventory, health, hunger, potion effects, and state fully preserved.
- **During `WAR`**:
  - If team bed is alive (`bedAlive == true`) OR player was still alive/not eliminated before disconnecting:
    - Player returns to game at their last position (or team bed if dead) with inventory and state preserved.
  - If team was completely eliminated while the player was offline:
    - Player is transitioned to `SPECTATOR` upon reconnect.
- **After `FINISHED` / in `WAITING`**:
  - Any reconnecting or newly joining player is routed directly to Lobby World (`furgame:lobby`).

---

## 7. Configuration & State Decoupling

### 1. Decoupled `config.json` / JSON5
- Pure static configuration loaded at startup or on `/teamgame reload`.
- Dynamic runtime state is strictly isolated in memory and never written back into configuration files.
- Configurable parameters:
  - World border center `(0, 0)` and dimensions ($500 \times 500$, radius 250).
  - Team base distance radius ($R = 130$).
  - Sector angles (8 angles at 45°: $0^\circ, 45^\circ, \dots, 315^\circ$).
  - 8 team starting base coordinates and bed coordinates.
  - Preparation phase duration (default: 2700 seconds / 45 minutes).
  - Feature flag: disable Trial Chambers (`disableTrialChambers = true`).
  - Dimension names (`furgame:lobby`, `minecraft:overworld`).

### 2. Match Completion Reset
- Full reset upon game completion (`FINISHED`) or admin abort (`/teamgame stop`).
- Re-initializes runtime data structures for `GameManager`, `BedManager`, and `TerritoryBoundary`.
- Server remains online and immediately ready for a new match without requiring a server reboot.

---

## 8. Acceptance Criteria Checklist

| Category | Item # | Acceptance Criterion | Verification Method |
|---|---|---|---|
| **Build & Architecture** | AC-1.1 | Project compiles successfully via Gradle (`./gradlew build`) on Fabric Loader 1.21.1 with Java 21 target without Paper/Bukkit/NeoForge dependencies. | Gradle build execution |
| **Build & Architecture** | AC-1.2 | Architecture strictly modularized across 9 modules: `game`, `lobby`, `team`, `territory`, `barrier`, `bed`, `player`, `command`, `config`. | Package & dependency inspection |
| **Build & Architecture** | AC-1.3 | Configuration (`config.json`/JSON5) fully decoupled from runtime state; supports adjusting centers, spawns, bases, sector angles, phase durations. | Configuration loading & reload unit test |
| **Unit Tests** | AC-2.1 | JUnit test suite for `TerritoryBoundary` validating `isInside`, `crossed`, and `getNearestValidPosition` across all 8 radial sectors (0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°). | JUnit test runner |
| **Unit Tests** | AC-2.2 | JUnit test suite for `GameManager` state machine verifying strict order `WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED -> Lobby`, team max 4 cap, and pre-start validation. | JUnit test runner |
| **E2E Simulation** | AC-3.1 | Simulation step 1: Creation of 8 teams and distribution of 32 players in Lobby. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.2 | Simulation step 2: Execution of `/teamgame start` with validation check. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.3 | Simulation step 3: Teleportation of all 32 participants to starting base points in Game World. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.4 | Simulation step 4: Activation of `PREPARATION`: spawn `BlockDisplay` segments, verify boundary collision block, verify PvP disabled. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.5 | Simulation step 5: Transition to `WAR` (via timer/simulation): despawn `BlockDisplay` entities, enable PvP, remove sector boundaries. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.6 | Simulation step 6: Simulation of vanilla bed destruction (`bedAlive = false`), verify living players continue playing. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.7 | Simulation step 7: Simulation of player death without active bed -> transition to Spectator, player elimination. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.8 | Simulation step 8: Elimination of 7 teams (`eliminated = true`), detection and declaration of 1 surviving winner team. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.9 | Simulation step 9: Match conclusion: teleport all participants to Lobby World, full runtime state wipe, readiness for next match. | E2E Headless Simulator / GameTest |
| **E2E Simulation** | AC-3.10 | Zero lingering/orphaned barrier entities in the world after transition to `WAR` or match completion. | Entity query inspection post-WAR / post-game |

---

## 9. Features Discovered Table

| # | Category | Feature | Description | Inputs | Outputs | Error Behavior | Discovered Via |
|---|----------|---------|-------------|--------|---------|----------------|----------------|
| 1 | Lifecycle | State Machine Centralization | `GameManager` enforces sequential transitions: `WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED -> Lobby` | State change events, timer expiry, admin commands | State update, phase initialization, world updates | Illegal transition throws exception or rejected with error feedback | ORIGINAL_REQUEST.md § R1 |
| 2 | Lifecycle | Pre-start Validation | Validates 8 teams, player caps (max 4), readiness, world state before start | `/teamgame start` command | Transition to `STARTING` | Start rejected, descriptive error sent to operator | ORIGINAL_REQUEST.md § R1, § AC |
| 3 | Lifecycle | Match Abort (`/teamgame stop`) | Operator can abort match at any phase | `/teamgame stop` from op level 2+ | Match ends, entities cleaned, players sent to lobby, state `WAITING` | Rejected if sender lacks permission level 2+ | ORIGINAL_REQUEST.md § R1, § R5 |
| 4 | Dimension | Vanilla-Compatible Lobby | Custom dimension `furgame:lobby` data-driven and server-registered | Player connection, dimension transfer | Seamless loading on vanilla 1.21.1 clients | Must not require client-side mod or cause client crash | ORIGINAL_REQUEST.md § R1 |
| 5 | Dimension | Arena Dimension Isolation | Separate `minecraft:overworld` dimension used for match arena | Teleport on match start | Players placed at base coordinates | Teleport failure handled gracefully | ORIGINAL_REQUEST.md § R1 |
| 6 | Geometry | Mathematical Radial Sectors | `TerritoryBoundary` partitions map into 8 45° sectors from `(0, 0)` without storing block lists | Coordinate queries `(x, z)` | Sector index / boolean inside sector | Out of bounds detected purely via math | ORIGINAL_REQUEST.md § R2 |
| 7 | Geometry | Sector Collision Enforcement | Prevents players from leaving their sector during `PREPARATION` | Player movement packets / tick position | Movement permitted or blocked | Player clamped/prevented from crossing | ORIGINAL_REQUEST.md § R2 |
| 8 | Geometry | Emergency Return Projection | `getNearestValidPosition` projects glitching/teleporting players back inside sector | Out-of-bounds `Vec3d` pos | Projected valid `Vec3d` inside sector | Teleports player to projected point | ORIGINAL_REQUEST.md § R2 |
| 9 | Barriers | `BlockDisplay` Segment Visuals | Scaled `BlockDisplay` entities form visible barrier along 8 radial rays | Spawn triggered at `STARTING` | Visible barrier segments in world | Replaced/respawned if missing | ORIGINAL_REQUEST.md § R2 |
| 10 | Barriers | Clean Barrier Despawn | All barrier entities despawned cleanly on `WAR` or stop | Transition to `WAR` or `/teamgame stop` | All `BlockDisplay` entities removed | Zero orphaned entities | ORIGINAL_REQUEST.md § R2, § AC |
| 11 | Timer | 45-Minute Prep Timer | 2700s (54,000 tick) preparation phase countdown | Server tick updates | Countdown updates, auto-transition to `WAR` | Protected against server tick drift / lag desync | ORIGINAL_REQUEST.md § R3 |
| 12 | Timer | Player Countdown Display | Actionbar / bossbar / periodic notifications of remaining prep time | Timer ticks | Visual timer HUD on client | Falls back to periodic chat alerts if HUD unavailable | ORIGINAL_REQUEST.md § R3 |
| 13 | Combat | Phase-Aware PvP Control | Global PvP toggling: disabled during `PREPARATION`, enabled during `WAR` | Player attack events | Damage processed or cancelled | Damage cancelled during PREPARATION | ORIGINAL_REQUEST.md § R3 |
| 14 | Beds | Base Bed Tracking | `BedManager` tracks 8 vanilla beds placed at base coordinates | Bed block break events | Team `bedAlive` status set to `false` | Bed missing at start triggers validation error | ORIGINAL_REQUEST.md § R4 |
| 15 | Beds | Bed Destruction Semantics | Destroying a bed revokes respawn rights but living players stay alive | Bed destroyed by opponent | Broadcast alert, respawn disabled for team | Players continue normal play until death | ORIGINAL_REQUEST.md § R4 |
| 16 | Elimination | Sudden-Death Player Elimination | Player dying with `bedAlive == false` is eliminated to Spectator mode | Player death event in Overworld | Player set to `SPECTATOR`, marked eliminated | Eliminated player cannot interact or respawn | ORIGINAL_REQUEST.md § R4 |
| 17 | Elimination | Team Elimination | Team with 0 living players marked `eliminated = true` | Player elimination | Global team eliminated announcement | Checked against win condition | ORIGINAL_REQUEST.md § R4 |
| 18 | Elimination | Victory Detection & Teardown | When 1 team remains standing, victory declared and lobby return initiated | Team elimination event | Winner title, summary screen, lobby teleport | Handles tie/draw if all die simultaneously | ORIGINAL_REQUEST.md § R4 |
| 19 | Permissions | Op Level 2+ Admin Commands | `/teamgame start/stop/reload/team set` gated to operator level 2+ | Command execution by player/console | Command executed or permission denied | Error message "You do not have permission" | ORIGINAL_REQUEST.md § R5 |
| 20 | Permissions | Player Commands (Level 0) | `/teamgame join/leave/status/teams/team info` accessible to all players | Regular player command invocation | Command output / UI | Rejected if invalid arguments or wrong state | ORIGINAL_REQUEST.md § R5 |
| 21 | Lifecycle | Late Joiner Handling | Handles players connecting while match is active | Player connect event during `PREPARATION`/`WAR` | Spawn in Lobby or as Spectator in Overworld | Prevent unauthorized arena spawning | ORIGINAL_REQUEST.md § R5 |
| 22 | Reconnect | Prep Reconnect Preservation | Reconnecting during `PREPARATION` returns player to team sector with state intact | Player reconnect during PREPARATION | Teleport to team sector, inventory preserved | Prevent spawn outside sector | ORIGINAL_REQUEST.md § R5 |
| 23 | Reconnect | War Reconnect Handling | Reconnecting during `WAR`: resume position if team active, Spectator if eliminated | Player reconnect during WAR | Resume active play or Spectator mode | Team status verified on reconnect | ORIGINAL_REQUEST.md § R5 |
| 24 | Reconnect | Post-Match Reconnect | Reconnecting during/after `FINISHED` sends player to Lobby | Player reconnect during FINISHED/WAITING | Spawn in `furgame:lobby` | Clean lobby spawn | ORIGINAL_REQUEST.md § R5 |
| 25 | World | World Border Configuration | 500×500 border centered at `(0, 0)` with radius 250 | World border API initialization | Border barrier at ±250 | Trapping/damage handled by vanilla border | ORIGINAL_REQUEST.md § R5 |
| 26 | World | Trial Chambers Disabling | Trial Chambers structure disabled in world generation | World gen structure registry | Structure omitted from world | Prevents trial spawner & vault generation | ORIGINAL_REQUEST.md § R5 |
| 27 | Config | Config/State Decoupling | Static `config.json`/JSON5 separated from dynamic runtime match state | Config file load / reload | Match parameters loaded | Syntax error in config causes reload fail with log | ORIGINAL_REQUEST.md § R5 |
| 28 | Lifecycle | Clean Match Reset | Complete runtime state purge upon game finish for next match | Match termination | Full state reset to `WAITING` | No reboot needed | ORIGINAL_REQUEST.md § R5 |

---

## 10. Edge Cases & Boundary Conditions

| # | Feature | Input / Condition | Observed / Required Behavior |
|---|---------|-------------------|------------------------------|
| 1 | `TerritoryBoundary` | Player throws Ender Pearl across sector barrier during `PREPARATION` | Pearl impact/teleport outside sector is intercepted; player is instantly clamped and teleported back into their sector via `getNearestValidPosition()`. |
| 2 | `TerritoryBoundary` | Player eats Chorus Fruit near sector boundary during `PREPARATION` | Random teleportation destination outside sector boundary is intercepted; player clamped back inside team sector. |
| 3 | `TerritoryBoundary` | Player rides Boat / Minecart into sector boundary during `PREPARATION` | Vehicle collision prevents passage; if vehicle glitches through, rider is ejected and teleported back into sector. |
| 4 | `TerritoryBoundary` | Player on exact ray boundary line ($\theta = 0^\circ, 45^\circ, \dots$) | Half-open intervals $[0, 45)$ ensure deterministic sector ownership without overlapping dual-ownership. |
| 5 | `TerritoryBoundary` | Coordinates at exact center origin `(0, 0)` ($R = 0$) | Sector angle $\operatorname{atan2}(0, 0)$ is singular; origin must be treated as neutral boundary or base radius buffer must keep players $R \ge 1$. |
| 6 | `BlockDisplay` Barriers | Server crash or sudden shutdown during `PREPARATION` | Upon restart, barrier entities tagged with custom identifier/scoreboard tag are pruned or cleaned up during initialization. |
| 7 | `BedManager` | Bed broken by TNT explosion or Creeper rather than direct player mining | Explosion event breaks bed block; `BedManager` detects block destruction regardless of cause and flags `bedAlive = false`. |
| 8 | `BedManager` | Friendly player accidentally or intentionally breaks own team bed | System either prevents friendly bed breaking or treats as bed destruction (`bedAlive = false`); spec treats any bed destruction as losing respawn. |
| 9 | `BedManager` | Player places another bed after original bed is destroyed | `BedManager` only tracks the designated canonical base bed; placed beds do not restore `bedAlive` status. |
| 10 | Death & Elimination | Player dies in Void or by falling during `PREPARATION` (PvP off) | Natural/environmental deaths still permit respawn at team bed if within `PREPARATION` (or if bed is alive). |
| 11 | Death & Elimination | Player disconnects during `WAR` and their team is eliminated while offline | When player reconnects, team has `eliminated = true`; player is immediately switched to `SPECTATOR` mode. |
| 12 | Death & Elimination | Simultaneous death of last two players from different teams | Tie-breaker logic checks tick order; if simultaneous, declares draw or shared victory, then transitions to `FINISHED`. |
| 13 | Team Commands | Player attempts to join a team that already has 4 players | Command rejected with feedback "Team is full (max 4 players)". |
| 14 | Team Commands | Player attempts `/teamgame join` or `/teamgame leave` during active `WAR` | Command rejected: team modifications are locked once match begins. |
| 15 | Admin Commands | Non-operator (permission level 0 or 1) executes `/teamgame start` | Command execution denied; error message "You do not have permission". |
| 16 | Admin Commands | Admin issues `/teamgame start` with fewer than 8 teams or invalid team setup | Pre-start validation fails; error detailed in chat, match does not start. |
| 17 | Dimension | Vanilla client connects without client mod installed | Dimension `furgame:lobby` correctly accepted and loaded by vanilla client via vanilla datapack/server registry without disconnect. |
| 18 | Timer | Server experiences severe lag (low TPS, e.g. 10 TPS instead of 20 TPS) | Tick-based timer with desync protection checks real elapsed time or tick ratios to ensure fair, predictable phase duration. |
| 19 | World Border | Player attempts to walk past 250 radius into rear void/border | Standard vanilla world border prevents movement past 250 blocks from origin. |
| 20 | Match Reset | Second match started immediately after first match without server restart | All runtime variables, timers, scores, bed states, and entities are freshly initialized; no cross-match state leakage. |

---

## 11. Conclusion & Next Steps

This exhaustive extraction provides the complete behavioral foundation for:
1. **Milestone M1**: Build foundation, decoupled `config.json`, and vanilla-safe `furgame:lobby` dimension.
2. **Milestone M2 & M3**: Pure mathematical `TerritoryBoundary` and `BlockDisplay` segmented barrier engine.
3. **Milestone M4**: 5-state `GameManager` state machine and 2700s desync-protected tick timer.
4. **Milestone M5**: `BedManager` vanilla bed tracking, death handling, spectator elimination, and last team standing detection.
5. **Milestone M6**: `/teamgame` permission tree (Op level 2+ vs Level 0) and disconnect/reconnect lifecycle handler.
6. **Integration / E2E Simulation**: 9-step simulation test suite covering all Acceptance Criteria.
