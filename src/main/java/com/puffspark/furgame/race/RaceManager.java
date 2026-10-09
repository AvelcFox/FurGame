package com.puffspark.furgame.race;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.game.GamePhase;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages player furry race assignments, persistence, passive effect ticks,
 * active abilities with cooldowns, custom attributes, and balancing debuffs.
 */
public class RaceManager {
    public static class BearCharge {
        public final Vec3d direction;
        public final long expiryTick;
        public final Set<UUID> hitEnemies = new HashSet<>();
        public BearCharge(Vec3d direction, long expiryTick) {
            this.direction = direction;
            this.expiryTick = expiryTick;
        }
    }

    private final ServerAdapter adapter;
    private final FurGameConfig config;
    private final Map<UUID, FurryRace> playerRaces = new ConcurrentHashMap<>();
    private final Map<UUID, Long> abilityCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> foxShadowStrikeActive = new ConcurrentHashMap<>();
    private final Map<UUID, Long> foxGuaranteedDodge = new ConcurrentHashMap<>();
    private final Map<UUID, BearCharge> activeBearCharges = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeRabbitSlams = new ConcurrentHashMap<>();
    private final Map<UUID, Long> dragonFlightActive = new ConcurrentHashMap<>();
    private final Map<UUID, Long> dragonFlapCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> catNineLivesCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> raccoonScrambleCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> activeLynxMarks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lynxLastCombatTick = new ConcurrentHashMap<>();
    private final Map<UUID, BlockPos> activeBadgerBreachMarks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeArcticBlizzards = new ConcurrentHashMap<>();
    private final Map<BlockPos, Long> activeFortifiedBlocks = new ConcurrentHashMap<>();
    private final Random random = new Random();
    private TeamManager teamManager;
    private Runnable onConfigChanged;

    public RaceManager(ServerAdapter adapter, FurGameConfig config) {
        this.adapter = adapter;
        this.config = config;
        loadFromConfig();
    }

    public void setTeamManager(TeamManager teamManager) {
        this.teamManager = teamManager;
    }

    public TeamManager getTeamManager() {
        return teamManager;
    }

    public void setOnConfigChanged(Runnable onConfigChanged) {
        this.onConfigChanged = onConfigChanged;
    }

    private void loadFromConfig() {
        if (config != null && config.getPlayerRaces() != null) {
            for (Map.Entry<String, String> entry : config.getPlayerRaces().entrySet()) {
                try {
                    UUID uuid = UUID.fromString(entry.getKey());
                    FurryRace race = FurryRace.fromId(entry.getValue());
                    if (race != null) {
                        playerRaces.put(uuid, race);
                    }
                } catch (Exception ignored) {}
            }
        }
    }

    private void syncToConfig() {
        if (config != null) {
            Map<String, String> map = new HashMap<>();
            for (Map.Entry<UUID, FurryRace> entry : playerRaces.entrySet()) {
                map.put(entry.getKey().toString(), entry.getValue().getId());
            }
            config.setPlayerRaces(map);
            if (onConfigChanged != null) {
                onConfigChanged.run();
            }
        }
    }

    public FurryRace getPlayerRace(UUID playerId) {
        return playerRaces.get(playerId);
    }

    public boolean setPlayerRace(UUID playerId, FurryRace race) {
        if (race == null) {
            return removePlayerRace(playerId);
        }
        playerRaces.put(playerId, race);
        syncToConfig();
        applyRaceAttributes(playerId, race);

        if (adapter != null) {
            adapter.sendPlayerMessage(playerId, "§a[Раса] Ваша раса выбрана: " + race.getFormattedName());
            adapter.sendActionBar(playerId, "§aВыбрана раса: " + race.getFormattedName());
            adapter.playPlayerSound(playerId, "entity.player.levelup", 1.0f, 1.2f);
        }
        return true;
    }

    public boolean removePlayerRace(UUID playerId) {
        FurryRace removed = playerRaces.remove(playerId);
        if (removed != null) {
            syncToConfig();
            resetPlayerAttributes(playerId);
            if (adapter != null) {
                adapter.clearStatusEffects(playerId);
                adapter.sendPlayerMessage(playerId, "§e[Раса] Ваша раса была сброшена.");
            }
            return true;
        }
        return false;
    }

    public void applyRaceAttributes(UUID playerId, FurryRace race) {
        if (adapter == null || race == null) return;
        adapter.setPlayerAttribute(playerId, "max_health", race.getMaxHealth());
        adapter.setPlayerAttribute(playerId, "movement_speed", race.getMovementSpeed());
        adapter.setPlayerAttribute(playerId, "scale", race.getScale());
    }

    public void resetPlayerAttributes(UUID playerId) {
        if (adapter == null) return;
        adapter.setPlayerAttribute(playerId, "max_health", 20.0);
        adapter.setPlayerAttribute(playerId, "movement_speed", 0.10);
        adapter.setPlayerAttribute(playerId, "scale", 1.0);
    }

    public boolean isFallDamageImmune(UUID playerId) {
        FurryRace race = playerRaces.get(playerId);
        return race != null && race.isFallDamageImmune();
    }

    public boolean isFireImmune(UUID playerId) {
        FurryRace race = playerRaces.get(playerId);
        return race != null && race.isFireImmune();
    }

    public Collection<FurryRace> getAllRaces() {
        return List.of(FurryRace.values());
    }

    public Map<UUID, FurryRace> getAllPlayerRaces() {
        return Collections.unmodifiableMap(playerRaces);
    }

    public long getRemainingCooldownTicks(UUID playerId) {
        Long last = abilityCooldowns.get(playerId);
        if (last == null) return 0;
        FurryRace race = playerRaces.get(playerId);
        if (race == null) return 0;
        long cdTicks = race.getAbilityCooldownSeconds() * 20L;
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        long diff = currentTick - last;
        return Math.max(0, cdTicks - diff);
    }

    public int getRemainingCooldownSeconds(UUID playerId) {
        long remTicks = getRemainingCooldownTicks(playerId);
        return (int) ((remTicks + 19) / 20);
    }

