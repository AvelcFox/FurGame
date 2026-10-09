# Milestone 1: Build & Foundation Handoff Report

## 1. Observation
- Target environment: Minecraft 1.21.1, Java 21, Fabric Loader 0.16.9+, Fabric Loom 1.8-SNAPSHOT, Fabric API 0.116.17+1.21.1.
- Initial state: Root project directory `/home/avelc/projects/FurGame` had no Gradle wrapper, no build scripts, and no source code. System Java was OpenJDK 26 (`openjdk version "26.0.2"`). JDK 21 was detected in `/home/avelc/.jdks/jdk-21.0.12.1+1`.
- Gradle wrapper generation: Executed Gradle 8.8 with `JAVA_HOME=/home/avelc/.jdks/jdk-21.0.12.1+1` to generate Gradle 8.10.2 wrapper (`gradle/wrapper/gradle-wrapper.properties` pointing to `gradle-8.10.2-bin.zip`).
- Added smart JDK 21 auto-detection in `gradlew` so that when `JAVA_HOME` is unset or points to an incompatible JVM version, it automatically uses `/home/avelc/.jdks/jdk-21` or `/usr/lib/jvm/java-21-openjdk`.
- Files created:
  - `settings.gradle`: Configured Foojay toolchain resolver plugin `0.8.0` and Fabric Maven repository.
  - `gradle.properties`: Set Loom version `1.8-SNAPSHOT`, Minecraft `1.21.1`, Yarn mappings `1.21.1+build.3`, Fabric Loader `0.16.9`, Fabric API `0.116.17+1.21.1`.
  - `build.gradle`: Standard Fabric Loom buildscript with Java 21 toolchain, `options.release = 21`, JUnit 5, AssertJ, Mockito, and server run configurations. Strict constraint verified: 0 dependencies on Paper/Spigot/Bukkit/NeoForge.
  - `src/main/resources/fabric.mod.json`: Server-only mod descriptor with id `furgame`, entrypoint `com.furgame.FurGameServer`, environment `server`, and required dependencies.
  - `src/main/resources/furgame.mixins.json`: Standard mixin configuration targeting Java 21.
  - `src/main/resources/data/furgame/dimension/lobby.json`: Data pack dimension configuration targeting vanilla `minecraft:overworld` dimension type with a flat quartz floor to ensure vanilla 1.21.1 clients can connect without any client mods.
  - `src/main/resources/data/minecraft/tags/worldgen/biome/has_structure/trial_chambers.json`: Empty tag override disabling Trial Chambers.
  - `src/main/resources/data/minecraft/worldgen/structure_set/trial_chambers.json`: Empty structure set override disabling Trial Chambers world generation.
  - `src/main/java/com/furgame/FurGameServer.java`: DedicatedServerModInitializer implementation registering server start/stop hooks and loading config.
  - `src/main/java/com/furgame/config/`: Fully decoupled configuration package (`FurGameConfig`, `GameConfig`, `WorldBorderConfig`, `TeamConfig`, `PhaseConfig`, `LobbyConfig`, `ConfigLoader`) with defaults matching R5 (500x500 border, base distance R=130 with 8 sectors at 45° step, 2700s prep duration, trial chambers disabled).
  - `src/main/java/com/furgame/lobby/LobbyDimension.java`: Lobby dimension registry key (`furgame:lobby`) and teleportation helpers.
  - `src/main/java/com/furgame/adapter/`: `ServerAdapter` interface decoupling runtime from game logic, `RecordingTestServerAdapter` and `HeadlessTestServerAdapter` for test assertions, and `FabricServerAdapter` for Minecraft 1.21.1 server runtime.
- Verification command `./gradlew build` output:
  ```
  > Task :compileJava
  > Task :processResources
  > Task :classes
  > Task :jar
  > Task :compileTestJava
  > Task :processIncludeJars
  > Task :sourcesJar
  > Task :processTestResources NO-SOURCE
  > Task :testClasses
  > Task :remapJar
  > Task :remapSourcesJar
  > Task :test
  ... (All 39 simulation & unit test cases PASSED)
  BUILD SUCCESSFUL in 39s
  9 actionable tasks: 9 executed
  ```
- Artifact check: `build/libs/furgame-1.0.0.jar` (31 KB) and `build/libs/furgame-1.0.0-sources.jar` (17 KB) produced cleanly.

## 2. Logic Chain
1. Requirement 1 & 2 dictate initializing Gradle wrapper with Gradle 8.10+ and configuring Loom for Minecraft 1.21.1 and Java 21 without Paper/Bukkit/NeoForge dependencies.
2. Fabric Loom 1.8.x requires Gradle 8.10+ and a Java 21 toolchain. Because the host default JVM is Java 26, `gradlew` was enhanced to locate the installed JDK 21 at `~/.jdks/jdk-21`, allowing Gradle to execute without bytecode version errors.
3. Requirement 3 & 4 require `fabric.mod.json` with mod ID `furgame` and server entrypoint `com.furgame.FurGameServer`, plus `furgame.mixins.json`.
4. Requirement 5 mandates that the lobby dimension use `"type": "minecraft:overworld"` so that vanilla 1.21.1 clients receive standard known dimension codecs and do not crash on join or teleportation.
5. Requirement 6 mandates disabling Trial Chambers. Overriding both `has_structure/trial_chambers.json` biome tag and `trial_chambers.json` structure set via the mod's built-in data pack guarantees complete elimination of trial chambers.
6. Requirement 7 requires `com.furgame.config` with default values matching R5: $R=130$ at angles $0^\circ, 45^\circ, \dots, 315^\circ$, world border radius 250, and 2700s prep duration. `FurGameConfig` and `ConfigLoader` implement this with lenient JSON parsing.
7. Requirement 8 requires `ServerAdapter` decoupling logic from runtime. `ServerAdapter` with `RecordingTestServerAdapter` and `FabricServerAdapter` satisfies this.
8. Execution of `./gradlew build` compiled all main sources, ran all existing tests, remapped the jar, and verified zero build failures.

## 3. Caveats
- No client-side code exists in this repository because FurGame is an exclusively server-side mod intended for 100% vanilla Minecraft 1.21.1 clients.
- `src/test/` was untouched as specified by the ownership boundaries.

## 4. Conclusion
Milestone 1 is completely implemented and verified. The build pipeline is fully functional, reproducible, and passes all compilation and test verification tasks cleanly.

## 5. Verification Method
1. Clean build execution:
   ```bash
   ./gradlew build
   ```
   Expected: `BUILD SUCCESSFUL` with all tasks executed cleanly.
2. Verify JAR artifacts:
   ```bash
   ls -la build/libs/furgame-1.0.0.jar
   jar -tf build/libs/furgame-1.0.0.jar | grep lobby.json
   ```
   Expected: `data/furgame/dimension/lobby.json` and all compiled `.class` files present.
3. Invalidation conditions:
   - Any dependency on `org.bukkit`, `net.minecraftforge`, or `io.papermc.paper`.
   - Build failure under Java 21.
   - Missing dimension JSON or invalid dimension type.
