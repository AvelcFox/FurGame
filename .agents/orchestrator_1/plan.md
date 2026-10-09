# Master Execution Plan: FurGame Server Mod (Fabric 1.21.1)

## Overview
Design, implement, and verify a server-side Minecraft mod on Fabric Loader 1.21.1 (Java 21) for the "Fur Games" competitive event (8 teams of 4 players). Must satisfy R1-R5 and all acceptance criteria.

## Phase 0: Survey & Scope Mapping
- Spawn 3 parallel Explorers / Spec Miners:
  - Explorer 1 (Spec Miner): Requirements & Game Rules (R1, R3, R4, R5, commands, bed tracking, player lifecycle, config separation).
  - Explorer 2: Fabric 1.21.1 server architecture, custom dimension registration without client mod, headless test runner / GameTest framework.
  - Explorer 3: Geometry & Visuals (8 radial sectors, collision handling, BlockDisplay barrier segment math).
- Output: Synthesize into `PROJECT.md § Feature Inventory` and Architecture contracts.

## Phase 1: Decomposition & Dual Track Setup
- Create `PROJECT.md` with:
  - Architecture & module layout (`game`, `lobby`, `team`, `territory`, `barrier`, `bed`, `player`, `command`, `config`).
  - Feature Inventory (every feature assigned a milestone).
  - Milestones with dependencies.
  - Interface contracts.
  - Code layout.
- Launch Dual Track:
  - E2E Testing Track: Requirements-driven opaque-box test suite (Tiers 1-4). Outputs `TEST_READY.md`.
  - Implementation Track: Sequential milestones.

## Phase 2: Implementation Milestones
- **M1: Build & Foundation**: Gradle + Fabric Loom, config system (`config.json`/JSON5), `furgame:lobby` server-only dimension setup.
- **M2: Mathematical Geometry**: `TerritoryBoundary` math, 8 sectors (45°), `isInside`, `crossed`, `getNearestValidPosition`, JUnit unit tests.
- **M3: Barriers & Collision**: `BlockDisplay` segmented barriers, spawn/despawn lifecycle, server collision prevention & emergency return.
- **M4: Game State Machine & Timers**: `GameManager` (WAITING -> STARTING -> PREPARATION -> WAR -> FINISHED), phase timers (45m/2700s), PvP toggle, unit tests.
- **M5: Beds, Respawn & Elimination**: `BedManager`, bed tracking, death handling, spectator transition, last team standing win condition.
- **M6: Player Lifecycle & Commands**: `/teamgame` command tree, op level 2+ permissions, disconnect/reconnect state handling.

## Phase 3: Final E2E Integration & Verification (Final Milestone)
- **Phase 3A (Tiers 1-4)**: Execute full automated E2E simulation / GameTest suite until 100% pass.
- **Phase 3B (Tier 5)**: Adversarial coverage hardening (Challengers find edge cases -> Workers fix -> Reviewers verify).
- **Phase 3C**: Forensic Integrity Audit (`teamwork_preview_auditor`).
- Clean build verification: `./gradlew build`.

## Phase 4: Final Handover & Victory Reporting
- Report results and victory to parent agent.