    /**
     * Headless fallback ability trigger for unit testing or non-entity execution.
     */
    public boolean tryActivateAbility(UUID playerId) {
        FurryRace race = playerRaces.get(playerId);
        if (race == null) return false;

        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        Long lastUsed = abilityCooldowns.get(playerId);
        long cdTicks = race.getAbilityCooldownSeconds() * 20L;

        if (lastUsed != null && (currentTick - lastUsed) < cdTicks) {
            long remSeconds = (cdTicks - (currentTick - lastUsed) + 19) / 20;
            if (adapter != null) {
                adapter.sendActionBar(playerId, "§cПерезарядка: §e" + remSeconds + "с");
                adapter.playPlayerSound(playerId, "entity.villager.no", 0.8f, 1.2f);
            }
            return false;
        }

        abilityCooldowns.put(playerId, currentTick);

        if (adapter != null) {
            switch (race) {
                case FOX -> {
                    adapter.addPlayerVelocity(playerId, 1.4, 0.25, 0.0);
                    adapter.applyStatusEffect(playerId, "invisibility", 50, 0, false, false);
                    adapter.applyStatusEffect(playerId, "resistance", 50, 0, false, true);
                    adapter.applyStatusEffect(playerId, "speed", 50, 1, false, true);
                    adapter.playPlayerSound(playerId, "entity.fox.screech", 1.2f, 1.2f);
                    adapter.sendActionBar(playerId, "§6Танец Кицунэ §7(Рывок и Скрытность)");
                }
                case WOLF -> {
                    adapter.applyStatusEffect(playerId, "strength", 200, 1, false, true);
                    adapter.applyStatusEffect(playerId, "speed", 200, 0, false, true);
                    adapter.playSound("entity.wolf.howl", 1.8f, 0.9f);
                    adapter.sendActionBar(playerId, "§cБоевой Вой §7(+Сила союзникам)");
                }
                case CAT -> {
                    adapter.addPlayerVelocity(playerId, -1.3, 0.75, 0.0);
                    adapter.applyStatusEffect(playerId, "speed", 100, 2, false, true);
                    adapter.applyStatusEffect(playerId, "slow_falling", 100, 0, false, true);
                    adapter.playPlayerSound(playerId, "entity.cat.hiss", 1.3f, 1.0f);
                    adapter.sendActionBar(playerId, "§eКошачий Отскок §7(Акробатический прыжок)");
                }
                case BEAR -> {
                    adapter.addPlayerVelocity(playerId, 1.6, 0.1, 0.0);
                    adapter.applyStatusEffect(playerId, "resistance", 60, 1, false, true);
                    adapter.playSound("entity.ravager.roar", 1.8f, 0.9f);
                    adapter.sendActionBar(playerId, "§6Яростный Таран §7(Сокрушение)");
                }
                case RABBIT -> {
                    adapter.addPlayerVelocity(playerId, 0.0, 1.65, 0.0);
                    adapter.playPlayerSound(playerId, "entity.rabbit.jump", 1.5f, 0.8f);
                    adapter.sendActionBar(playerId, "§fСупер-Прыжок §7(Взмыв в воздух)");
                }
                case DRAGON -> {
                    adapter.addPlayerVelocity(playerId, 0.5, 0.9, 0.0);
                    adapter.applyStatusEffect(playerId, "slow_falling", 320, 0, false, true);
                    adapter.playSound("entity.ender_dragon.growl", 1.4f, 0.8f);
                    adapter.sendActionBar(playerId, "§cДраконье Парение §7(Взлёт и поток пламени)");
                }
                case RACCOON -> {
                    adapter.applyStatusEffect(playerId, "invisibility", 80, 0, false, true);
                    adapter.applyStatusEffect(playerId, "speed", 80, 2, false, true);
                    adapter.playSound("entity.generic.explode", 0.9f, 1.6f);
                    adapter.sendActionBar(playerId, "§8Дымовой Трюк §7(Скрытность и Хаос)");
                }
                case DEER -> {
                    adapter.addPlayerVelocity(playerId, 1.5, 0.25, 0.0);
                    adapter.playSound("entity.goat.ram_impact", 1.3f, 1.0f);
                    adapter.sendActionBar(playerId, "§2Рогатый Натиск §7(Оглушение)");
                }
                case ARCTIC_FOX -> {
                    adapter.applyStatusEffect(playerId, "night_vision", 120, 0, false, false);
                    adapter.applyStatusEffect(playerId, "speed", 120, 1, false, true);
                    adapter.playSound("block.snow.break", 1.4f, 1.0f);
                    adapter.sendActionBar(playerId, "§bБелая Мгла §7(Снежная завеса)");
                }
                case CROW -> {
                    adapter.applyStatusEffect(playerId, "speed", 80, 0, false, true);
                    adapter.playSound("entity.parrot.imitate.phantom", 1.2f, 1.2f);
                    adapter.sendActionBar(playerId, "§8Крылатый Дозор §7(Разведка и метка)");
                }
                case BADGER -> {
                    adapter.applyStatusEffect(playerId, "haste", 100, 1, false, true);
                    adapter.playSound("entity.iron_golem.attack", 1.2f, 0.8f);
                    adapter.sendActionBar(playerId, "§6Слабое Место §7(Пробитие укреплений)");
                }
                case GOAT -> {
                    adapter.addPlayerVelocity(playerId, 1.8, 0.35, 0.0);
                    adapter.playSound("entity.goat.ram_impact", 1.4f, 1.1f);
                    adapter.sendActionBar(playerId, "§fГорный Наскок §7(Таран)");
                }
                case BEAVER -> {
                    adapter.applyStatusEffect(playerId, "resistance", 200, 1, false, true);
                    adapter.playSound("block.wood.place", 1.3f, 0.9f);
                    adapter.sendActionBar(playerId, "§eЭкстренное Укрепление §7(Броня плотины)");
                }
                case BAT -> {
                    adapter.applyStatusEffect(playerId, "speed", 60, 1, false, true);
                    adapter.playSound("entity.warden.sonic_boom", 1.2f, 1.6f);
                    adapter.sendActionBar(playerId, "§5Эхоимпульс §7(Сонар сквозь стены)");
                }
                case OTTER -> {
                    adapter.addPlayerVelocity(playerId, 1.2, 0.2, 0.0);
                    adapter.playSound("entity.generic.swim", 1.4f, 1.0f);
                    adapter.sendActionBar(playerId, "§3Спасательный Поток §7(Водяная волна)");
                }
                case LYNX -> {
                    adapter.applyStatusEffect(playerId, "speed", 160, 1, false, true);
                    adapter.playSound("entity.cat.purreow", 1.3f, 0.7f);
                    adapter.sendActionBar(playerId, "§cМетка Добычи §7(Охота на цель)");
                }
            }
        }
        return true;
    }

