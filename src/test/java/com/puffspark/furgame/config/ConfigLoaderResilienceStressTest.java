package com.puffspark.furgame.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Adversarial empirical stress tests for ConfigLoader resilience.
 * Evaluates missing files, malformed JSON, partial fields, negative radii, and boundary conditions.
 */
public class ConfigLoaderResilienceStressTest {

    @TempDir
    Path tempDir;

    @Nested
    @DisplayName("Task 1.1: Missing Files")
    class MissingFileTests {

        @Test
        @DisplayName("ConfigLoader.load throws IOException when file does not exist")
        void testLoadMissingFileThrowsIOException() {
            Path missing = tempDir.resolve("missing_config.json");
            assertThatThrownBy(() -> ConfigLoader.load(missing))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Config file not found");
        }

        @Test
        @DisplayName("ConfigLoader.loadOrCreate creates default config when file does not exist")
        void testLoadOrCreateCreatesDefaultConfigFile() {
            Path missing = tempDir.resolve("auto_created.json");
            assertThat(Files.exists(missing)).isFalse();

            FurGameConfig config = ConfigLoader.loadOrCreate(missing);

            assertThat(config).isNotNull();
            assertThat(Files.exists(missing)).isTrue();
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
            assertThat(config.getBaseDistance()).isEqualTo(200.0);
            assertThat(config.getPhases().getPreparationDurationSeconds()).isEqualTo(2700L);
            assertThat(config.getTeams()).hasSize(8);
        }

        @Test
        @DisplayName("ConfigLoader.loadOrCreate creates parent directories if needed")
        void testLoadOrCreateCreatesParentDirectories() {
            Path nested = tempDir.resolve("sub/dir/path/config.json");
            FurGameConfig config = ConfigLoader.loadOrCreate(nested);

            assertThat(config).isNotNull();
            assertThat(Files.exists(nested)).isTrue();
        }

        @Test
        @DisplayName("ConfigLoader.fromJson handles null or empty input by returning default config")
        void testFromJsonNullOrEmpty() {
            FurGameConfig nullCfg = ConfigLoader.fromJson(null);
            assertThat(nullCfg).isNotNull();
            assertThat(nullCfg.getWorldBorder().getRadius()).isEqualTo(380.0);

            FurGameConfig emptyCfg = ConfigLoader.fromJson("   ");
            assertThat(emptyCfg).isNotNull();
            assertThat(emptyCfg.getWorldBorder().getRadius()).isEqualTo(380.0);
        }
    }

    @Nested
    @DisplayName("Task 1.2: Malformed JSON")
    class MalformedJsonTests {

        @Test
        @DisplayName("ConfigLoader.loadOrCreate recovers gracefully from completely corrupted JSON syntax")
        void testLoadOrCreateRecoversFromCorruptedSyntax() throws IOException {
            Path brokenFile = tempDir.resolve("corrupted.json");
            Files.writeString(brokenFile, "{ \"worldBorder\": { broken json here ...", StandardCharsets.UTF_8);

            FurGameConfig config = ConfigLoader.loadOrCreate(brokenFile);

            assertThat(config).isNotNull();
            assertThat(config.getWorldBorder()).isNotNull();
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
            assertThat(config.getBaseDistance()).isEqualTo(200.0);
            assertThat(config.getTeams()).hasSize(8);
        }

        @Test
        @DisplayName("ConfigLoader.loadOrCreate recovers gracefully from empty file")
        void testLoadOrCreateRecoversFromEmptyFile() throws IOException {
            Path emptyFile = tempDir.resolve("empty.json");
            Files.writeString(emptyFile, "", StandardCharsets.UTF_8);

            FurGameConfig config = ConfigLoader.loadOrCreate(emptyFile);

            assertThat(config).isNotNull();
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
        }

        @Test
        @DisplayName("ConfigLoader.loadOrCreate recovers from JSON array root")
        void testLoadOrCreateRecoversFromJsonArray() throws IOException {
            Path arrayFile = tempDir.resolve("array.json");
            Files.writeString(arrayFile, "[1, 2, 3, \"unexpected\"]", StandardCharsets.UTF_8);

            FurGameConfig config = ConfigLoader.loadOrCreate(arrayFile);

            assertThat(config).isNotNull();
            // Should fallback to default or not crash
            assertThat(config.getWorldBorder()).isNotNull();
        }

        @Test
        @DisplayName("ConfigLoader.loadOrCreate recovers from JSON literal string or number")
        void testLoadOrCreateRecoversFromScalarJson() throws IOException {
            Path scalarFile = tempDir.resolve("scalar.json");
            Files.writeString(scalarFile, "12345", StandardCharsets.UTF_8);

            FurGameConfig config = ConfigLoader.loadOrCreate(scalarFile);

            assertThat(config).isNotNull();
            assertThat(config.getWorldBorder()).isNotNull();
        }

        @Test
        @DisplayName("ConfigLoader.fromJson throws RuntimeException on corrupted JSON")
        void testFromJsonThrowsOnCorrupted() {
            assertThatThrownBy(() -> ConfigLoader.fromJson("{ invalid syntax here"))
                .isInstanceOf(RuntimeException.class);
        }
    }

