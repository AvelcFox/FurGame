# Context: FurGame Project Orchestration

## Project Overview
- Event: "Fur Games" competitive event (8 teams of 4 players).
- Target platform: Fabric Loader 1.21.1, Java 21, server-side only (clients connect with vanilla 1.21.1 without client mods).
- Strict requirements:
  - No Paper/Bukkit/NeoForge dependencies.
  - Strict phase state machine: WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED -> Lobby.
  - 8 radial sectors from (0,0) with 45° step, boundary checks, BlockDisplay barrier segments.
  - 45 min / 2700s timer, PvP enabled upon WAR phase, barriers removed.
  - Vanilla beds tracked by BedManager, respawn disabled upon bed destruction, team elimination, spectator transition.
  - Full disconnect/reconnect handling, permission level 2+ for admin commands.
  - Unit tests for TerritoryBoundary and GameManager.
  - Automated E2E game lifecycle simulation test.
  - Clean build `./gradlew build`.