    /**
     * Live Minecraft server ability activation with spatial vectors, particles, and entity interactions.
     */
    public boolean tryActivateAbility(ServerPlayerEntity player) {
        if (player == null) return false;
        UUID uuid = player.getUuid();
        FurryRace race = playerRaces.get(uuid);
        if (race == null) return false;

        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        Long lastUsed = abilityCooldowns.get(uuid);
        long cdTicks = race.getAbilityCooldownSeconds() * 20L;

        if (lastUsed != null && (currentTick - lastUsed) < cdTicks) {
            long remSeconds = (cdTicks - (currentTick - lastUsed) + 19) / 20;
            if (adapter != null) {
                adapter.sendActionBar(uuid, "§c⏳ Способность перезаряжается! Осталось: §e" + remSeconds + "с");
                adapter.playPlayerSound(uuid, "entity.villager.no", 0.8f, 1.2f);
            }
            return false;
        }

        abilityCooldowns.put(uuid, currentTick);
        RaceArtifactManager.syncCooldownSwipe(player, race, race.getAbilityCooldownSeconds());
        ServerWorld world = player.getServerWorld();
        Vec3d look = player.getRotationVec(1.0f);
        double hLen = Math.hypot(look.x, look.z);

        switch (race) {
            case FOX -> {
                // Kitsune Physical Mirage Dash (Рывок вперед)
                Vec3d startPos = player.getPos();
                Vec3d dashVel = new Vec3d(look.x * 2.2, Math.max(0.4, look.y * 1.1), look.z * 2.2);
                player.setVelocity(dashVel);
                player.velocityModified = true;
                player.fallDistance = 0.0f;

                // Decoy Mirage & Dash Trail FX
                world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, startPos.x, startPos.y + 0.8, startPos.z, 25, 0.4, 0.5, 0.4, 0.05);
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, startPos.x, startPos.y + 0.8, startPos.z, 20, 0.3, 0.4, 0.3, 0.05);
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, startPos.x + look.x * 1.5, startPos.y + 1.0, startPos.z + look.z * 1.5, 2, 0.2, 0.2, 0.2, 0.02);

                adapter.playSound("entity.illusioner.mirror_move", 1.3f, 1.2f);
                adapter.playSound("entity.fox.screech", 1.2f, 1.1f);