    @Nested
    @DisplayName("Task 1.3: Partial Fields")
    class PartialFieldsTests {

        @Test
        @DisplayName("Empty object {} populates all valid default fields")
        void testEmptyJsonObjectPreservesDefaults() {
            FurGameConfig config = ConfigLoader.fromJson("{}");

            assertThat(config).isNotNull();
            assertThat(config.getWorldBorder()).isNotNull();
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
            assertThat(config.getWorldBorder().getCenterX()).isEqualTo(0.0);
            assertThat(config.getWorldBorder().getCenterZ()).isEqualTo(0.0);
            assertThat(config.getBaseDistance()).isEqualTo(200.0);
            assertThat(config.getPhases()).isNotNull();
            assertThat(config.getPhases().getPreparationDurationSeconds()).isEqualTo(2700L);
            assertThat(config.getLobby()).isNotNull();
            assertThat(config.getLobby().getDimensionKey()).isEqualTo("furgame:lobby");
            assertThat(config.getTeams()).hasSize(8);
        }

        @Test
        @DisplayName("Specifying only baseDistance preserves other defaults")
        void testPartialBaseDistancePreservesOthers() {
            FurGameConfig config = ConfigLoader.fromJson("{\"baseDistance\": 180.0}");

            assertThat(config.getBaseDistance()).isEqualTo(180.0);
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
            assertThat(config.getPhases().getPreparationDurationSeconds()).isEqualTo(2700L);
            assertThat(config.getTeams()).hasSize(8);
        }

        @Test
        @DisplayName("Specifying only partial nested field in worldBorder preserves unmentioned fields")
        void testPartialNestedWorldBorder() {
            FurGameConfig config = ConfigLoader.fromJson("{\"worldBorder\": {\"centerX\": 50.0}}");

            assertThat(config.getWorldBorder()).isNotNull();
            assertThat(config.getWorldBorder().getCenterX()).isEqualTo(50.0);
            assertThat(config.getWorldBorder().getCenterZ()).isEqualTo(0.0);
            assertThat(config.getWorldBorder().getRadius()).isEqualTo(380.0);
        }

        @Test
        @DisplayName("Specifying only partial phases preserves other durations")
        void testPartialPhases() {
            FurGameConfig config = ConfigLoader.fromJson("{\"phases\": {\"preparationDurationSeconds\": 1800}}");

            assertThat(config.getPhases()).isNotNull();
            assertThat(config.getPhases().getPreparationDurationSeconds()).isEqualTo(1800L);
            assertThat(config.getPhases().getStartingDurationSeconds()).isEqualTo(10L);
            assertThat(config.getPhases().getFinishedDurationSeconds()).isEqualTo(30L);
        }
    }

    @Nested
    @DisplayName("Task 1.4: Negative Radii, Null Fields & Boundary Conditions")
    class BoundaryAndNegativeConditionsTests {

        @Test
        @DisplayName("Investigate behavior with negative world border radius")
        void testNegativeWorldBorderRadius() {
            FurGameConfig config = ConfigLoader.fromJson("{\"worldBorder\": {\"radius\": -50.0}}");
            System.out.println("ConfigLoader result for negative radius -50.0: " + config.getWorldBorder().getRadius());
            // Does it fallback to default or accept negative value?
        }

        @Test
        @DisplayName("Investigate behavior with negative base distance")
        void testNegativeBaseDistance() {
            FurGameConfig config = ConfigLoader.fromJson("{\"baseDistance\": -130.0}");
            System.out.println("ConfigLoader result for negative base distance -130.0: " + config.getBaseDistance());
        }

        @Test
        @DisplayName("Investigate behavior with zero world border radius")
        void testZeroWorldBorderRadius() {
            FurGameConfig config = ConfigLoader.fromJson("{\"worldBorder\": {\"radius\": 0.0}}");
            System.out.println("ConfigLoader result for zero radius: " + config.getWorldBorder().getRadius());
        }

        @Test
        @DisplayName("Investigate behavior with negative phase durations")
        void testNegativePhaseDuration() {
            FurGameConfig config = ConfigLoader.fromJson("{\"phases\": {\"preparationDurationSeconds\": -500}}");
            System.out.println("ConfigLoader result for negative prep duration: " + config.getPhases().getPreparationDurationSeconds());
        }

        @Test
        @DisplayName("Investigate behavior with null nested objects in JSON")
        void testNullNestedObjects() {
            FurGameConfig config = ConfigLoader.fromJson("{\"worldBorder\": null, \"phases\": null, \"lobby\": null, \"teams\": null}");
            System.out.println("config.getWorldBorder(): " + config.getWorldBorder());
            System.out.println("config.getPhases(): " + config.getPhases());
            System.out.println("config.getLobby(): " + config.getLobby());
            System.out.println("config.getTeams(): " + config.getTeams());
        }

        @Test
        @DisplayName("Investigate behavior with empty teams list in JSON")
        void testEmptyTeamsList() {
            FurGameConfig config = ConfigLoader.fromJson("{\"teams\": []}");
            System.out.println("config.getTeams() size: " + (config.getTeams() != null ? config.getTeams().size() : "null"));
        }
    }
}
