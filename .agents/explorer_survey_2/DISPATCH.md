## 2026-09-24T11:32:11Z
You are explorer_survey_2, working in /home/avelc/projects/FurGame/.agents/explorer_survey_2/.
Your task is to investigate the technical architecture and Gradle/Fabric Loom ecosystem for a server-side Fabric 1.21.1 mod (Java 21).
Authoritative request: /home/avelc/projects/FurGame/ORIGINAL_REQUEST.md.
You are read-only. Do NOT modify source code files.

Investigate and report on:
1. Fabric Loom & Gradle build configuration:
   - Fabric Loader version (e.g. 0.16.x), Fabric API for 1.21.1, Java 21 toolchain.
   - Gradle wrapper and plugins needed (fabric-loom).
   - Strict constraint: NO Paper/Bukkit/NeoForge dependencies. Must be pure Fabric server mod.
   - How to ensure clean build `./gradlew build` succeeds.
2. Custom Dimension Registration for Vanilla 1.21.1 Clients:
   - How to register and supply furgame:lobby dimension purely on the server side so vanilla Minecraft 1.21.1 clients can connect without any client-side mod installed.
   - Inspect Minecraft 1.21.1 dimension mechanics: data pack dimension types / dimensions or server registry dynamic registration. How does vanilla client handle server-sent custom dimensions in 1.21.1?
3. Game Lifecycle & Server Hook Architecture:
   - ServerTickEvents, ServerPlayerEvents, ServerPlayConnectionEvents (disconnect, reconnect, join).
   - Bed interaction and destruction listening: BlockBreakEvent / PlayerBlockBreakEvents or ServerWorldMixin / BlockState checks.
   - PvP toggle mechanics: ServerPlayEntityEvents, AttackEntityCallback, or team friendly-fire / server PvP settings.
4. Testing Architecture:
   - Unit test architecture: JUnit 5 for TerritoryBoundary math, GameManager state machine without needing full Minecraft server bootstrap.
   - Headless E2E Simulation / GameTest architecture: How to run the automated lifecycle simulation (8 teams, 32 players, start, prep, war, bed break, elimination, finish) in headless CI / `./gradlew test` or Fabric GameTest runner.
   - Architecture recommendations to decouple game logic into clean, testable interfaces so simulation can run without GUI/network latency.

Write your full findings to /home/avelc/projects/FurGame/.agents/explorer_survey_2/report.md and handoff.md.
When finished, send a message to parent with your summary and file path.
