package com.puffspark.furgame.config;

/**
 * World border configuration.
 * Default: 760x760 centered at (0, 0), radius 380.
 */
public class WorldBorderConfig {
    private double centerX = 0.0;
    private double centerZ = 0.0;
    private double radius = 380.0;

    public WorldBorderConfig() {}

    public WorldBorderConfig(double centerX, double centerZ, double radius) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.radius = radius;
    }

    public double getCenterX() {
        return centerX;
    }

    public void setCenterX(double centerX) {
        this.centerX = centerX;
    }

    public double getCenterZ() {
        return centerZ;
    }

    public void setCenterZ(double centerZ) {
        this.centerZ = centerZ;
    }

    public double getRadius() {
        return radius;
    }

    public void setRadius(double radius) {
        this.radius = radius;
    }

    public double getWidth() {
        return radius * 2.0;
    }
}
