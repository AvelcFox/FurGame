package com.puffspark.furgame.config;

/**
 * Configuration for an individual team's parameters, spawn, and base coordinates.
 */
public class TeamConfig {
    private String id;
    private String name;
    private String color;
    private int sectorIndex;
    private double angleDegrees;
    private double spawnX;
    private double spawnY;
    private double spawnZ;
    private float spawnYaw;
    private float spawnPitch;
    private int bedX;
    private int bedY;
    private int bedZ;

    public TeamConfig() {}

    public TeamConfig(String id, String name, String color, int sectorIndex, double angleDegrees,
                      double spawnX, double spawnY, double spawnZ, float spawnYaw, float spawnPitch,
                      int bedX, int bedY, int bedZ) {
        this.id = id;
        this.name = name;
        this.color = color;
        this.sectorIndex = sectorIndex;
        this.angleDegrees = angleDegrees;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
        this.spawnYaw = spawnYaw;
        this.spawnPitch = spawnPitch;
        this.bedX = bedX;
        this.bedY = bedY;
        this.bedZ = bedZ;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public int getSectorIndex() {
        return sectorIndex;
    }

    public void setSectorIndex(int sectorIndex) {
        this.sectorIndex = sectorIndex;
    }

    public double getAngleDegrees() {
        return angleDegrees;
    }

    public void setAngleDegrees(double angleDegrees) {
        this.angleDegrees = angleDegrees;
    }

    public double getSpawnX() {
        return spawnX;
    }

    public void setSpawnX(double spawnX) {
        this.spawnX = spawnX;
    }

    public double getSpawnY() {
        return spawnY;
    }

    public void setSpawnY(double spawnY) {
        this.spawnY = spawnY;
    }

    public double getSpawnZ() {
        return spawnZ;
    }

    public void setSpawnZ(double spawnZ) {
        this.spawnZ = spawnZ;
    }

    public float getSpawnYaw() {
        return spawnYaw;
    }

    public void setSpawnYaw(float spawnYaw) {
        this.spawnYaw = spawnYaw;
    }

    public float getSpawnPitch() {
        return spawnPitch;
    }

    public void setSpawnPitch(float spawnPitch) {
        this.spawnPitch = spawnPitch;
    }

    public int getBedX() {
        return bedX;
    }

    public void setBedX(int bedX) {
        this.bedX = bedX;
    }

    public int getBedY() {
        return bedY;
    }

    public void setBedY(int bedY) {
        this.bedY = bedY;
    }

    public int getBedZ() {
        return bedZ;
    }

    public void setBedZ(int bedZ) {
        this.bedZ = bedZ;
    }

    private Double shopX;
    private Double shopY;
    private Double shopZ;
    private Float shopYaw;

    public Double getShopX() { return shopX; }
    public void setShopX(Double shopX) { this.shopX = shopX; }

    public Double getShopY() { return shopY; }
    public void setShopY(Double shopY) { this.shopY = shopY; }

    public Double getShopZ() { return shopZ; }
    public void setShopZ(Double shopZ) { this.shopZ = shopZ; }

    public Float getShopYaw() { return shopYaw; }
    public void setShopYaw(Float shopYaw) { this.shopYaw = shopYaw; }

    public boolean hasCustomShop() {
        return shopX != null && shopY != null && shopZ != null;
    }
}
