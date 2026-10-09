package com.puffspark.furgame.territory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

public class TerritoryBoundaryTest {

    private final TerritoryBoundary boundary = new TerritoryBoundary(0.0, 0.0, 250.0);

    @ParameterizedTest(name = "Sector {2}: ({0}, {1}) -> inside: {3}")
    @CsvSource({
            "100.0, 41.4, 0, true",
            "41.4, 100.0, 1, true",
            "-41.4, 100.0, 2, true",
            "-100.0, 41.4, 3, true",
            "-100.0, -41.4, 4, true",
            "-41.4, -100.0, 5, true",
            "41.4, -100.0, 6, true",
            "100.0, -41.4, 7, true",
            "100.0, 41.4, 1, false", // Belongs to sector 0, not 1
            "300.0, 0.0, 0, false"    // Outside 250 radius
    })
    @DisplayName("Verify isInside for all 8 radial sectors and outer boundary")
    void testSectorMembership(double x, double z, int sectorId, boolean expected) {
        assertThat(boundary.isInside(x, z, sectorId)).isEqualTo(expected);
    }

    @Test
    @DisplayName("Verify crossed detection when moving across sectors or out of radius")
    void testCrossed() {
        // Inside sector 0 to inside sector 1 -> crossed sector 0
        assertThat(boundary.crossed(100.0, 41.4, 41.4, 100.0, 0)).isTrue();

        // Inside sector 0 to another point inside sector 0 -> NOT crossed
        assertThat(boundary.crossed(100.0, 41.4, 120.0, 45.0, 0)).isFalse();

        // Inside sector 0 to outside outer radius -> crossed
        assertThat(boundary.crossed(100.0, 41.4, 260.0, 50.0, 0)).isTrue();
    }

    @Test
    @DisplayName("Verify getNearestValidPosition projects safely inside sector")
    void testNearestValidPosition() {
        for (int s = 0; s < 8; s++) {
            Vec2d proj = boundary.getNearestValidPosition(500.0, 500.0, s);
            assertThat(boundary.isInside(proj.x(), proj.z(), s))
                    .as("Projected position for sector " + s + " must be strictly inside sector")
                    .isTrue();
            assertThat(proj.distanceTo(0.0, 0.0)).isLessThanOrEqualTo(250.0);
        }
    }

    @Test
    @DisplayName("Verify getBasePosition aligns with sector bisectors")
    void testBasePosition() {
        for (int s = 0; s < 8; s++) {
            Vec2d base = boundary.getBasePosition(s, 130.0);
            assertThat(boundary.isInside(base.x(), base.z(), s)).isTrue();
            assertThat(boundary.getSectorIndex(base.x(), base.z())).isEqualTo(s);
            assertThat(base.distanceTo(0.0, 0.0)).isBetween(129.9, 130.1);
        }
    }
}
