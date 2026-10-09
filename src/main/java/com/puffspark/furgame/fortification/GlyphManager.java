package com.puffspark.furgame.fortification;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Dota 2-style Glyph of Fortification:
 * - 18 seconds (360 ticks) of 100% bed invulnerability.
 * - 100 seconds (2000 ticks) shared team cooldown.
 * - Golden shield barrier aura around the bed while active.
 * - Horn / Totem sound and global broadcast on activation.
 */
public class GlyphManager {
    public static final int DURATION_TICKS = 360; // 18 seconds
    public static final long COOLDOWN_TICKS = 2000; // 100 seconds

    private final ServerAdapter adapter;
    private final TeamManager teamManager;
    private final Map<String, Integer> activeGlyphTicks = new ConcurrentHashMap<>();
    private final Map<String, Long> teamCooldowns = new ConcurrentHashMap<>();

    public GlyphManager(ServerAdapter adapter, TeamManager teamManager) {
        this.adapter = adapter;
        this.teamManager = teamManager;
    }

    public boolean isBedFortified(String teamId) {
        Integer ticks = activeGlyphTicks.get(teamId);
        return ticks != null && ticks > 0;
    }

    public int getRemainingActiveSeconds(String teamId) {
        Integer ticks = activeGlyphTicks.get(teamId);
        return ticks != null ? (ticks + 19) / 20 : 0;
    }

    public long getRemainingCooldownTicks(String teamId) {
        Long lastUsed = teamCooldowns.get(teamId);
        if (lastUsed == null) return 0;
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        long diff = currentTick - lastUsed;
        return Math.max(0, COOLDOWN_TICKS - diff);
    }

    public int getRemainingCooldownSeconds(String teamId) {
        return (int) ((getRemainingCooldownTicks(teamId) + 19) / 20);
    }

    public boolean activateGlyph(String teamId, UUID activatorId) {
        if (teamId == null) return false;
        TeamData team = teamManager != null ? teamManager.getTeam(teamId) : null;
        if (team == null || !team.isBedAlive() || team.isEliminated()) {
            if (activatorId != null && adapter != null) {
                adapter.sendPlayerMessage(activatorId, "§c⚠ Кровать вашей команды уже уничтожена!");
            }
            return false;
        }

        if (isBedFortified(teamId)) {
            if (activatorId != null && adapter != null) {
                adapter.sendPlayerMessage(activatorId, "§eГлиф укрепления уже активен! (Осталось: " + getRemainingActiveSeconds(teamId) + "с)");
            }
            return false;
        }

        long remTicks = getRemainingCooldownTicks(teamId);
        if (remTicks > 0) {
            int remSec = (int) ((remTicks + 19) / 20);
            if (activatorId != null && adapter != null) {
                adapter.sendPlayerMessage(activatorId, "§c⏳ Глиф укрепления перезаряжается! Осталось: §e" + remSec + "с");
                adapter.playPlayerSound(activatorId, "entity.villager.no", 0.8f, 1.2f);
            }
            return false;
        }

        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        activeGlyphTicks.put(teamId, DURATION_TICKS);
        teamCooldowns.put(teamId, currentTick);

        if (adapter != null) {
            String teamLabel = team.getDisplayName();
            adapter.broadcastMessage("§6🛡 §fКоманда §e" + teamLabel + " §fактивировала укрепление кровати §7(18 сек)");
            adapter.broadcastTitle("§6§lУКРЕПЛЕНИЕ КРОВАТИ", "§fКоманда §e" + teamLabel + " §fзащитила базу", 5, 40, 10);
            adapter.playSound("item.totem.use", 1.5f, 0.9f);
        }
        return true;
    }

    public void tick(MinecraftServer server) {
        if (activeGlyphTicks.isEmpty()) return;

        var it = activeGlyphTicks.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            String teamId = entry.getKey();
            int remaining = entry.getValue() - 1;

            if (remaining <= 0) {
                it.remove();
                if (adapter != null) {
                    TeamData team = teamManager != null ? teamManager.getTeam(teamId) : null;
                    String teamLabel = team != null ? team.getDisplayName() : teamId;
                    adapter.broadcastMessage("§7🛡 Укрепление кровати команды §f" + teamLabel + " §7завершилось.");
                    adapter.playSound("block.beacon.deactivate", 1.0f, 1.0f);
                }
            } else {
                entry.setValue(remaining);

                // Spawn golden halo aura around the bed
                if (server != null && teamManager != null) {
                    TeamData team = teamManager.getTeam(teamId);
                    if (team != null && team.isBedAlive()) {
                        ServerWorld world = server.getOverworld();
                        if (world != null) {
                            double bx = team.getBedPosition().x() + 0.5;
                            double by = team.getBedY() + 0.5;
                            double bz = team.getBedPosition().z() + 0.5;

                            world.spawnParticles(ParticleTypes.ENCHANTED_HIT, bx, by + 0.5, bz, 4, 0.6, 0.4, 0.6, 0.05);
                            world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, bx, by + 0.8, bz, 2, 0.4, 0.3, 0.4, 0.02);
                        }
                    }
                }
            }
        }
    }

    public void clear() {
        activeGlyphTicks.clear();
        teamCooldowns.clear();
    }
}
