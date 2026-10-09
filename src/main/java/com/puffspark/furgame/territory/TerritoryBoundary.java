package com.puffspark.furgame.territory;

/**
 * Pure mathematical model of 8 radial sectors at 45-degree intervals.
 * Handles boundary membership, crossing checks, proximity, and projection to valid positions.
 */
public final class TerritoryBoundary {
    public static final int SECTOR_COUNT = 8;
    public static final double SECTOR_ANGLE_STEP = 45.0; // 360 / 8

    public record BoundaryProximity(
        double distance,      // Distance to closest boundary (>0 inside, <0 outside)
        double wallX,         // Closest X on boundary
        double wallZ,         // Closest Z on boundary
        double normalX,       // Inward unit normal X pointing back into sector
        double normalZ,       // Inward unit normal Z pointing back into sector
        double tangentX,      // Unit tangent X along wall surface
        double tangentZ       // Unit tangent Z along wall surface
    ) {}

    private final double centerX;
    private final double centerZ;
    private final double outerRadius;

    public TerritoryBoundary(double centerX, double centerZ, double outerRadius) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.outerRadius = outerRadius;
    }

    public double getCenterX() {
        return centerX;
    }

    public double getCenterZ() {
        return centerZ;
    }

    public double getOuterRadius() {
        return outerRadius;
    }

    /**
     * Determines which sector (0..7) the coordinate belongs to based on polar angle.
     */
    public int getSectorIndex(double x, double z) {
        double dx = x - centerX;
        double dz = z - centerZ;
        double angleRad = Math.atan2(dz, dx);
        double angleDeg = Math.toDegrees(angleRad);
        if (angleDeg < 0) {
            angleDeg += 360.0;
        }
        int sector = (int) Math.floor(angleDeg / SECTOR_ANGLE_STEP);
        return sector % SECTOR_COUNT;
    }

    /**
     * Checks if (x, z) is inside the given sector and within the outer radius boundary.
     */
    public boolean isInside(double x, double z, int sectorId) {
        double dx = x - centerX;
        double dz = z - centerZ;
        double distSq = dx * dx + dz * dz;
        if (distSq > outerRadius * outerRadius) {
            return false;
        }
        return getSectorIndex(x, z) == sectorId;
    }

    /**
     * Calculates distance, wall point, and inward normal to the closest boundary of sectorId.
     */
    public BoundaryProximity getProximity(double x, double z, int sectorId) {
        double dx = x - centerX;
        double dz = z - centerZ;
        double r = Math.sqrt(dx * dx + dz * dz);

        // Ray 1 (lower angle)
        double theta1Rad = Math.toRadians(sectorId * SECTOR_ANGLE_STEP);
        double cos1 = Math.cos(theta1Rad);
        double sin1 = Math.sin(theta1Rad);
        double n1x = -sin1;
        double n1z = cos1;
        double d1 = dx * n1x + dz * n1z;
        double t1 = Math.max(0.0, Math.min(outerRadius, dx * cos1 + dz * sin1));
        double w1x = centerX + t1 * cos1;
        double w1z = centerZ + t1 * sin1;

        // Ray 2 (upper angle)
        double theta2Rad = Math.toRadians((sectorId + 1) * SECTOR_ANGLE_STEP);
        double cos2 = Math.cos(theta2Rad);
        double sin2 = Math.sin(theta2Rad);
        double n2x = sin2;
        double n2z = -cos2;
        double d2 = dx * n2x + dz * n2z;
        double t2 = Math.max(0.0, Math.min(outerRadius, dx * cos2 + dz * sin2));
        double w2x = centerX + t2 * cos2;
        double w2z = centerZ + t2 * sin2;

        // Outer border
        double dOuter = outerRadius - r;
        double normR = r > 0.001 ? r : 1.0;
        double nOutX = -dx / normR;
        double nOutZ = -dz / normR;
        double wOutX = centerX + outerRadius * (dx / normR);
        double wOutZ = centerZ + outerRadius * (dz / normR);
        double tanOutX = -dz / normR;
        double tanOutZ = dx / normR;

        // Pick closest boundary
        double minD = d1;
        double wallX = w1x;
        double wallZ = w1z;
        double normalX = n1x;
        double normalZ = n1z;
        double tangentX = cos1;
        double tangentZ = sin1;

        if (d2 < minD) {
            minD = d2;
            wallX = w2x;
            wallZ = w2z;
            normalX = n2x;
            normalZ = n2z;
            tangentX = cos2;
            tangentZ = sin2;
        }

        if (dOuter < minD) {
            minD = dOuter;
            wallX = wOutX;
            wallZ = wOutZ;
            normalX = nOutX;
            normalZ = nOutZ;
            tangentX = tanOutX;
            tangentZ = tanOutZ;
        }

        return new BoundaryProximity(minD, wallX, wallZ, normalX, normalZ, tangentX, tangentZ);
    }

    /**
     * Checks if moving from (x1, z1) to (x2, z2) crosses out of the sector or outside outer radius.
     */
    public boolean crossed(double x1, double z1, double x2, double z2, int sectorId) {
        boolean fromInside = isInside(x1, z1, sectorId);
        boolean toInside = isInside(x2, z2, sectorId);
        return fromInside && !toInside;
    }

    /**
     * Projects any coordinate to the nearest valid position strictly inside sectorId
     * with safety margins away from dividing rays and outer radius.
     */
    public Vec2d getNearestValidPosition(double x, double z, int sectorId) {
        double dx = x - centerX;
        double dz = z - centerZ;
        double r = Math.sqrt(dx * dx + dz * dz);
        if (r < 0.001) {
            return getBasePosition(sectorId, 5.0);
        }

        double clampedR = Math.max(1.0, Math.min(outerRadius - 1.0, r));

        double angleRad = Math.atan2(dz, dx);
        double angleDeg = Math.toDegrees(angleRad);
        if (angleDeg < 0) {
            angleDeg += 360.0;
        }

        double sectorCenterDeg = sectorId * SECTOR_ANGLE_STEP + 22.5;
        double diff = angleDeg - sectorCenterDeg;
        while (diff > 180.0) diff -= 360.0;
        while (diff < -180.0) diff += 360.0;

        // Sector half-width is 22.5. Clamp diff to [-21.5, 21.5] for a safe margin inside.
        double maxHalfAngle = 21.5;
        if (diff > maxHalfAngle) diff = maxHalfAngle;
        if (diff < -maxHalfAngle) diff = -maxHalfAngle;

        double targetDeg = sectorCenterDeg + diff;
        double targetRad = Math.toRadians(targetDeg);

        double safeX = centerX + clampedR * Math.cos(targetRad);
        double safeZ = centerZ + clampedR * Math.sin(targetRad);
        return new Vec2d(safeX, safeZ);
    }

    /**
     * Returns the base position along the sector bisector at the given radius from center.
     */
    public Vec2d getBasePosition(int sectorId, double radius) {
        double bisectorDeg = sectorId * SECTOR_ANGLE_STEP + 22.5;
        double rad = Math.toRadians(bisectorDeg);
        double bx = centerX + radius * Math.cos(rad);
        double bz = centerZ + radius * Math.sin(rad);
        return new Vec2d(bx, bz);
    }
}