                // Blind & Slow nearby enemies around launch point
                Box blindBox = Box.of(startPos, 9.0, 6.0, 9.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, blindBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 70, 0, false, true));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2, false, true)); // Slowness III
                        target.sendMessage(Text.literal("§6🦊 Иллюзия Кицунэ ослепила и замедлила вас!"), true);
                    }
                }

                // Stealth: Invisibility + Resistance II + Speed III for 4.5s
                adapter.applyStatusEffect(uuid, "invisibility", 90, 0, false, true);
                adapter.applyStatusEffect(uuid, "resistance", 90, 1, false, true);
                adapter.applyStatusEffect(uuid, "speed", 90, 2, false, true);

                // Guaranteed 100% dodge on next incoming hit for 8s
                foxGuaranteedDodge.put(uuid, currentTick + 160);

                // Arm Shadow Strike for 6 seconds (+6.0 damage + stun on next hit)
                foxShadowStrikeActive.put(uuid, currentTick + 120);
                adapter.sendActionBar(uuid, "§6Иллюзия Кицунэ §7(Рывок · Уворот · Удар из тени)");
            }
            case WOLF -> {
                adapter.playSound("entity.wolf.howl", 2.0f, 0.9f);
                adapter.playSound("block.bell.resonate", 1.5f, 0.6f);
                world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, player.getX(), player.getY() + 1.0, player.getZ(), 35, 0.6, 0.6, 0.6, 0.03);

                // Allies buff: Strength II + Speed I for 8s
                adapter.applyStatusEffect(uuid, "strength", 160, 1, false, true);
                adapter.applyStatusEffect(uuid, "speed", 160, 0, false, true);

                Box box = player.getBoundingBox().expand(16.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    boolean ally = teamManager != null && teamManager.areTeammates(uuid, target.getUuid());
                    double dist = target.distanceTo(player);
                    if (ally) {
                        adapter.applyStatusEffect(target.getUuid(), "strength", 160, 1, false, true);
                        adapter.applyStatusEffect(target.getUuid(), "speed", 160, 0, false, true);
                        adapter.sendActionBar(target.getUuid(), "§a🐺 Вой стаи: +Сила II, +Скорость I");
                    } else if (dist <= 14.0) {
                        // Combat Disorientation / Concussion Debuff (reduced to 4.5s)
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 90, 1, false, true)); // 4.5s Nausea
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 90, 1, false, true)); // 4.5s Weakness II
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 90, 1, false, true)); // 4.5s Slowness II
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 90, 1, false, true));
                        target.playSound(SoundEvents.BLOCK_BELL_RESONATE, 1.5f, 0.6f);
                        target.sendMessage(Text.literal("§c🐺 Вы оглушены грозным воем волка!"), true);
                    }
                }
                adapter.sendActionBar(uuid, "§cБоевой Вой §7(Союзники усилены, враги дезориентированы)");
            }
            case CAT -> {
                // Cat leap backwards
                double vx = (hLen > 0.001 ? -look.x / hLen : 0) * 1.3;
                double vz = (hLen > 0.001 ? -look.z / hLen : 0) * 1.3;
                player.addVelocity(vx, 0.75, vz);
                player.velocityModified = true;
                world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 20, 0.4, 0.2, 0.4, 0.05);
                adapter.applyStatusEffect(uuid, "speed", 100, 2, false, true);
                adapter.applyStatusEffect(uuid, "slow_falling", 100, 0, false, true);
                adapter.playPlayerSound(uuid, "entity.cat.hiss", 1.4f, 1.0f);

                Box box = player.getBoundingBox().expand(6.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        Vec3d diff = target.getPos().subtract(player.getPos());
                        double d = Math.hypot(diff.x, diff.z);
                        double kx = (d > 0.01 ? diff.x / d : 1.0) * 1.0;
                        double kz = (d > 0.01 ? diff.z / d : 0.0) * 1.0;
                        target.addVelocity(kx, 0.35, kz);
                        target.velocityModified = true;
                    }
                }
                adapter.sendActionBar(uuid, "§eКошачий Отскок §7(Прыжок назад + Ускорение)");
            }
            case BEAR -> {
                Vec3d chargeDir = new Vec3d(look.x, 0, look.z);
                if (chargeDir.lengthSquared() < 0.001) {
                    chargeDir = new Vec3d(0, 0, 1);
                } else {
                    chargeDir = chargeDir.normalize();
                }
                activeBearCharges.put(uuid, new BearCharge(chargeDir, currentTick + 50)); // 2.5s = 50 ticks
                adapter.applyStatusEffect(uuid, "resistance", 60, 1, false, true);
                adapter.playSound("entity.ravager.roar", 1.8f, 0.9f);
                adapter.playSound("entity.warden.heartbeat", 1.4f, 0.8f);
                adapter.sendActionBar(uuid, "§6Яростный Таран §7(Сокрушение преград)");
            }
            case RABBIT -> {
                player.addVelocity(look.x * 1.3, 1.65, look.z * 1.3);
                player.velocityModified = true;
                player.fallDistance = -25f;
                world.spawnParticles(ParticleTypes.POOF, player.getX(), player.getY(), player.getZ(), 30, 0.4, 0.1, 0.4, 0.05);
                adapter.playPlayerSound(uuid, "entity.rabbit.jump", 1.6f, 0.7f);
                adapter.playSound("entity.wind_charge.throw", 1.4f, 1.2f);

                activeRabbitSlams.put(uuid, currentTick + 100);
                adapter.sendActionBar(uuid, "§fСупер-Прыжок §7(Приземлитесь для сейсмического удара)");
            }
            case DRAGON -> {
                // Rebalanced dragon flight to 10s (200 ticks)
                dragonFlightActive.put(uuid, currentTick + 200);
                adapter.applyStatusEffect(uuid, "slow_falling", 200, 0, false, true);
                adapter.applyStatusEffect(uuid, "resistance", 200, 0, false, true);
                player.addVelocity(look.x * 0.5, 1.0, look.z * 0.5);
                player.velocityModified = true;
                player.fallDistance = 0f;

                adapter.playSound("entity.ender_dragon.growl", 1.3f, 1.1f);
                adapter.playSound("entity.ender_dragon.flap", 1.5f, 0.9f);

                boolean isAirborne = !player.isOnGround() || isDragonFlying(uuid);
                double maxRange = isAirborne ? 10.0 : 5.0;

                for (double d = 1.0; d <= maxRange; d += 1.0) {
                    double fx = player.getX() + look.x * d;
                    double fy = player.getY() + 1.2 + look.y * d;
                    double fz = player.getZ() + look.z * d;
                    world.spawnParticles(ParticleTypes.FLAME, fx, fy, fz, 8, 0.3, 0.3, 0.3, 0.04);
                    world.spawnParticles(ParticleTypes.DRAGON_BREATH, fx, fy, fz, 4, 0.2, 0.2, 0.2, 0.02);
                }

                Box box = player.getBoundingBox().expand(maxRange);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        Vec3d dir = target.getPos().subtract(player.getPos());
                        if (dir.length() <= maxRange && dir.normalize().dotProduct(look) > 0.35) {
                            target.setFireTicks(120);
                            target.damage(world.getDamageSources().onFire(), 4.0f);
                        }
                    }
                }
                adapter.sendActionBar(uuid, "§cДраконье Парение §7(Полет 10с · Пламя " + (int)maxRange + "м)");
            }
            case RACCOON -> {
                adapter.playSound("entity.generic.explode", 0.9f, 1.5f);
                world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, player.getX(), player.getY() + 0.8, player.getZ(), 50, 1.2, 0.5, 1.2, 0.03);
                adapter.applyStatusEffect(uuid, "invisibility", 80, 0, false, true);
                adapter.applyStatusEffect(uuid, "speed", 80, 2, false, true);

                Box box = player.getBoundingBox().expand(7.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        adapter.applyStatusEffect(target.getUuid(), "blindness", 50, 0, false, true);
                        adapter.applyStatusEffect(target.getUuid(), "nausea", 50, 0, false, true);
                        adapter.applyStatusEffect(target.getUuid(), "slowness", 50, 1, false, true);

                        // Pickpocket: Steal up to 8 iron from nearby enemy
                        if (target.distanceTo(player) <= 3.5) {
                            int count = 0;
                            for (ItemStack s : target.getInventory().main) {
                                if (s.isOf(Items.IRON_INGOT)) {
                                    int take = Math.min(s.getCount(), 8);
                                    s.decrement(take);
                                    player.getInventory().offerOrDrop(new ItemStack(Items.IRON_INGOT, take));
                                    count += take;
                                    break;
                                }
                            }
                            if (count > 0) {
                                player.sendMessage(Text.literal("§8🦝 Украдено §f" + count + "x Железо §8у " + target.getName().getString()), true);
                                target.sendMessage(Text.literal("§c🦝 Енот стащил у вас §f" + count + "x Железо§c!"), true);
                            }
                        }
                    }
                }
                adapter.sendActionBar(uuid, "§8Дымовой Трюк §7(Скрытность, дым и кража железа)");
            }
            case DEER -> {
                double vx = (hLen > 0.001 ? look.x / hLen : 0) * 1.5;
                double vz = (hLen > 0.001 ? look.z / hLen : 0) * 1.5;
                player.addVelocity(vx, 0.25, vz);
                player.velocityModified = true;
                adapter.playSound("entity.goat.ram_impact", 1.5f, 1.0f);
                adapter.playSound("block.anvil.land", 1.1f, 1.3f);
                world.spawnParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.6, 0.6, 0.6, 0.1);

                Box box = player.getBoundingBox().expand(5.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        target.damage(world.getDamageSources().playerAttack(player), 5.0f);
                        target.setVelocity(0, 0, 0);
                        target.velocityModified = true;

                        // Rebalanced STUN: 1.5s (30 ticks)
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 30, 6, false, true));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 30, 2, false, true));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 30, 0, false, true));
                        target.playSound(SoundEvents.BLOCK_ANVIL_LAND, 1.2f, 1.2f);
                        target.playSound(SoundEvents.ITEM_SHIELD_BREAK, 1.2f, 0.8f);
                        world.spawnParticles(ParticleTypes.ANGRY_VILLAGER, target.getX(), target.getY() + 1.8, target.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
                        target.sendMessage(Text.literal("§c💥 Вы оглушены таранным ударом оленя!"), true);
                    }
                }

                Box allyBox = player.getBoundingBox().expand(10.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, allyBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager != null && teamManager.areTeammates(uuid, target.getUuid())) {
                        target.heal(4.0f);
                        target.clearStatusEffects();
                        adapter.applyStatusEffect(target.getUuid(), "regeneration", 100, 0, false, true);
                        world.spawnParticles(ParticleTypes.HEART, target.getX(), target.getY() + 1.2, target.getZ(), 8, 0.4, 0.4, 0.4, 0.05);
                        adapter.sendActionBar(target.getUuid(), "§a🦌 Благословение оленя: очищение и исцеление (+4 HP)");
                    }
                }
                adapter.sendActionBar(uuid, "§2Рогатый Натиск §7(Враги сбиты, союзники исцелены)");
            }
            case ARCTIC_FOX -> {
                Vec3d center = player.getPos();
                activeArcticBlizzards.put(uuid, currentTick + 120); // 6s
                adapter.applyStatusEffect(uuid, "night_vision", 160, 0, false, true);
                adapter.applyStatusEffect(uuid, "speed", 120, 1, false, true);
                world.playSound(null, center.x, center.y, center.z, SoundEvents.BLOCK_POWDER_SNOW_STEP, net.minecraft.sound.SoundCategory.PLAYERS, 1.8f, 0.8f);

                Box box = player.getBoundingBox().expand(7.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 80, 0, false, true));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 1, false, true));
                        target.sendMessage(Text.literal("§b❄ Белая Мгла песца окутала вас метелью!"), true);
                    }
                }
                adapter.sendActionBar(uuid, "§bБелая Мгла §7(Снежная завеса 7м)");
            }
            case CROW -> {
                Vec3d eye = player.getEyePos();
                world.playSound(null, eye.x, eye.y, eye.z, SoundEvents.ENTITY_PARROT_IMITATE_PHANTOM, net.minecraft.sound.SoundCategory.PLAYERS, 1.5f, 1.1f);
                for (double d = 2.0; d <= 18.0; d += 1.5) {
                    Vec3d pt = eye.add(look.multiply(d));
                    world.spawnParticles(ParticleTypes.SOUL, pt.x, pt.y, pt.z, 2, 0.1, 0.1, 0.1, 0.02);
                }
                int spotted = 0;
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, player.getBoundingBox().expand(18.0), p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        Vec3d toTarget = target.getEyePos().subtract(eye);
                        double proj = toTarget.dotProduct(look);
                        if (proj > 0 && proj <= 18.0) {
                            Vec3d closestPoint = eye.add(look.multiply(proj));
                            if (closestPoint.distanceTo(target.getEyePos()) <= 5.0) {
                                target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 80, 0, false, true));
                                target.sendMessage(Text.literal("§8🦅 Призрачный ворон заметил вас!"), true);
                                spotted++;
                            }
                        }
                    }
                }
                adapter.sendActionBar(uuid, "§8Крылатый Дозор §7(Обнаружено целей: §e" + spotted + "§7)");
            }
            case BADGER -> {
                HitResult hit = world.raycast(new RaycastContext(player.getEyePos(), player.getEyePos().add(look.multiply(6.0)), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    BlockPos bpos = BlockPos.ofFloored(hit.getPos());
                    activeBadgerBreachMarks.put(uuid, bpos);
                    world.playSound(null, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, SoundEvents.ENTITY_IRON_GOLEM_ATTACK, net.minecraft.sound.SoundCategory.PLAYERS, 1.4f, 0.7f);
                    world.spawnParticles(ParticleTypes.CRIT, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, 25, 0.8, 0.8, 0.8, 0.05);
                    adapter.applyStatusEffect(uuid, "haste", 100, 1, false, true);
                    adapter.sendActionBar(uuid, "§6Слабое Место §7(Стена 3х3 помечена на 5с)");
                } else {
                    adapter.applyStatusEffect(uuid, "haste", 100, 1, false, true);
                    adapter.sendActionBar(uuid, "§6Спешка Подрывника §7(+Спешка II на 5с)");
                }
            }
            case GOAT -> {
                Vec3d ramVel = new Vec3d(look.x * 2.2, 0.42, look.z * 2.2);
                player.setVelocity(ramVel);
                player.velocityModified = true;
                player.fallDistance = 0f;
                world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_GOAT_SCREAMING_RAM_IMPACT, net.minecraft.sound.SoundCategory.PLAYERS, 1.6f, 1.1f);
                world.spawnParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 0.5, player.getZ(), 2, 0.2, 0.2, 0.2, 0);

                Box ramBox = player.getBoundingBox().expand(2.2);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, ramBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        Vec3d push = look.normalize().multiply(1.8).add(0, 0.45, 0);
                        target.setVelocity(push);
                        target.velocityModified = true;
                        target.damage(world.getDamageSources().playerAttack(player), 5.0f);
                        target.sendMessage(Text.literal("§f🐐 Козёл сбил вас горным наскоком!"), true);
                        break;
                    }
                }
                adapter.sendActionBar(uuid, "§fГорный Наскок §7(Мощный таран вперед)");
            }
            case BEAVER -> {
                BlockPos ppos = player.getBlockPos();
                int count = 0;
                for (int dx = -2; dx <= 2 && count < 6; dx++) {
                    for (int dy = -1; dy <= 2 && count < 6; dy++) {
                        for (int dz = -2; dz <= 2 && count < 6; dz++) {
                            BlockPos check = ppos.add(dx, dy, dz);
                            if (!world.getBlockState(check).isAir() && !(world.getBlockState(check).getBlock() instanceof net.minecraft.block.BedBlock)) {
                                activeFortifiedBlocks.put(check, currentTick + 200); // 10s
                                world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, check.getX() + 0.5, check.getY() + 0.5, check.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.02);
                                count++;
                            }
                        }
                    }
                }
                adapter.applyStatusEffect(uuid, "resistance", 200, 1, false, true);
                world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_WOOD_PLACE, net.minecraft.sound.SoundCategory.BLOCKS, 1.5f, 0.8f);
                adapter.sendActionBar(uuid, "§eЭкстренное Укрепление §7(Укреплено блоков: " + count + ")");
            }
            case BAT -> {
                world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, net.minecraft.sound.SoundCategory.PLAYERS, 1.3f, 1.5f);
                world.spawnParticles(ParticleTypes.SONIC_BOOM, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0, 0, 0, 0);
                int pinged = 0;
                Box sonarBox = player.getBoundingBox().expand(12.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, sonarBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 60, 0, false, true));
                        pinged++;
                    }
                }
                adapter.sendActionBar(uuid, "§5Эхоимпульс §7(Засечено целей в радиусе 12м: §e" + pinged + "§7)");
            }
            case OTTER -> {
                Vec3d eye = player.getEyePos();
                world.playSound(null, eye.x, eye.y, eye.z, SoundEvents.ENTITY_PLAYER_SPLASH_HIGH_SPEED, net.minecraft.sound.SoundCategory.PLAYERS, 1.6f, 0.9f);
                for (double d = 1.0; d <= 8.0; d += 1.0) {
                    Vec3d pt = eye.add(look.multiply(d));
                    world.spawnParticles(ParticleTypes.SPLASH, pt.x, pt.y - 0.3, pt.z, 8, 0.3, 0.2, 0.3, 0.05);
                    world.spawnParticles(ParticleTypes.BUBBLE_COLUMN_UP, pt.x, pt.y - 0.2, pt.z, 4, 0.2, 0.2, 0.2, 0.02);
                }
                Box waveBox = player.getBoundingBox().expand(look.x * 8.0, 2.0, look.z * 8.0).expand(2.5, 1.0, 2.5);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, waveBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    boolean ally = teamManager != null && teamManager.areTeammates(uuid, target.getUuid());
                    if (ally) {
                        target.removeStatusEffect(StatusEffects.SLOWNESS);
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 80, 1, false, true));
                        Vec3d boost = look.normalize().multiply(1.2).add(0, 0.3, 0);
                        target.setVelocity(boost);
                        target.velocityModified = true;
                        target.sendMessage(Text.literal("§3🦦 Спасательный поток выдры вынес вас из опасности!"), true);
                    } else {
                        Vec3d repel = look.normalize().multiply(1.5).add(0, 0.35, 0);
                        target.setVelocity(repel);
                        target.velocityModified = true;
                        target.sendMessage(Text.literal("§3🌊 Вас смыло водяным потоком выдры!"), true);
                    }
                }
                adapter.sendActionBar(uuid, "§3Спасательный Поток §7(Волна 8м)");
            }
            case LYNX -> {
                ServerPlayerEntity victim = null;
                double bestDist = 16.0;
                Box searchBox = player.getBoundingBox().expand(15.0);
                for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, searchBox, p -> p != player && p.isAlive() && !p.isSpectator())) {
                    if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                        double d = target.distanceTo(player);
                        Vec3d toTarget = target.getPos().subtract(player.getPos()).normalize();
                        if (d < bestDist && look.dotProduct(toTarget) > 0.4) {
                            bestDist = d;
                            victim = target;
                        }
                    }
                }
                if (victim != null) {
                    activeLynxMarks.put(uuid, victim.getUuid());
                    victim.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 160, 0, false, true));
                    victim.playSound(SoundEvents.ENTITY_CAT_HISS, 1.5f, 0.7f);
                    victim.sendMessage(Text.literal("§c🐾 На вас объявлена охота! Рысь взяла ваш след!"), true);

                    adapter.applyStatusEffect(uuid, "speed", 160, 1, false, true);
                    world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_CAT_PURREOW, net.minecraft.sound.SoundCategory.PLAYERS, 1.4f, 0.8f);
                    adapter.sendActionBar(uuid, "§cМетка Добычи §7(Цель: §e" + victim.getName().getString() + "§7)");
                } else {
                    adapter.applyStatusEffect(uuid, "speed", 120, 1, false, true);
                    adapter.sendActionBar(uuid, "§cОхотничий Спринт §7(Скорость II на 6с)");
                }
            }
        }
        return true;
    }

    public static void scrambleHotbar(ServerPlayerEntity victim) {
        if (victim == null) return;
        var inv = victim.getInventory();
        List<ItemStack> hotbarStacks = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            hotbarStacks.add(inv.getStack(i).copy());
        }
        Collections.shuffle(hotbarStacks);
        for (int i = 0; i < 9; i++) {
            inv.setStack(i, hotbarStacks.get(i));
        }
        inv.markDirty();
        victim.currentScreenHandler.sendContentUpdates();
        victim.playerScreenHandler.sendContentUpdates();
        victim.playSound(SoundEvents.ENTITY_ITEM_PICKUP, 1.2f, 0.5f);
        victim.playSound(SoundEvents.BLOCK_DISPENSER_DISPENSE, 1.0f, 1.8f);
        victim.sendMessage(Text.literal("§c🦝 Енот перемешал предметы на вашей панели быстрого доступа!"), true);
    }

    public boolean canRaccoonScramble(UUID uuid) {
        Long last = raccoonScrambleCooldowns.get(uuid);
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        return last == null || (currentTick - last) >= 500L; // 25s cooldown
    }

    public void recordRaccoonScramble(UUID uuid) {
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        raccoonScrambleCooldowns.put(uuid, currentTick);
    }

    public boolean isDragonFlying(UUID uuid) {
        Long expiry = dragonFlightActive.get(uuid);
        return expiry != null && (adapter != null ? adapter.getCurrentTick() : 0) < expiry;
    }

    public boolean canTriggerCatNineLives(UUID uuid) {
        Long last = catNineLivesCooldowns.get(uuid);
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        return last == null || (currentTick - last) >= 2000L; // 100s cooldown
    }

    public void triggerCatNineLives(ServerPlayerEntity player) {
        if (player == null) return;
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        catNineLivesCooldowns.put(player.getUuid(), currentTick);

        player.setHealth(4.0f);
        player.clearStatusEffects();
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 50, 4, false, true)); // Resistance V (Invulnerability) for 2.5s
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 80, 0, false, true)); // 4.0s
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 80, 2, false, true)); // Speed III for 4.0s
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 80, 1, false, true));

        player.playSound(SoundEvents.ITEM_TOTEM_USE, 1.4f, 1.2f);
        player.playSound(SoundEvents.ENTITY_CAT_HISS, 1.5f, 1.0f);
        player.getServerWorld().spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.4, 0.4, 0.1);
        player.getServerWorld().spawnParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.0, player.getZ(), 2, 0, 0, 0, 0);

        player.sendMessage(Text.literal("§e🐱 [9 Жизней] Ваша кошачья душа спасла вас от гибели! Активировано бессмертие, невидимость и ускорение!"), false);
    }

    public boolean hasFoxShadowStrike(UUID uuid) {
        Long expire = foxShadowStrikeActive.get(uuid);
        return expire != null && (adapter != null ? adapter.getCurrentTick() : 0) <= expire;
    }

    public void consumeFoxShadowStrike(UUID uuid) {
        foxShadowStrikeActive.remove(uuid);
    }

    public boolean shouldFoxDodge(UUID uuid) {
        FurryRace race = playerRaces.get(uuid);
        if (race == FurryRace.FOX) {
            Long guaranteed = foxGuaranteedDodge.remove(uuid);
            long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
            if (guaranteed != null && currentTick <= guaranteed) {
                return true; // 100% guaranteed dodge from ability!
            }
            return random.nextDouble() < 0.15; // 15% base passive dodge chance
        }
        return false;
    }

    public void recordCombat(UUID uuid) {
        if (uuid != null) {
            long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
            lynxLastCombatTick.put(uuid, currentTick);
        }
    }

    public boolean canLynxFirstStrike(UUID uuid) {
        if (uuid == null) return false;
        if (getPlayerRace(uuid) != FurryRace.LYNX) return false;
        Long last = lynxLastCombatTick.get(uuid);
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        return last == null || (currentTick - last) >= 60; // 3 seconds out of combat
    }

    /**
     * Ticks passive effects and balancing debuffs for living players in PREPARATION or WAR phases.
     */
    public void tick(GamePhase currentPhase) {
        tick(null, currentPhase);
    }

    public void tick(MinecraftServer server, GamePhase currentPhase) {
        if (adapter == null) return;
        if (config != null && !config.isRacesEnabled()) return;
        if (currentPhase != GamePhase.PREPARATION && currentPhase != GamePhase.WAR) {
            return;
        }

        long currentTick = adapter.getCurrentTick();

        // 1. Tick server players for live mechanics (Rabbit double jump & slam, Bear charge, Dragon flight)
        if (server != null && server.getPlayerManager() != null) {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                tickLivingPlayer(p, server, currentTick);
            }
        }

        // 2. Apply perks periodically (every 40 ticks = 2s) with 100 ticks (5s) duration
        if (currentTick % 40 != 0) {
            return;
        }

        for (Map.Entry<UUID, FurryRace> entry : playerRaces.entrySet()) {
            UUID playerId = entry.getKey();
            if (!adapter.isPlayerOnline(playerId)) continue;

            FurryRace race = entry.getValue();

            // 1. Passive perks (night_vision given 320 ticks to stay > 200 ticks and prevent client flickering)
            for (RaceEffect effect : race.getPassiveEffects()) {
                int duration = effect.effectId().equals("night_vision") ? 320 : 100;
                adapter.applyStatusEffect(playerId, effect.effectId(), duration, effect.amplifier(), true, false);
            }

            // 2. Balancing Debuff checks when running on Minecraft server
            checkServerSideDebuffs(playerId, race);
        }
    }

    private void checkServerSideDebuffs(UUID playerId, FurryRace race) {
        if (com.puffspark.furgame.FurGameServer.getInstance() == null) return;
        var server = com.puffspark.furgame.FurGameServer.getInstance().getServer();
        if (server == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null || !player.isAlive() || player.isSpectator()) return;

        switch (race) {
            case CAT -> {
                // Hydrophobia: in water or rain gets Slowness II & Weakness I
                if (player.isTouchingWaterOrRain()) {
                    adapter.applyStatusEffect(playerId, "slowness", 60, 1, false, true);
                    adapter.applyStatusEffect(playerId, "weakness", 60, 0, false, true);
                    adapter.sendActionBar(playerId, "§9💧 [Гидрофобия] Вода ослабляет кота!");
                }
            }
            case DRAGON -> {
                // Water vulnerability: water and rain burn the dragon
                if (player.isTouchingWaterOrRain()) {
                    adapter.applyStatusEffect(playerId, "slowness", 60, 0, false, true);
                    player.damage(player.getServerWorld().getDamageSources().drown(), 1.0f);
                    adapter.sendActionBar(playerId, "§c💧 [Водная уязвимость] Вода обжигает чешую дракона!");
                }
            }
            case WOLF -> {
                // Pack solitude: weakness if all teammates are > 25 blocks away
                if (teamManager != null) {
                    var myTeam = teamManager.getPlayerTeam(playerId);
                    if (myTeam != null && myTeam.getMembers().size() > 1) {
                        double minDistance = Double.MAX_VALUE;
                        for (UUID mateId : myTeam.getMembers()) {
                            if (mateId.equals(playerId)) continue;
                            ServerPlayerEntity mate = server.getPlayerManager().getPlayer(mateId);
                            if (mate != null && mate.isAlive() && !mate.isSpectator()
                                    && mate.getServerWorld() == player.getServerWorld()) {
                                double d = player.distanceTo(mate);
                                if (d < minDistance) {
                                    minDistance = d;
                                }
                            }
                        }
                        if (minDistance > 25.0) {
                            adapter.applyStatusEffect(playerId, "weakness", 60, 0, false, true);
                            adapter.sendActionBar(playerId, "§7🐺 [Стайная тоска] Вы слишком далеко от стаи (>25м)!");
                        }
                    }
                }
            }
            case RACCOON -> {
                // Sunlight weakness: daytime open sky
                ServerWorld world = player.getServerWorld();
                if (world.isDay() && !world.isRaining() && world.isSkyVisible(player.getBlockPos())) {
                    adapter.applyStatusEffect(playerId, "weakness", 60, 0, false, true);
                    adapter.sendActionBar(playerId, "§e☀ [Светобоязнь] Яркое солнце ослабляет енота!");
                }
            }
            case DEER -> {
                // Claustrophobia: Y < 55
                if (player.getY() < 55.0) {
                    adapter.applyStatusEffect(playerId, "weakness", 60, 0, false, true);
                    adapter.applyStatusEffect(playerId, "mining_fatigue", 60, 0, false, true);
                    adapter.sendActionBar(playerId, "§8⛏ [Клаустрофобия] Тяжело дышать в глубинах шахт!");
                }
            }
            case BEAR -> {
                // High hunger exhaustion
                if (player.isSprinting()) {
                    player.addExhaustion(0.04f);
                }
            }
            case FOX -> {
                // Fragile & fast hunger burn
                if (player.isSprinting()) {
                    player.addExhaustion(0.02f);
                }
            }
            default -> {}
        }
    }

    /**
     * Immediately applies perks and attributes to a player (e.g. upon respawn or match start).
     */
    public void applyImmediatePerks(UUID playerId) {
        if (adapter == null) return;
        FurryRace race = playerRaces.get(playerId);
        if (race != null) {
            applyRaceAttributes(playerId, race);
            for (RaceEffect effect : race.getPassiveEffects()) {
                int duration = effect.effectId().equals("night_vision") ? 320 : 120;
                adapter.applyStatusEffect(playerId, effect.effectId(), duration, effect.amplifier(), true, false);
            }
            if (com.puffspark.furgame.FurGameServer.getInstance() != null) {
                var srv = com.puffspark.furgame.FurGameServer.getInstance().getServer();
                if (srv != null && srv.getPlayerManager() != null) {
                    var player = srv.getPlayerManager().getPlayer(playerId);
                    if (player != null) {
                        RaceArtifactManager.ensureArtifactInSlot(player, race);
                    }
                }
            }
        }
    }

    private void tickLivingPlayer(ServerPlayerEntity player, MinecraftServer server, long currentTick) {
        if (player == null || !player.isAlive()) return;
        UUID uuid = player.getUuid();
        FurryRace race = playerRaces.get(uuid);
        if (race == null) return;
        ServerWorld world = player.getServerWorld();

        // 1. Rabbit Double Jump & Landing Stomp
        if (race == FurryRace.RABBIT) {
            if (player.isOnGround()) {
                // Landing Stomp check
                if (activeRabbitSlams.remove(uuid) != null) {
                    world.spawnParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY(), player.getZ(), 4, 0.5, 0.1, 0.5, 0.05);
                    player.playSound(SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.8f);
                    player.playSound(SoundEvents.BLOCK_ANVIL_LAND, 1.1f, 1.0f);

                    Box box = player.getBoundingBox().expand(6.0, 2.0, 6.0);
                    for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                        if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                            Vec3d diff = target.getPos().subtract(player.getPos());
                            double d = Math.hypot(diff.x, diff.z);
                            double kx = (d > 0.01 ? diff.x / d : 1.0) * 1.3;
                            double kz = (d > 0.01 ? diff.z / d : 0.0) * 1.3;
                            target.addVelocity(kx, 0.55, kz);
                            target.velocityModified = true;

                            target.damage(world.getDamageSources().playerAttack(player), 6.0f);
                            target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 6, false, true));
                            target.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 40, 3, false, true));
                            target.sendMessage(Text.literal("§c🐰 Землетрясение от прыжка кролика оглушило и отбросило вас!"), true);
                        }
                    }
                }

                // Recharge passive double jump
                if (!player.isCreative() && !player.isSpectator() && !player.getAbilities().allowFlying) {
                    player.getAbilities().allowFlying = true;
                    player.sendAbilitiesUpdate();
                }
            } else {
                // In air
                if (player.getAbilities().flying && !player.isCreative() && !player.isSpectator()) {
                    player.getAbilities().flying = false;
                    player.getAbilities().allowFlying = false;
                    player.sendAbilitiesUpdate();

                    Vec3d look = player.getRotationVec(1.0f);
                    player.setVelocity(look.x * 0.75, 0.75, look.z * 0.75);
                    player.velocityModified = true;
                    player.fallDistance = 0f;

                    player.playSound(SoundEvents.ENTITY_RABBIT_JUMP, 1.4f, 1.2f);
                    player.playSound(SoundEvents.ENTITY_WIND_CHARGE_THROW, 0.8f, 1.4f);
                    world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(), 15, 0.3, 0.1, 0.3, 0.05);
                }
            }
        }

        // 2. Bear Rampaging Charge
        if (race == FurryRace.BEAR) {
            BearCharge charge = activeBearCharges.get(uuid);
            if (charge != null) {
                if (currentTick >= charge.expiryTick) {
                    activeBearCharges.remove(uuid);
                } else {
                    player.setVelocity(charge.direction.x * 0.85, player.getVelocity().y, charge.direction.z * 0.85);
                    player.velocityModified = true;

                    world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, player.getX(), player.getY() + 0.5, player.getZ(), 5, 0.3, 0.2, 0.3, 0.02);
                    if (currentTick % 5 == 0) {
                        player.playSound(SoundEvents.ENTITY_RAVAGER_STEP, 1.0f, 0.8f);
                    }

                    Box box = player.getBoundingBox().expand(1.2);
                    for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p != player && p.isAlive() && !p.isSpectator())) {
                        if (teamManager == null || !teamManager.areTeammates(uuid, target.getUuid())) {
                            if (charge.hitEnemies.add(target.getUuid())) {
                                target.damage(world.getDamageSources().playerAttack(player), 8.0f);
                                target.setVelocity(-charge.direction.z * 1.1 + charge.direction.x * 0.5, 0.5, charge.direction.x * 1.1 + charge.direction.z * 0.5);
                                target.velocityModified = true;

                                target.getItemCooldownManager().set(Items.SHIELD, 60);
                                target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 6, false, true));
                                target.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 40, 3, false, true));
                                target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 40, 0, false, true));

                                target.playSound(SoundEvents.ENTITY_RAVAGER_ATTACK, 1.2f, 0.9f);
                                target.playSound(SoundEvents.ITEM_SHIELD_BREAK, 1.2f, 0.8f);
                                target.sendMessage(Text.literal("§c🐻 Разъярённый медведь сбил вас с ног и оглушил на полном ходу!"), true);
                            }
                        }
                    }
                }
            }
        }

        // 3. Dragon Flight Mode (infinite double jump with mini cooldown)
        if (race == FurryRace.DRAGON) {
            Long expiry = dragonFlightActive.get(uuid);
            if (expiry != null) {
                if (currentTick >= expiry) {
                    dragonFlightActive.remove(uuid);
                    if (!player.isCreative() && !player.isSpectator()) {
                        player.getAbilities().allowFlying = false;
                        player.getAbilities().flying = false;
                        player.sendAbilitiesUpdate();
                        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 140, 0, false, true)); // 7s slow falling
                        player.fallDistance = 0f;
                        player.sendMessage(Text.literal("§e🐉 [Дракон] Полёт окончен. Включено плавное планирование на землю!"), true);
                    }
                } else {
                    Long lastFlap = dragonFlapCooldowns.get(uuid);
                    if (lastFlap == null || (currentTick - lastFlap) >= 12) {
                        if (!player.isCreative() && !player.isSpectator() && !player.getAbilities().allowFlying) {
                            player.getAbilities().allowFlying = true;
                            player.sendAbilitiesUpdate();
                        }
                    }

                    if (player.getAbilities().flying && !player.isCreative() && !player.isSpectator()) {
                        player.getAbilities().flying = false;
                        player.getAbilities().allowFlying = false;
                        player.sendAbilitiesUpdate();
                        dragonFlapCooldowns.put(uuid, currentTick);

                        Vec3d look = player.getRotationVec(1.0f);
                        player.setVelocity(look.x * 0.75, 0.65, look.z * 0.75);
                        player.velocityModified = true;
                        player.fallDistance = 0f;

                        player.playSound(SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.4f, 1.1f);
                        world.spawnParticles(ParticleTypes.FLAME, player.getX(), player.getY(), player.getZ(), 10, 0.3, 0.1, 0.3, 0.04);
                        world.spawnParticles(ParticleTypes.DRAGON_BREATH, player.getX(), player.getY(), player.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
                    }
                }
            }
        }

        // 4. Fox Prowl (stealth sneaking agility)
        if (race == FurryRace.FOX && player.isSneaking()) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 30, 0, false, false));
        }
    }
}
