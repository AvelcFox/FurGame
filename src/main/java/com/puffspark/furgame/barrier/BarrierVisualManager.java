package com.puffspark.furgame.barrier;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.territory.TerritoryBoundary;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.joml.Vector3f;

/**
 * Manages the dynamic particle wall along sector boundaries.
 * When a player approaches a boundary ray or outer border, a reactive holographic
 * wall of dust particles appears, shifting from yellow to orange to bright red as they get closer.
 */
public class BarrierVisualManager {
    private final ServerAdapter adapter;
    private final TerritoryBoundary boundary;
    private volatile boolean active = false;

    public BarrierVisualManager(ServerAdapter adapter, TerritoryBoundary boundary) {
        this.adapter = adapter;
        this.boundary = boundary;
    }

    public synchronized void spawnBarriers() {
        // Guarantee any leftover entities are wiped clean
        adapter.removeAllBarriers();
        active = true;
    }

    public synchronized void clearAllBarriers() {
        adapter.removeAllBarriers();
        active = false;
    }

    public boolean isActive() {
        return active;
    }

    private static final int PARTICLE_COUNT = 60;
    private static final double GOLDEN_ANGLE = 2.399963229728653; // pi * (3 - sqrt(5))

    /**
     * Renders a reactive circular holographic particle field specifically for the approaching player.
     * Appears as a large, organic circular energy shield (not a grid) that expands and shifts
     * color smoothly from golden yellow to fiery orange to bright crimson red as the player approaches.
     */
    public void renderParticleWallForPlayer(ServerPlayerEntity player, int sectorId) {
        if (!active || player == null || player.isSpectator()) return;

        TerritoryBoundary.BoundaryProximity prox = boundary.getProximity(player.getX(), player.getZ(), sectorId);
        double dist = prox.distance();
        if (dist > 14.0) return;

        ServerWorld world = player.getServerWorld();
        java.util.concurrent.ThreadLocalRandom rng = java.util.concurrent.ThreadLocalRandom.current();

        // 1. Dynamic radius: expands from 6.0 blocks at dist=14 up to 9.0 blocks at dist=0 (18 blocks diameter)
        double approachRatio = Math.max(0.0, Math.min(1.0, 1.0 - (dist / 14.0)));
        double radius = 6.0 + 3.0 * approachRatio;

        // 2. Pre-generate 6 quantized color tiers for smooth gradient and zero GC overhead
        DustParticleEffect[] tiers = new DustParticleEffect[6];
        for (int i = 0; i < 6; i++) {
            float f = (i + 0.5f) / 6.0f; // 0.0 (core) to 1.0 (outer)
            float r = 1.0f;
            float g = (float) Math.pow(f, 1.35) * 0.92f;
            float b = (float) Math.pow(f, 2.4) * 0.22f;
            float scale = (float) (2.4 - 1.35 * f);
            tiers[i] = new DustParticleEffect(new Vector3f(r, g, b), scale);
        }

        double wallX = prox.wallX();
        double wallZ = prox.wallZ();
        double tanX = prox.tangentX();
        double tanZ = prox.tangentZ();
        double centerY = player.getY() + 1.1; // Centered at player's torso/eye level

        // 3. Smooth slow rotation over time so the circular field feels alive and swirling
        double rot = (world.getTime() % 2400) * 0.035;

        // 4. Phyllotaxis / Golden-ratio circular distribution (no rows, no columns, perfectly circular)
        double distFactor = dist / 14.0; // 0.0 (touching) to 1.0 (far)

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            double frac = (i + 0.5) / PARTICLE_COUNT;
            // Density exponent 0.75 concentrates particles slightly toward the center core
            double r = radius * Math.pow(frac, 0.75);
            double theta = i * GOLDEN_ANGLE + rot;

            // Organic jitter to completely eliminate any rigid geometric lines
            double jitterU = (rng.nextDouble() - 0.5) * 0.35;
            double jitterV = (rng.nextDouble() - 0.5) * 0.35;

            double u = r * Math.cos(theta) + jitterU;
            double v = r * Math.sin(theta) + jitterV;

            // Check circular disc bounds
            if (u * u + v * v > radius * radius) continue;

            double px = wallX + tanX * u;
            double py = centerY + v;
            double pz = wallZ + tanZ * u;

            // Radial + Proximity combined factor: core is hotter/redder than outer perimeter
            double radialFactor = r / radius;
            double factor = Math.max(0.0, Math.min(1.0, distFactor * 0.65 + radialFactor * 0.35));
            int tierIndex = Math.min(5, (int) (factor * 6.0));

            world.spawnParticles(player, tiers[tierIndex], true, px, py, pz, 1, 0.06, 0.06, 0.06, 0.0);
        }
    }
}
