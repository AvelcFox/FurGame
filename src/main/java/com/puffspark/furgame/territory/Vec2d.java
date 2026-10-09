package com.puffspark.furgame.territory;

/**
 * 2D coordinate representation for horizontal geometry (X, Z).
 */
public record Vec2d(double x, double z) {
    public double distanceTo(Vec2d other) {
        double dx = this.x - other.x;
        double dz = this.z - other.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public double distanceTo(double ox, double oz) {
        double dx = this.x - ox;
        double dz = this.z - oz;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
