package com.puffspark.furgame.center;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.game.GamePhase;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/**
 * Manages the Central Emerald Altar at (0, 0):
 * - Dormant during WAITING and PREPARATION phases.
 * - Awakens automatically when the WAR phase begins!
 * - Generates valuable Emeralds every 45 seconds (900 ticks), fueling battles for control of the center.
 * - Displays a live holographic countdown timer above the altar (TextDisplay).
 * - Plays acoustic warning cues 5 seconds prior to emerald generation.
 */
public class CenterAltarManager {
    public static final int SPAWN_INTERVAL_TICKS = 900; // 45 seconds

    private final ServerAdapter adapter;
    private final double centerX;
    private final double centerZ;
    private boolean active = false;
    private int ticksSinceLastSpawn = 0;
    private Double altarSurfaceY = null;
    private UUID textDisplayUuid = null;

    public CenterAltarManager(ServerAdapter adapter, double centerX, double centerZ) {
        this.adapter = adapter;
        this.centerX = centerX;
        this.centerZ = centerZ;
    }

    public boolean isActive() {
        return active;
    }

    public void onPhaseChanged(GamePhase newPhase, MinecraftServer server) {
        if (newPhase == GamePhase.WAR) {
            activate(server);
        } else if (newPhase == GamePhase.WAITING || newPhase == GamePhase.FINISHED) {
            deactivate(server);
        }
    }

    public void activate(MinecraftServer server) {
        if (active) return;
        active = true;
        ticksSinceLastSpawn = SPAWN_INTERVAL_TICKS - 100; // First spawn in 5 seconds!

        if (server != null) {
            ServerWorld world = server.getOverworld();
            if (world != null) {
                int bx = (int) Math.floor(centerX);
                int bz = (int) Math.floor(centerZ);
                int topY = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz);
                altarSurfaceY = (double) Math.max(topY, 65);

                // Build small 3x3 polished deepslate altar podium at center
                BlockPos base = new BlockPos(bx, (int) (double) altarSurfaceY - 1, bz);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        world.setBlockState(base.add(dx, 0, dz), Blocks.POLISHED_DEEPSLATE.getDefaultState());
                    }
                }
                world.setBlockState(base.add(0, 0, 0), Blocks.EMERALD_BLOCK.getDefaultState());

                // Spawn floating holographic text timer
                spawnTextDisplay(world, altarSurfaceY);
            }
        }

        if (adapter != null) {
            adapter.broadcastMessage("§b💎 §fАлтарь в центре пробуждён! Изумруды появляются каждые 45 секунд.");
            adapter.broadcastTitle("§b§lИЗУМРУДНЫЙ АЛТАРЬ", "§7Появились изумруды в центре (0, 0)", 10, 60, 20);
            adapter.playSound("ui.toast.challenge_complete", 1.5f, 1.0f);
        }
    }

    private void spawnTextDisplay(ServerWorld world, double y) {
        removeTextDisplay(world);

        DisplayEntity.TextDisplayEntity textDisplay = new DisplayEntity.TextDisplayEntity(EntityType.TEXT_DISPLAY, world);
        textDisplay.setPosition(centerX, y + 2.0, centerZ);
        textDisplay.setBillboardMode(DisplayEntity.BillboardMode.CENTER);
        textDisplay.setText(Text.literal("§a§l💎 АЛТАРЬ ЦЕНТРА\n§eИзумруд через: §f5с"));
        textDisplay.addCommandTag("furgame_altar_text");

        if (world.spawnEntity(textDisplay)) {
            textDisplayUuid = textDisplay.getUuid();
        }
    }

    private void removeTextDisplay(ServerWorld world) {
        if (world == null) return;
        if (textDisplayUuid != null) {
            var entity = world.getEntity(textDisplayUuid);
            if (entity != null) {
                entity.discard();
            }
            textDisplayUuid = null;
        }

        // Clean any tagged altar displays
        for (var entity : world.iterateEntities()) {
            if (entity instanceof DisplayEntity.TextDisplayEntity && entity.getCommandTags().contains("furgame_altar_text")) {
                entity.discard();
            }
        }
    }

    public void deactivate() {
        deactivate(null);
    }

    public void deactivate(MinecraftServer server) {
        active = false;
        ticksSinceLastSpawn = 0;
        if (server != null) {
            removeTextDisplay(server.getOverworld());
        }
    }

    public void tick(MinecraftServer server) {
        if (!active || server == null) return;

        ServerWorld world = server.getOverworld();
        if (world == null) return;

        double y = altarSurfaceY != null ? altarSurfaceY : 65.0;

        // Ambient emerald sparkles over altar
        if (server.getTicks() % 10 == 0) {
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, centerX, y + 1.0, centerZ, 5, 0.4, 0.4, 0.4, 0.05);
            world.spawnParticles(ParticleTypes.END_ROD, centerX, y + 0.5, centerZ, 1, 0.1, 0.5, 0.1, 0.01);
        }

        ticksSinceLastSpawn++;
        int remainingTicks = Math.max(0, SPAWN_INTERVAL_TICKS - ticksSinceLastSpawn);
        int remainingSec = (remainingTicks + 19) / 20;

        // Update holographic display every 10 ticks
        if (server.getTicks() % 10 == 0) {
            if (textDisplayUuid != null) {
                var entity = world.getEntity(textDisplayUuid);
                if (entity instanceof DisplayEntity.TextDisplayEntity textDisplay) {
                    textDisplay.setText(Text.literal(String.format("§a§l💎 АЛТАРЬ ЦЕНТРА\n§eИзумруд через: §f%dс", remainingSec)));
                } else {
                    spawnTextDisplay(world, y);
                }
            } else {
                spawnTextDisplay(world, y);
            }
        }

        // 5-second countdown alert
        if (remainingSec <= 5 && remainingTicks % 20 == 0 && remainingSec > 0) {
            float pitch = 1.0f + (5 - remainingSec) * 0.2f;
            world.playSound(null, centerX, y + 1.0, centerZ,
                    SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), SoundCategory.BLOCKS, 1.4f, pitch);
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, centerX, y + 1.2, centerZ, 10, 0.4, 0.3, 0.4, 0.05);
        }

        if (ticksSinceLastSpawn >= SPAWN_INTERVAL_TICKS) {
            ticksSinceLastSpawn = 0;
            spawnEmerald(world, y);
        }
    }

    private void spawnEmerald(ServerWorld world, double y) {
        ItemStack stack = new ItemStack(Items.EMERALD, 1);
        ItemEntity entity = new ItemEntity(world, centerX, y + 1.0, centerZ, stack);
        entity.setVelocity(0, 0.25, 0);
        world.spawnEntity(entity);

        world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, centerX, y + 1.0, centerZ, 25, 0.5, 0.5, 0.5, 0.1);
        world.spawnParticles(ParticleTypes.FLASH, centerX, y + 1.0, centerZ, 2, 0, 0, 0, 0);

        world.playSound(null, centerX, y + 1.0, centerZ,
                SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.BLOCKS, 1.4f, 1.3f);
        world.playSound(null, centerX, y + 1.0, centerZ,
                SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1.2f, 1.5f);
    }

    public void reset() {
        deactivate();
        altarSurfaceY = null;
    }
}
