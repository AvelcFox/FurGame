package com.puffspark.furgame;

import com.puffspark.furgame.adapter.FabricServerAdapter;
import com.puffspark.furgame.barrier.BarrierVisualManager;
import com.puffspark.furgame.bed.BedManager;
import com.puffspark.furgame.command.GameCommands;
import com.puffspark.furgame.config.ConfigLoader;
import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.game.GameManager;
import com.puffspark.furgame.game.GamePhase;
import com.puffspark.furgame.lobby.LobbyDimension;
import com.puffspark.furgame.lobby.LobbyGuiManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;
import com.puffspark.furgame.territory.TerritoryBoundary;
import com.puffspark.furgame.hud.GameHudManager;
import com.puffspark.furgame.race.RaceManager;
import com.puffspark.furgame.center.CenterAltarManager;
import com.puffspark.furgame.fortification.GlyphManager;
import com.puffspark.furgame.item.TacticalItemManager;
import com.puffspark.furgame.race.RaceArtifactManager;
import com.puffspark.furgame.recall.RecallManager;
import com.puffspark.furgame.shop.ShopManager;
import com.puffspark.furgame.stats.MatchStatsManager;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Main dedicated server mod initializer for FurGame.
 */
public class FurGameServer implements DedicatedServerModInitializer {
    public static final String MOD_ID = "furgame";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static FurGameServer instance;
    private FurGameConfig config;
    private Path configPath;
    private MinecraftServer server;
    private FabricServerAdapter serverAdapter;

    private TerritoryBoundary boundary;
    private TeamManager teamManager;
    private BedManager bedManager;
    private BarrierVisualManager barrierManager;
    private GameManager gameManager;
    private RaceManager raceManager;
    private GameHudManager hudManager;
    private RecallManager recallManager;
    private GlyphManager glyphManager;
    private ShopManager shopManager;
    private CenterAltarManager altarManager;
    private TacticalItemManager tacticalManager;
    private LobbyGuiManager lobbyGuiManager;

    @Override
    public void onInitializeServer() {
        instance = this;
        LOGGER.info("Initializing FurGame Server Mod (Minecraft 1.21.1 / Java 21 / com.puffspark.furgame)...");

        // Load configuration
        Path configDir = FabricLoader.getInstance().getConfigDir();
        Path configFile = configDir.resolve("furgame.json");
        this.configPath = configFile;
        this.config = ConfigLoader.loadOrCreate(configFile);
        LOGGER.info("Loaded FurGame configuration from {}", configFile);

        // Initialize territory geometry
        double cx = 0.0;
        double cz = 0.0;
        double radius = 380.0;
        if (config != null && config.getWorldBorder() != null) {
            cx = config.getWorldBorder().getCenterX();
            cz = config.getWorldBorder().getCenterZ();
            radius = config.getWorldBorder().getRadius();
        }
        this.boundary = new TerritoryBoundary(cx, cz, radius);

        // Register commands during mod initialization
        GameCommands.register();

        // Register server lifecycle hooks
        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::onServerStopping);

        // Register combat protection (PvP, friendly-fire, and lobby protection)
        // Register combat protection (PvP, friendly-fire, and lobby protection)
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world instanceof ServerWorld sw && isWorldLobby(sw)) {
                return ActionResult.FAIL; // No combat permitted in lobby
            }
            if (gameManager == null) return ActionResult.PASS;
            if (entity instanceof ServerPlayerEntity victim && player instanceof ServerPlayerEntity attacker) {
                if (tacticalManager != null && attacker.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.INVISIBILITY)) {
                    tacticalManager.breakTacticalInvisibility(attacker, "§c⚔ Атака раскрыла вашу невидимость!");
                }
                if (!gameManager.canDamage(attacker.getUuid(), victim.getUuid())) {
                    return ActionResult.FAIL;
                }
                if (raceManager != null && raceManager.isDragonFlying(attacker.getUuid())) {
                    attacker.sendMessage(Text.literal("§c🐉 Вы не можете атаковать во время полёта!"), true);
                    return ActionResult.FAIL;
                }
                if (raceManager != null && raceManager.isTurtleShieldActive(attacker.getUuid())) {
                    attacker.sendMessage(Text.literal("§2🐢 Вы не можете атаковать под защитой панциря!"), true);
                    return ActionResult.FAIL;
                }
                // Snake venomous strike
                if (raceManager != null && raceManager.hasSnakeVenom(attacker.getUuid())) {
                    raceManager.consumeSnakeVenom(attacker.getUuid());
                    victim.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.POISON, 60, 0, false, true));
                    attacker.sendMessage(Text.literal("§a🐍 [Ядовитый Укус] Враг отравлен ядом!"), true);
                    victim.sendMessage(Text.literal("§c🐍 Вы отравлены ядовитым укусом змеи!"), true);
                }
                // Bee pollen mark extra damage
                if (raceManager != null && raceManager.checkBeeMark(attacker.getUuid(), victim.getUuid())) {
                    victim.damage(victim.getServerWorld().getDamageSources().playerAttack(attacker), 1.0f);
                    attacker.sendMessage(Text.literal("§6🐝 [Пыльца Роя] +1.0 доп. урона по цели!"), true);
                }
                // Fox Shadow Strike bonus damage (rebalanced +4.0 damage + Slowness I, no hard stun)
                if (raceManager != null && raceManager.hasFoxShadowStrike(attacker.getUuid())) {
                    raceManager.consumeFoxShadowStrike(attacker.getUuid());
                    victim.damage(victim.getServerWorld().getDamageSources().playerAttack(attacker), 4.0f);
                    victim.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOWNESS, 50, 0, false, true));
                    attacker.getServerWorld().spawnParticles(net.minecraft.particle.ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.0, victim.getZ(), 15, 0.4, 0.4, 0.4, 0.1);
                    attacker.playSound(SoundEvents.ENTITY_FOX_BITE, 1.4f, 1.0f);
                    attacker.sendMessage(Text.literal("§6🦊 [Удар Кицунэ] Крит из скрытности! (+4.0 урона и Замедление I)"), true);
                    victim.sendMessage(Text.literal("§c🦊 Удар из тени Лисы Кицунэ поразил вас (+4.0 урона)!"), true);
                }

                // Lynx First Strike (+2.0 damage from ambush if out of combat >3s)
                if (raceManager != null && raceManager.canLynxFirstStrike(attacker.getUuid())) {
                    victim.damage(victim.getServerWorld().getDamageSources().playerAttack(attacker), 2.0f);
                    attacker.getServerWorld().spawnParticles(net.minecraft.particle.ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.0, victim.getZ(), 12, 0.3, 0.3, 0.3, 0.08);
                    attacker.playSound(SoundEvents.ENTITY_CAT_HISS, 1.2f, 1.2f);
                    attacker.sendMessage(Text.literal("§6🐆 [Первый Удар] Внезапная атака из засады! (+2.0 урона)"), true);
                }

                // Discharge Cell kinetic impact
                if (tacticalManager != null && tacticalManager.hasDischargeCell(attacker.getUuid())) {
                    tacticalManager.consumeDischargeCell(attacker.getUuid());
                    victim.damage(victim.getServerWorld().getDamageSources().playerAttack(attacker), 2.0f);
                    net.minecraft.util.math.Vec3d diff = victim.getPos().subtract(attacker.getPos()).normalize();
                    victim.takeKnockback(1.4, -diff.x, -diff.z);
                    victim.velocityModified = true;
                    attacker.sendMessage(Text.literal("§6⚡ [Разрядный Накопитель] Кинетический разряд отбросил цель (+2.0 урона)!"), true);
                }

                // Raccoon passive combat: disorient
                if (raceManager != null && raceManager.getPlayerRace(attacker.getUuid()) == com.puffspark.furgame.race.FurryRace.RACCOON) {
                    if (raceManager.canRaccoonScramble(attacker.getUuid())) {
                        raceManager.recordRaccoonScramble(attacker.getUuid());
                        victim.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.NAUSEA, 50, 0, false, true));
                        victim.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.BLINDNESS, 40, 0, false, true));
                        attacker.sendMessage(Text.literal("§8🦝 [Ловкость лап] Вы дезориентировали противника!"), true);
                    }
                }

                // Record combat
                if (raceManager != null) {
                    raceManager.recordCombat(attacker.getUuid());
                    raceManager.recordCombat(victim.getUuid());
                }
                if (tacticalManager != null) {
                    tacticalManager.recordPlayerAttacked(victim.getUuid(), attacker.getUuid(), attacker.getPos());
                }
            }
            return ActionResult.PASS;
        });

        // Smart Lobby Damage Protection (complete immunity in lobby and waiting phase)
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayerEntity player) {
                if (isPlayerInLobby(player)) {
                    return false; // Complete damage immunity in lobby
                }
                if (gameManager != null && gameManager.getPhase() == GamePhase.WAITING) {
                    return false; // Complete damage immunity before game starts
                }
                // Cat race 9 Lives passive: prevent fatal damage, brief invulnerability + invis + speed
                if (raceManager != null && raceManager.getPlayerRace(player.getUuid()) == com.puffspark.furgame.race.FurryRace.CAT) {
                    if (player.getHealth() - amount <= 0.0f) {
                        if (raceManager.canTriggerCatNineLives(player.getUuid())) {
                            raceManager.triggerCatNineLives(player);
                            return false;
                        }
                    }
                }
                // Fox race dodge (guaranteed illusion dodge or 15% passive dodge)
                if (raceManager != null && raceManager.shouldFoxDodge(player.getUuid())) {
                    player.getServerWorld().spawnParticles(net.minecraft.particle.ParticleTypes.POOF, player.getX(), player.getY() + 0.8, player.getZ(), 15, 0.25, 0.25, 0.25, 0.05);
                    player.getServerWorld().spawnParticles(net.minecraft.particle.ParticleTypes.CRIT, player.getX(), player.getY() + 0.8, player.getZ(), 10, 0.3, 0.3, 0.3, 0.08);
                    player.playSound(SoundEvents.ENTITY_FOX_SNIFF, 1.3f, 1.4f);
                    player.playSound(SoundEvents.BLOCK_GLASS_BREAK, 1.1f, 1.6f);
                    player.sendMessage(Text.literal("§6🦊 [Иллюзия Кицунэ] Вы уклонились от атаки!"), true);
                    return false;
                }
                // Cat race fall damage immunity perk
                if (raceManager != null && raceManager.isFallDamageImmune(player.getUuid()) && source.isOf(net.minecraft.entity.damage.DamageTypes.FALL)) {
                    return false;
                }
                // Dragon race fire and lava immunity perk
                if (raceManager != null && raceManager.isFireImmune(player.getUuid())) {
                    if (source.isOf(net.minecraft.entity.damage.DamageTypes.IN_FIRE)
                            || source.isOf(net.minecraft.entity.damage.DamageTypes.ON_FIRE)
                            || source.isOf(net.minecraft.entity.damage.DamageTypes.LAVA)
                            || source.isOf(net.minecraft.entity.damage.DamageTypes.CAMPFIRE)
                            || source.isOf(net.minecraft.entity.damage.DamageTypes.HOT_FLOOR)) {
                        return false;
                    }
                }
                // Rabbit race 2x explosion damage vulnerability
                if (raceManager != null && raceManager.getPlayerRace(player.getUuid()) == com.puffspark.furgame.race.FurryRace.RABBIT) {
                    if (source.isOf(net.minecraft.entity.damage.DamageTypes.EXPLOSION)
                            || source.isOf(net.minecraft.entity.damage.DamageTypes.PLAYER_EXPLOSION)) {
                        player.damage(source, amount);
                    }
                }

                // Owl feather vortex arrow/projectile interception
                if (raceManager != null && raceManager.isOwlVortexActive(player.getUuid()) && source.getSource() instanceof PersistentProjectileEntity) {
                    player.getServerWorld().spawnParticles(net.minecraft.particle.ParticleTypes.CLOUD, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
                    player.playSound(SoundEvents.ENTITY_PHANTOM_FLAP, 1.2f, 1.4f);
                    player.sendMessage(Text.literal("§e🦉 [Круг Перьев] Стрела сбита вихрем перьев!"), true);
                    return false;
                }
                // Panda Guardian bond damage absorption
                if (raceManager != null) {
                    raceManager.handlePandaBondDamage(player, amount);
                }

                // 1. Cancel Recall channel on taking damage
                if (recallManager != null && recallManager.isChanneling(player.getUuid())) {
                    recallManager.cancelRecall(player.getUuid(), "Получен урон!");
                }

                // Interrupt Respite Crystal channel
                if (tacticalManager != null) {
                    tacticalManager.interruptRespiteChannel(player.getUuid());
                    tacticalManager.triggerSecondWindSpark(player);
                }

                // 2. Thorn Ward damage reflection check (reflects 80% thorns to attacker)
                if (source.getAttacker() instanceof net.minecraft.entity.LivingEntity attacker && tacticalManager != null) {
                    tacticalManager.checkAndReflectParryDamage(player, attacker, amount);
                }

                // 3. Arrow hitting an invisible target dispels positive buffs, and Decay Arrow anti-healing
                if (source.getSource() instanceof PersistentProjectileEntity arrow && tacticalManager != null && player instanceof ServerPlayerEntity victim) {
                    if (victim.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.INVISIBILITY)) {
                        tacticalManager.dispelPositiveBuffs(victim);
                    }
                    if (tacticalManager.isDecayArrow(arrow)) {
                        tacticalManager.applyDecayEffect(victim, (ServerPlayerEntity) arrow.getOwner());
                    }
                }

                // 4. Record combat damage for MVP and match statistics
                if (source.getAttacker() instanceof ServerPlayerEntity attacker && gameManager != null && gameManager.getStatsManager() != null) {
                    if (gameManager.getPhase() == GamePhase.PREPARATION || gameManager.getPhase() == GamePhase.WAR) {
                        gameManager.getStatsManager().recordDamage(attacker.getUuid(), attacker.getName().getString(), amount);
                    }
                }
            }
            return true;
        });

        // 1. Elimination & Death Hook (Triggers instant elimination banner, wither sounds, and victory check on final kill)
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayerEntity player && gameManager != null) {
                UUID killerId = null;
                if (damageSource != null && damageSource.getAttacker() instanceof ServerPlayerEntity attacker) {
                    killerId = attacker.getUuid();
                }
                if (tacticalManager != null) {
                    tacticalManager.checkPhoenixTotemOnDeath(player.getUuid(), player.getPos());
                }
                gameManager.handlePlayerDeath(player.getUuid(), killerId);
            }
        });

        // 2. Base Shopkeeper NPC Interaction (Opens 54-slot custom Chest GUI)
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClient() || !(player instanceof ServerPlayerEntity spe)) {
                return ActionResult.PASS;
            }
            if (entity instanceof VillagerEntity villager) {
                if (villager.getCommandTags().contains("furgame_shopkeeper")
                        || (villager.getCustomName() != null && villager.getCustomName().getString().contains("Оружейник"))) {
                    if (shopManager != null) {
                        shopManager.openShop(spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }
            return ActionResult.PASS;
        });

        // Active Ability & Tactical Item Triggers
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClient() || !(player instanceof ServerPlayerEntity spe)) {
                return TypedActionResult.pass(player.getStackInHand(hand));
            }
            ItemStack held = player.getStackInHand(hand);

            // Break tactical invisibility when using any item (except activating smoke canister itself)
            if (tacticalManager != null && spe.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.INVISIBILITY)) {
                if (!held.getName().getString().contains("Дымовая")) {
                    tacticalManager.breakTacticalInvisibility(spe, "§c👁 Использование предмета раскрыло вашу невидимость!");
                }
            }

            // Turtle shield check: blocks item use while active
            if (raceManager != null && raceManager.isTurtleShieldActive(spe.getUuid())) {
                spe.sendMessage(Text.literal("§2🐢 Вы не можете использовать предметы под защитой панциря!"), true);
                return TypedActionResult.fail(held);
            }

            // Silence check: blocks tactical items and race abilities
            if (tacticalManager != null && tacticalManager.isPlayerSilenced(spe.getUuid())) {
                if (TacticalItemManager.isTacticalItem(held)) {
                    spe.sendMessage(Text.literal("§c🔇 Вы находитесь под действием Безмолвия (Silence)! Тактические предметы заблокированы!"), true);
                    return TypedActionResult.fail(held);
                }
                if (RaceArtifactManager.isRaceArtifact(held)) {
                    spe.sendMessage(Text.literal("§c🔇 Вы находитесь под действием Безмолвия (Silence)! Способности заблокированы!"), true);
                    return TypedActionResult.fail(held);
                }
            }

            // 0. Lobby Items: Race Selector, Team Selector, Match Info Book
            if (LobbyGuiManager.isLobbyItem(held)) {
                if (lobbyGuiManager != null) {
                    if (held.getItem() == Items.NETHER_STAR) {
                        lobbyGuiManager.openRaceSelector(spe);
                        return TypedActionResult.success(held);
                    } else if (held.getItem() == Items.COMPASS) {
                        lobbyGuiManager.openTeamSelector(spe);
                        return TypedActionResult.success(held);
                    } else if (held.getItem() == Items.BOOK) {
                        lobbyGuiManager.showMatchGuide(spe);
                        return TypedActionResult.success(held);
                    }
                }
            }

            // 1. Race Artifact Right-Click
            boolean racesOn = config == null || config.isRacesEnabled();
            if (racesOn && RaceArtifactManager.isRaceArtifact(held)) {
                if (raceManager != null && gameManager != null
                        && (gameManager.getPhase() == GamePhase.PREPARATION || gameManager.getPhase() == GamePhase.WAR)) {
                    if (raceManager.tryActivateAbility(spe)) {
                        return TypedActionResult.success(held);
                    }
                }
            }

            // 2. Recall Scroll Right-Click
            if ((held.getItem() == Items.RECOVERY_COMPASS || held.getItem() == Items.MAP || held.getItem() == Items.PAPER)
                    && (held.getName().getString().contains("Возвращения") || held.getName().getString().contains("Recall"))) {
                var team = teamManager != null ? teamManager.getPlayerTeam(spe.getUuid()) : null;
                if (team == null) {
                    spe.sendMessage(Text.literal("§c⚠ Вы должны быть в команде для использования Свитка Возвращения!"), true);
                    return TypedActionResult.fail(held);
                }
                if (recallManager != null && recallManager.startRecall(spe)) {
                    return TypedActionResult.success(held);
                }
                return TypedActionResult.fail(held);
            }

            // 4. Glyph Core Right-Click
            if (held.getItem() == Items.NETHER_STAR && held.getName().getString().contains("Глиф")) {
                var team = teamManager != null ? teamManager.getPlayerTeam(spe.getUuid()) : null;
                if (team == null) {
                    spe.sendMessage(Text.literal("§c⚠ Вы должны состоять в команде, чтобы активировать Глиф Укрепления!"), true);
                    return TypedActionResult.fail(held);
                }
                if (glyphManager != null) {
                    if (glyphManager.activateGlyph(team.getId(), spe.getUuid())) {
                        held.decrement(1);
                        return TypedActionResult.success(held);
                    }
                }
                return TypedActionResult.fail(held);
            }

            // 5. Frost Bomb Thrown
            if (held.getItem() == Items.SNOWBALL && (held.getName().getString().contains("Ледяная") || held.getName().getString().contains("Frost"))) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.SNOWBALL)) {
                    spe.sendMessage(Text.literal("§c⏳ Ледяная бомба перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.SNOWBALL, 160); // 8s
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_SNOWBALL_THROW, SoundCategory.PLAYERS,
                        0.5F, 0.4F / (world.getRandom().nextFloat() * 0.4F + 0.8F));
                SnowballEntity snowball = new SnowballEntity(world, spe);
                snowball.setItem(held);
                snowball.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.5f, 1.0f);
                world.spawnEntity(snowball);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(snowball, TacticalItemManager.ThrownType.FROST_BOMB, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 6. Flashbang Thrown (SnowballEntity with Egg item model to prevent chicken spawns)
            if (held.getItem() == Items.EGG && (held.getName().getString().contains("Светошумовая") || held.getName().getString().contains("Flashbang"))) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.EGG)) {
                    spe.sendMessage(Text.literal("§c⏳ Светошумовая граната перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.EGG, 200); // 10s
                SnowballEntity egg = new SnowballEntity(world, spe);
                egg.setItem(new ItemStack(Items.EGG));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_EGG_THROW, SoundCategory.PLAYERS,
                        0.5F, 0.4F / (world.getRandom().nextFloat() * 0.4F + 0.8F));
                egg.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.5f, 1.0f);
                world.spawnEntity(egg);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(egg, TacticalItemManager.ThrownType.FLASHBANG, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 7. Vortex Grenade Thrown (spawn Snowball with pearl texture to prevent player teleport)
            if (held.getItem() == Items.ENDER_PEARL && (held.getName().getString().contains("Вортекс") || held.getName().getString().contains("Vortex"))) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.ENDER_PEARL)) {
                    spe.sendMessage(Text.literal("§c⏳ Вортекс-граната перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.ENDER_PEARL, 400); // 20s
                SnowballEntity vortex = new SnowballEntity(world, spe);
                vortex.setItem(new ItemStack(Items.ENDER_PEARL));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_ENDER_PEARL_THROW, SoundCategory.PLAYERS,
                        0.5F, 0.4F / (world.getRandom().nextFloat() * 0.4F + 0.8F));
                vortex.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.5f, 1.0f);
                world.spawnEntity(vortex);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(vortex, TacticalItemManager.ThrownType.VORTEX_GRENADE, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 8. Grappling Hook
            if (held.getItem() == Items.FISHING_ROD && held.getName().getString().contains("Крюк")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.FISHING_ROD)) {
                    spe.sendMessage(Text.literal("§c⏳ Крюк-кошка перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.tryGrapple(spe, held)) {
                    spe.getItemCooldownManager().set(Items.FISHING_ROD, 80); // 4s CD
                    return TypedActionResult.success(held);
                }
            }

            // 9. Parry / Thorn Ward Right-Click
            if (held.getItem() == Items.AMETHYST_SHARD && held.getName().getString().contains("Оберег")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.AMETHYST_SHARD)) {
                    spe.sendMessage(Text.literal("§c⏳ Оберег перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.activateParryWard(spe)) {
                    spe.getItemCooldownManager().set(Items.AMETHYST_SHARD, 500); // 25s CD
                    return TypedActionResult.success(held);
                }
            }

            // 10. Smoke Canister Right-Click
            if (held.getItem() == Items.FIREWORK_STAR && held.getName().getString().contains("Дымовая")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.FIREWORK_STAR)) {
                    spe.sendMessage(Text.literal("§c⏳ Дымовая шашка перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null) {
                    tacticalManager.handleSmokeCanisterImpact(spe.getServerWorld(), spe.getX(), spe.getY(), spe.getZ(), spe);
                    spe.getItemCooldownManager().set(Items.FIREWORK_STAR, 600); // 30s CD
                    held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 10.5 Dust of Appearance (Дасты)
            if (held.getItem() == Items.GLOWSTONE_DUST && held.getName().getString().contains("Пыль")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.GLOWSTONE_DUST)) {
                    spe.sendMessage(Text.literal("§c⏳ Дасты перезаряжаются!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null) {
                    tacticalManager.useDust(spe);
                    spe.getItemCooldownManager().set(Items.GLOWSTONE_DUST, 400); // 20s CD
                    held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 12. Fire Flask (Molotov) Thrown
            if (held.getItem() == Items.SPLASH_POTION && (held.getName().getString().contains("Огнесмесь") || held.getName().getString().contains("Молотов"))) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.SPLASH_POTION)) {
                    spe.sendMessage(Text.literal("§c⏳ Огнесмесь перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.SPLASH_POTION, 240); // 12s CD
                SnowballEntity fireFlask = new SnowballEntity(world, spe);
                fireFlask.setItem(new ItemStack(Items.SPLASH_POTION));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_SPLASH_POTION_THROW, SoundCategory.PLAYERS, 0.5F, 0.8F);
                fireFlask.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.4f, 1.0f);
                world.spawnEntity(fireFlask);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(fireFlask, TacticalItemManager.ThrownType.FIRE_FLASK, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 13. Wind Dome
            if (held.getItem() == Items.BREEZE_ROD && held.getName().getString().contains("Купол")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.BREEZE_ROD)) {
                    spe.sendMessage(Text.literal("§c⏳ Купол ветров перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.activateWindDome(spe)) {
                    spe.getItemCooldownManager().set(Items.BREEZE_ROD, 500); // 25s CD
                    if (!spe.isCreative()) held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 14. Seismic Slam
            if (held.getItem() == Items.MACE && held.getName().getString().contains("Сейсмический")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.MACE)) {
                    spe.sendMessage(Text.literal("§c⏳ Сейсмический молот перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.trySeismicSlam(spe, held)) {
                    spe.getItemCooldownManager().set(Items.MACE, 400); // 20s CD
                    return TypedActionResult.success(held);
                }
            }

            // 14.5 Thunder Maul
            if (held.getItem() == Items.GOLDEN_AXE && held.getName().getString().contains("Громовой")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.GOLDEN_AXE)) {
                    spe.sendMessage(Text.literal("§c⏳ Громовой молот перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.tryThunderMaul(spe)) {
                    spe.getItemCooldownManager().set(Items.GOLDEN_AXE, 500); // 25s CD
                    return TypedActionResult.success(held);
                }
            }

            // 14.6 Phoenix Wing
            if (held.getItem() == Items.FEATHER && held.getName().getString().contains("Глайдер")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.FEATHER)) {
                    spe.sendMessage(Text.literal("§c⏳ Глайдер феникса перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.usePhoenixWing(spe)) {
                    spe.getItemCooldownManager().set(Items.FEATHER, 300); // 15s CD
                    if (!spe.isCreative()) held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 14.7 Shadow Step
            if (held.getItem() == Items.ECHO_SHARD && held.getName().getString().contains("Теневой")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.ECHO_SHARD)) {
                    spe.sendMessage(Text.literal("§c⏳ Теневой шаг перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useShadowStep(spe)) {
                    spe.getItemCooldownManager().set(Items.ECHO_SHARD, 240); // 12s CD
                    return TypedActionResult.success(held);
                }
            }

            // 14.8 EMP Grenade
            if (held.getItem() == Items.PRISMARINE_CRYSTALS && held.getName().getString().contains("ЭМИ")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.PRISMARINE_CRYSTALS)) {
                    spe.sendMessage(Text.literal("§c⏳ ЭМИ-граната перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.PRISMARINE_CRYSTALS, 300); // 15s CD
                SnowballEntity emp = new SnowballEntity(world, spe);
                emp.setItem(new ItemStack(Items.PRISMARINE_CRYSTALS));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_SNOWBALL_THROW, SoundCategory.PLAYERS, 0.5F, 1.2F);
                emp.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.4f, 1.0f);
                world.spawnEntity(emp);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(emp, TacticalItemManager.ThrownType.EMP_GRENADE, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 14.9 Holo Decoy
            if (held.getItem() == Items.PHANTOM_MEMBRANE && held.getName().getString().contains("Приманка")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.PHANTOM_MEMBRANE)) {
                    spe.sendMessage(Text.literal("§c⏳ Приманка перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null) {
                    tacticalManager.useHoloDecoy(spe);
                    spe.getItemCooldownManager().set(Items.PHANTOM_MEMBRANE, 400); // 20s CD
                    if (!spe.isCreative()) held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 14.10 Healing Totem
            if (held.getItem() == Items.TOTEM_OF_UNDYING && held.getName().getString().contains("Тотем")) {
                if (tacticalManager != null) {
                    tacticalManager.deployHealingTotem(spe.getServerWorld(), spe.getBlockPos(), spe);
                    if (!spe.isCreative()) held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 14.11 Swap Translocator
            if (held.getItem() == Items.HEART_OF_THE_SEA && held.getName().getString().contains("Обменник")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.HEART_OF_THE_SEA)) {
                    spe.sendMessage(Text.literal("§c⏳ Фазовый обменник перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.HEART_OF_THE_SEA, 400); // 20s CD
                SnowballEntity trans = new SnowballEntity(world, spe);
                trans.setItem(new ItemStack(Items.HEART_OF_THE_SEA));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_ENDER_PEARL_THROW, SoundCategory.PLAYERS, 0.7F, 1.2F);
                trans.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.5f, 1.0f);
                world.spawnEntity(trans);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(trans, TacticalItemManager.ThrownType.SWAP_TRANSLOCATOR, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 15. Phase Anchor & Quantum Detonator
            if (held.getName().getString().contains("Маяк") || held.getName().getString().contains("Детонатор")) {
                if (tacticalManager != null) {
                    tacticalManager.usePhaseAnchor(spe, held);
                    return TypedActionResult.success(held);
                }
            }

            // 16. Meat Hook
            if (held.getItem() == Items.CHAIN && held.getName().getString().contains("Крюк")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.CHAIN)) {
                    spe.sendMessage(Text.literal("§c⏳ Крюк Мясника перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.CHAIN, 300); // 15s CD
                SnowballEntity hook = new SnowballEntity(world, spe);
                hook.setItem(new ItemStack(Items.CHAIN));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 0.7F, 1.2F);
                hook.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.6f, 1.0f);
                world.spawnEntity(hook);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(hook, TacticalItemManager.ThrownType.MEAT_HOOK, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 17. Ricochet Glaive
            if (held.getItem() == Items.IRON_NUGGET && held.getName().getString().contains("Чакра")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.IRON_NUGGET)) {
                    spe.sendMessage(Text.literal("§c⏳ Рикошетная чакра перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.IRON_NUGGET, 240); // 12s CD
                SnowballEntity glaive = new SnowballEntity(world, spe);
                glaive.setItem(new ItemStack(Items.IRON_NUGGET));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ITEM_TRIDENT_THROW, SoundCategory.PLAYERS, 0.6F, 1.5F);
                glaive.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.5f, 1.0f);
                world.spawnEntity(glaive);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(glaive, TacticalItemManager.ThrownType.RICOCHET_GLAIVE, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 18. Oil Flask
            if (held.getItem() == Items.SPLASH_POTION && held.getName().getString().contains("Смолой")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.SPLASH_POTION)) {
                    spe.sendMessage(Text.literal("§c⏳ Склянка со смолой перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.SPLASH_POTION, 200); // 10s CD
                SnowballEntity oil = new SnowballEntity(world, spe);
                oil.setItem(new ItemStack(Items.SPLASH_POTION));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_SPLASH_POTION_THROW, SoundCategory.PLAYERS, 0.5F, 0.7F);
                oil.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.4f, 1.0f);
                world.spawnEntity(oil);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(oil, TacticalItemManager.ThrownType.OIL_FLASK, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 19. Force Repulsor
            if (held.getItem() == Items.BREEZE_ROD && held.getName().getString().contains("Репульсор")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.BREEZE_ROD)) {
                    spe.sendMessage(Text.literal("§c⏳ Кинетический репульсор перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useForceRepulsor(spe)) {
                    spe.getItemCooldownManager().set(Items.BREEZE_ROD, 320); // 16s CD
                    return TypedActionResult.success(held);
                }
            }

            // 20. Silence Orb
            if (held.getItem() == Items.ECHO_SHARD && held.getName().getString().contains("Безмолвия")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.ECHO_SHARD)) {
                    spe.sendMessage(Text.literal("§c⏳ Сфера безмолвия перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.ECHO_SHARD, 500); // 25s CD
                SnowballEntity orb = new SnowballEntity(world, spe);
                orb.setItem(new ItemStack(Items.ECHO_SHARD));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_ENDER_PEARL_THROW, SoundCategory.PLAYERS, 0.6F, 0.8F);
                orb.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.3f, 1.0f);
                world.spawnEntity(orb);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(orb, TacticalItemManager.ThrownType.SILENCE_ORB, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 21. Zipline Cable
            if (held.getItem() == Items.LEAD && held.getName().getString().contains("Зиплайн")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.LEAD)) {
                    spe.sendMessage(Text.literal("§c⏳ Зиплайн-пушка перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useZiplineCable(spe)) {
                    spe.getItemCooldownManager().set(Items.LEAD, 160); // 8s CD
                    return TypedActionResult.success(held);
                }
            }

            // 22. Orbital Strike
            if (held.getItem() == Items.REDSTONE_TORCH && held.getName().getString().contains("Орбитальный")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.REDSTONE_TORCH)) {
                    spe.sendMessage(Text.literal("§c⏳ Орбитальный удар перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                spe.getItemCooldownManager().set(Items.REDSTONE_TORCH, 400); // 20s CD
                SnowballEntity flare = new SnowballEntity(world, spe);
                flare.setItem(new ItemStack(Items.REDSTONE_TORCH));
                if (!spe.isCreative()) held.decrement(1);
                world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_FIREWORK_ROCKET_SHOOT, SoundCategory.PLAYERS, 0.6F, 1.2F);
                flare.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.4f, 1.0f);
                world.spawnEntity(flare);
                if (tacticalManager != null) {
                    tacticalManager.trackThrown(flare, TacticalItemManager.ThrownType.ORBITAL_STRIKE_FLARE, spe.getUuid());
                }
                return TypedActionResult.success(held);
            }

            // 23. Bloodlust Flask
            if (held.getItem() == Items.POTION && held.getName().getString().contains("Берсерка")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.POTION)) {
                    spe.sendMessage(Text.literal("§c⏳ Эликсир берсерка перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useBloodlustFlask(spe)) {
                    spe.getItemCooldownManager().set(Items.POTION, 600); // 30s CD
                    if (!spe.isCreative()) held.decrement(1);
                    return TypedActionResult.success(held);
                }
            }

            // 32 New Tactical Items [BETA] Right-Click
            if (held.getItem() == Items.WHEAT_SEEDS && held.getName().getString().contains("Возвращения")) {
                if (tacticalManager != null && tacticalManager.useReturnSeed(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.GLOW_BERRIES && held.getName().getString().contains("Светлячок")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.GLOW_BERRIES)) {
                    spe.sendMessage(Text.literal("§c⏳ Светлячок перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useScoutFirefly(spe, held)) {
                    spe.getItemCooldownManager().set(Items.GLOW_BERRIES, 160);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.AMETHYST_SHARD && held.getName().getString().contains("Передышки")) {
                if (tacticalManager != null && tacticalManager.useRespiteCrystal(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.LEATHER && held.getName().getString().contains("Заплатка")) {
                if (tacticalManager != null && tacticalManager.useRunicPatch(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.BROWN_MUSHROOM && held.getName().getString().contains("Бодрости")) {
                if (tacticalManager != null && tacticalManager.useVigorShroom(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.COMPASS && held.getName().getString().contains("Следа")) {
                if (tacticalManager != null && tacticalManager.useTrailCompass(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.FLINT && held.getName().getString().contains("Якоря")) {
                if (tacticalManager != null && tacticalManager.useAnchorStone(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.FERMENTED_SPIDER_EYE && held.getName().getString().contains("Сапёр")) {
                if (tacticalManager != null && tacticalManager.useSapperBeetle(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.CLOCK && held.getName().getString().contains("Темпа")) {
                if (tacticalManager != null && tacticalManager.useTempoHourglass(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.GLASS && held.getName().getString().contains("Отвода")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.GLASS)) {
                    spe.sendMessage(Text.literal("§c⏳ Зеркало отвода перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useDiversionMirror(spe, held)) {
                    spe.getItemCooldownManager().set(Items.GLASS, 400);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.FIREWORK_STAR && held.getName().getString().contains("Второго Дыхания")) {
                if (tacticalManager != null && tacticalManager.useSecondWindSpark(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.MUSIC_DISC_13 && held.getName().getString().contains("Магнитный")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.MUSIC_DISC_13)) {
                    spe.sendMessage(Text.literal("§c⏳ Магнитный диск перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useMagneticDisk(spe, held)) {
                    spe.getItemCooldownManager().set(Items.MUSIC_DISC_13, 300);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.POTION && held.getName().getString().contains("Шага")) {
                if (tacticalManager != null && tacticalManager.useLightStepElixir(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.SOUL_LANTERN && held.getName().getString().contains("Фонарь")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.SOUL_LANTERN)) {
                    spe.sendMessage(Text.literal("§c⏳ Фазовый фонарь перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.usePhaseLantern(spe, held)) {
                    spe.getItemCooldownManager().set(Items.SOUL_LANTERN, 500);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.COPPER_INGOT && held.getName().getString().contains("Разрядный")) {
                if (tacticalManager != null && tacticalManager.useDischargeCell(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.POPPY && held.getName().getString().contains("Шанса")) {
                if (tacticalManager != null && tacticalManager.useLastChanceFlower(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.ENDER_EYE && held.getName().getString().contains("Курьер")) {
                if (tacticalManager != null && tacticalManager.useCourierDrone(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.QUARTZ && held.getName().getString().contains("Устойчивости")) {
                if (tacticalManager != null && tacticalManager.useStabilityCrystal(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.MELON_SEEDS && held.getName().getString().contains("Маскировки")) {
                if (tacticalManager != null && tacticalManager.useCamouflagingSeed(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.CLOCK && held.getName().getString().contains("Хронометр")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.CLOCK)) {
                    spe.sendMessage(Text.literal("§c⏳ Хронометр охотника перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useHunterChronometer(spe, held)) {
                    spe.getItemCooldownManager().set(Items.CLOCK, 500);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.HEART_OF_THE_SEA && held.getName().getString().contains("Сердце")) {
                if (tacticalManager != null && tacticalManager.useSquadHeart(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.NAME_TAG && held.getName().getString().contains("Отката")) {
                if (tacticalManager != null && tacticalManager.useRewindSigil(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.CARVED_PUMPKIN && held.getName().getString().contains("Наблюдателя")) {
                if (spe.getItemCooldownManager().isCoolingDown(Items.CARVED_PUMPKIN)) {
                    spe.sendMessage(Text.literal("§c⏳ Маска наблюдателя перезаряжается!"), true);
                    return TypedActionResult.fail(held);
                }
                if (tacticalManager != null && tacticalManager.useObserverMask(spe, held)) {
                    spe.getItemCooldownManager().set(Items.CARVED_PUMPKIN, 400);
                    return TypedActionResult.success(held);
                }
            }
            if (held.getItem() == Items.NETHERITE_INGOT && held.getName().getString().contains("Портал")) {
                if (tacticalManager != null && tacticalManager.usePortablePortal(spe, held)) return TypedActionResult.success(held);
            }
            if (held.getItem() == Items.TOTEM_OF_UNDYING && held.getName().getString().contains("Рубежа")) {
                if (tacticalManager != null && tacticalManager.useLastStandWard(spe, held)) return TypedActionResult.success(held);
            }

            return TypedActionResult.pass(player.getStackInHand(hand));
        });

        // Brewing, Nether interaction restrictions & Sneak + Right Click on blocks
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClient()) return ActionResult.PASS;

            BlockPos bpos = hitResult.getBlockPos();
            BlockState bstate = world.getBlockState(bpos);
            ItemStack held = player.getStackInHand(hand);

            // Break tactical invisibility ONLY when placing blocks or interacting with active block entities / containers
            if (player instanceof ServerPlayerEntity spe && tacticalManager != null && spe.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.INVISIBILITY)) {
                if (held.getItem() instanceof net.minecraft.item.BlockItem
                        || bstate.getBlock() instanceof net.minecraft.block.BlockWithEntity
                        || bstate.getBlock() instanceof net.minecraft.block.DoorBlock
                        || bstate.getBlock() instanceof net.minecraft.block.TrapdoorBlock
                        || bstate.getBlock() instanceof net.minecraft.block.ButtonBlock
                        || bstate.getBlock() instanceof net.minecraft.block.LeverBlock) {
                    tacticalManager.breakTacticalInvisibility(spe, "§c👁 Действие с блоком раскрыло вашу невидимость!");
                }
            }

            if (player instanceof ServerPlayerEntity spe && raceManager != null) {
                if (raceManager.isDragonFlying(spe.getUuid())) {
                    spe.sendMessage(Text.literal("§c🐉 Вы не можете взаимодействовать с блоками во время полёта!"), true);
                    return ActionResult.FAIL;
                }
                if (raceManager.isTurtleShieldActive(spe.getUuid())) {
                    spe.sendMessage(Text.literal("§2🐢 Вы не можете взаимодействовать с блоками под защитой панциря!"), true);
                    return ActionResult.FAIL;
                }
            }

            // Silence check for tactical items and race abilities on block interaction
            if (player instanceof ServerPlayerEntity spe && tacticalManager != null && tacticalManager.isPlayerSilenced(spe.getUuid())) {
                if (TacticalItemManager.isTacticalItem(held)) {
                    spe.sendMessage(Text.literal("§c🔇 Вы находитесь под действием Безмолвия (Silence)! Тактические предметы заблокированы!"), true);
                    return ActionResult.FAIL;
                }
                if (RaceArtifactManager.isRaceArtifact(held)) {
                    spe.sendMessage(Text.literal("§c🔇 Вы находитесь под действием Безмолвия (Silence)! Способности заблокированы!"), true);
                    return ActionResult.FAIL;
                }
            }

            // Active Ability Trigger: Right Click on block while holding Race Artifact
            boolean racesOn = config == null || config.isRacesEnabled();
            if (racesOn && RaceArtifactManager.isRaceArtifact(player.getStackInHand(hand))) {
                if (player instanceof ServerPlayerEntity spe && raceManager != null && gameManager != null) {
                    if (gameManager.getPhase() == GamePhase.PREPARATION || gameManager.getPhase() == GamePhase.WAR) {
                        if (raceManager.tryActivateAbility(spe)) {
                            return ActionResult.SUCCESS;
                        }
                    }
                }
            }

            // Intercept block clicks for Lobby Items
            if (LobbyGuiManager.isLobbyItem(held)) {
                if (player instanceof ServerPlayerEntity spe && lobbyGuiManager != null) {
                    if (held.getItem() == Items.NETHER_STAR) {
                        lobbyGuiManager.openRaceSelector(spe);
                        return ActionResult.SUCCESS;
                    } else if (held.getItem() == Items.COMPASS) {
                        lobbyGuiManager.openTeamSelector(spe);
                        return ActionResult.SUCCESS;
                    } else if (held.getItem() == Items.BOOK) {
                        lobbyGuiManager.showMatchGuide(spe);
                        return ActionResult.SUCCESS;
                    }
                }
            }

            // Intercept block clicks for Recall, Glyph, Phase Anchor, and Detonator
            if ((held.getItem() == Items.RECOVERY_COMPASS || held.getItem() == Items.MAP || held.getItem() == Items.PAPER)
                    && (held.getName().getString().contains("Возвращения") || held.getName().getString().contains("Recall"))) {
                if (player instanceof ServerPlayerEntity spe && recallManager != null) {
                    recallManager.startRecall(spe);
                    return ActionResult.SUCCESS;
                }
            }
            if (held.getItem() == Items.NETHER_STAR && held.getName().getString().contains("Глиф")) {
                if (player instanceof ServerPlayerEntity spe && glyphManager != null && teamManager != null) {
                    var team = teamManager.getPlayerTeam(spe.getUuid());
                    if (team != null) {
                        glyphManager.activateGlyph(team.getId(), spe.getUuid());
                        return ActionResult.SUCCESS;
                    }
                }
            }
            if (held.getName().getString().contains("Маяк") || held.getName().getString().contains("Детонатор")) {
                if (tacticalManager != null && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.usePhaseAnchor(spe, held);
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: C4 Breach Charge
            if (held.getItem() == Items.TNT && held.getName().getString().contains("C4")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable() || targetState.isLiquid()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployC4(sw, placePos, spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Landmine (Pressure plate / Carpet)
            if ((held.getItem() == Items.HEAVY_WEIGHTED_PRESSURE_PLATE || held.getItem() == Items.MOSS_CARPET || held.getItem() == Items.GRAY_CARPET)
                    && held.getName().getString().contains("Мина")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployLandmine(sw, placePos, spe);
                        spe.sendMessage(Text.literal("§8💣 Скрытая противопехотная мина установлена и взведена!"), true);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Alarm Trap (Bell)
            if (held.getItem() == Items.BELL && held.getName().getString().contains("Сигнализация")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployAlarmTrap(sw, placePos, spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Web Snare (Cobweb)
            if (held.getItem() == Items.COBWEB && held.getName().getString().contains("Растяжка")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployWebSnare(sw, placePos, spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Thorn Trap (Heavy Pressure Plate)
            if (held.getItem() == Items.HEAVY_WEIGHTED_PRESSURE_PLATE && held.getName().getString().contains("Капкан")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployThornTrap(sw, placePos, spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Launch Pad (Slime Block)
            if (held.getItem() == Items.SLIME_BLOCK && held.getName().getString().contains("Батут")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                BlockState targetState = world.getBlockState(placePos);
                if (targetState.isAir() || targetState.isReplaceable()) {
                    if (!player.isCreative()) held.decrement(1);
                    if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                        tacticalManager.deployLaunchPad(sw, placePos, spe);
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical Item Placement: Healing Totem
            if (held.getItem() == Items.TOTEM_OF_UNDYING && held.getName().getString().contains("Тотем")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployHealingTotem(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }

            // 32 New Items Placement
            if (held.getItem() == Items.BRICK && held.getName().getString().contains("Баррикада")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployPocketBarricade(sw, placePos, hitResult.getSide(), spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.BELL && held.getName().getString().contains("Колокол")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployWarningBell(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.SWEET_BERRIES && held.getName().getString().contains("Шипов")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployThornSeed(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.SHIELD && held.getName().getString().contains("Барьер")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployPortableBarrier(sw, placePos, hitResult.getSide(), spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.SNIFFER_EGG && held.getName().getString().contains("Феникса")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployPhoenixEgg(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.OAK_SAPLING && held.getName().getString().contains("Убежища")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployShelterTree(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }
            if (held.getItem() == Items.BEACON && held.getName().getString().contains("Маяк")) {
                BlockPos placePos = bpos.offset(hitResult.getSide());
                if (!player.isCreative()) held.decrement(1);
                if (tacticalManager != null && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity spe) {
                    tacticalManager.deployRecallBeacon(sw, placePos, spe);
                }
                return ActionResult.SUCCESS;
            }

            // Interacting with Recall Beacon in world
            if (bstate.isOf(Blocks.BEACON) && tacticalManager != null && tacticalManager.isRecallBeacon(bpos)) {
                if (player instanceof ServerPlayerEntity spe && recallManager != null) {
                    recallManager.startRecall(spe);
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical: Meat Hook right-clicked on block
            if (held.getItem() == Items.CHAIN && held.getName().getString().contains("Крюк")) {
                if (player instanceof ServerPlayerEntity spe) {
                    if (spe.getItemCooldownManager().isCoolingDown(Items.CHAIN)) {
                        spe.sendMessage(Text.literal("§c⏳ Крюк Мясника перезаряжается!"), true);
                        return ActionResult.FAIL;
                    }
                    spe.getItemCooldownManager().set(Items.CHAIN, 300); // 15s CD
                    SnowballEntity hook = new SnowballEntity(world, spe);
                    hook.setItem(new ItemStack(Items.CHAIN));
                    if (!spe.isCreative()) held.decrement(1);
                    world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                            SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 0.7F, 1.2F);
                    hook.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.6f, 1.0f);
                    world.spawnEntity(hook);
                    if (tacticalManager != null) {
                        tacticalManager.trackThrown(hook, TacticalItemManager.ThrownType.MEAT_HOOK, spe.getUuid());
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical: Orbital Strike right-clicked on block
            if (held.getItem() == Items.REDSTONE_TORCH && held.getName().getString().contains("Орбитальный")) {
                if (player instanceof ServerPlayerEntity spe) {
                    if (spe.getItemCooldownManager().isCoolingDown(Items.REDSTONE_TORCH)) {
                        spe.sendMessage(Text.literal("§c⏳ Орбитальный удар перезаряжается!"), true);
                        return ActionResult.FAIL;
                    }
                    spe.getItemCooldownManager().set(Items.REDSTONE_TORCH, 400); // 20s CD
                    SnowballEntity flare = new SnowballEntity(world, spe);
                    flare.setItem(new ItemStack(Items.REDSTONE_TORCH));
                    if (!spe.isCreative()) held.decrement(1);
                    world.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                            SoundEvents.ENTITY_FIREWORK_ROCKET_SHOOT, SoundCategory.PLAYERS, 0.6F, 1.2F);
                    flare.setVelocity(spe, spe.getPitch(), spe.getYaw(), 0.0f, 1.4f, 1.0f);
                    world.spawnEntity(flare);
                    if (tacticalManager != null) {
                        tacticalManager.trackThrown(flare, TacticalItemManager.ThrownType.ORBITAL_STRIKE_FLARE, spe.getUuid());
                    }
                    return ActionResult.SUCCESS;
                }
            }

            // Tactical: Zipline Cable right-clicked on block
            if (held.getItem() == Items.LEAD && held.getName().getString().contains("Зиплайн")) {
                if (player instanceof ServerPlayerEntity spe) {
                    if (spe.getItemCooldownManager().isCoolingDown(Items.LEAD)) {
                        spe.sendMessage(Text.literal("§c⏳ Зиплайн-пушка перезаряжается!"), true);
                        return ActionResult.FAIL;
                    }
                    if (tacticalManager != null && tacticalManager.useZiplineCable(spe)) {
                        spe.getItemCooldownManager().set(Items.LEAD, 160); // 8s CD
                        return ActionResult.SUCCESS;
                    }
                    return ActionResult.FAIL;
                }
            }

            // 1. Disable brewing stand GUI & potion brewing
            if (config != null && config.isDisablePotions()) {
                if (bstate.isOf(Blocks.BREWING_STAND) && !player.isCreative()) {
                    player.sendMessage(Text.literal("§c⚠ Зельеварение (зельеварка) отключено!"), true);
                    return ActionResult.FAIL;
                }
            }

            // 2. Disable Nether portal ignition & interactions
            if (config != null && config.isDisableNether()) {
                if (bstate.isOf(Blocks.OBSIDIAN)) {
                    if (held.isOf(Items.FLINT_AND_STEEL) || held.isOf(Items.FIRE_CHARGE)) {
                        player.sendMessage(Text.literal("§c⚠ Порталы в ад отключены!"), true);
                        return ActionResult.FAIL;
                    }
                }
                if (bstate.isOf(Blocks.NETHER_PORTAL)) {
                    player.sendMessage(Text.literal("§c⚠ Поход в ад отключен!"), true);
                    return ActionResult.FAIL;
                }
            }

            return ActionResult.PASS;
        });

        // Suppress hostile/passive mob spawns in the Lobby dimension, track tactical arrows, and discard dropped locked items
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (world instanceof ServerWorld sw && isWorldLobby(sw)) {
                if (entity instanceof MobEntity) {
                    entity.discard();
                }
            }

            // Discard dropped locked items, race artifacts, and lobby items immediately
            if (entity instanceof ItemEntity itemEntity) {
                ItemStack stack = itemEntity.getStack();
                if (TacticalItemManager.isLockedItem(stack) || RaceArtifactManager.isRaceArtifact(stack) || LobbyGuiManager.isLobbyItem(stack)) {
                    itemEntity.discard();
                    return;
                }
            }

            if (entity instanceof PersistentProjectileEntity arrow && arrow.getOwner() instanceof ServerPlayerEntity shooter) {
                ItemStack shotStack = arrow.getItemStack();
                String name = (shotStack != null && shotStack.getName() != null) ? shotStack.getName().getString() : "";
                if (!name.contains("Дасты") && !name.contains("Dust") && !name.contains("Разложения") && !name.contains("Decay")) {
                    ItemStack off = shooter.getOffHandStack();
                    if (off.getName().getString().contains("Дасты") || off.getName().getString().contains("Dust")) {
                        name = off.getName().getString();
                    } else if (off.getName().getString().contains("Разложения") || off.getName().getString().contains("Decay")) {
                        name = off.getName().getString();
                    }
                }

                if (tacticalManager != null) {
                    if (name.contains("Дасты") || name.contains("Dust")) {
                        tacticalManager.trackArrow(arrow, TacticalItemManager.ArrowType.DUST, shooter.getUuid());
                    } else if (name.contains("Разложения") || name.contains("Decay")) {
                        tacticalManager.trackArrow(arrow, TacticalItemManager.ArrowType.DECAY, shooter.getUuid());
                    }
                }
            }
        });

        // Register bed break listener (friendly bed protection, phase enforcement, and no-drop destruction)
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (gameManager == null || world.isClient()) return true;

            if (player instanceof ServerPlayerEntity spe && tacticalManager != null && spe.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.INVISIBILITY)) {
                tacticalManager.breakTacticalInvisibility(spe, "§c⛏ Разрушение блока раскрыло вашу невидимость!");
            }

            // Defuse C4 breach charge if broken
            if (state.isOf(Blocks.TNT) && tacticalManager != null && tacticalManager.isC4(pos)) {
                tacticalManager.defuseC4(world, pos, player);
                return false;
            }

            // In lobby: non-creative players cannot break blocks
            if (player instanceof ServerPlayerEntity spe && isPlayerInLobby(spe) && !player.isCreative()) {
                return false;
            }

            if (player.isCreative() && gameManager.getPhase() == GamePhase.WAITING) {
                return true; // Let creative builders modify blocks in waiting
            }

            if (state.getBlock() instanceof BedBlock) {
                double bx = pos.getX();
                double by = pos.getY();
                double bz = pos.getZ();

                // Find which team's bed is at this position with 3D clearance check
                TeamData targetTeam = null;
                for (TeamData team : teamManager.getAllTeams()) {
                    double dx = team.getBedPosition().x() - bx;
                    double dz = team.getBedPosition().z() - bz;
                    double dy = team.getBedY() - by;
                    if (Math.hypot(dx, dz) <= 3.5 && Math.abs(dy) <= 3.0 && team.isBedAlive()) {
                        targetTeam = team;
                        break;
                    }
                }

                if (targetTeam != null) {
                    // 1. Prevent players from breaking their own team's bed
                    if (targetTeam.containsPlayer(player.getUuid())) {
                        player.sendMessage(Text.literal("§c⚠ Вы не можете сломать кровать своей команды!"), true);
                        return false;
                    }

                    // 2. Prevent breaking enemy bed before WAR phase
                    if (gameManager.getPhase() != GamePhase.WAR) {
                        player.sendMessage(Text.literal("§c⚠ Кровати нельзя ломать до наступления фазы ВОЙНЫ!"), true);
                        return false;
                    }

                    // 2.5 Prevent breaking if bed is fortified with Glyph of Fortification
                    if (glyphManager != null && glyphManager.isBedFortified(targetTeam.getId())) {
                        int remSec = glyphManager.getRemainingActiveSeconds(targetTeam.getId());
                        player.sendMessage(Text.literal("§c🛡 Кровать защищена Глифом Укрепления! (Осталось: " + remSec + "с)"), true);
                        return false;
                    }

                    // 3. Enemy breaks bed in WAR phase
                    bedManager.destroyBed(targetTeam.getId(), player.getUuid());

                    // Delete both halves of the bed completely with NO item drop
                    Direction facing = state.get(BedBlock.FACING);
                    BedPart part = state.get(BedBlock.PART);
                    BlockPos otherPartPos = (part == BedPart.FOOT) 
                            ? pos.offset(facing) 
                            : pos.offset(facing.getOpposite());

                    world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                    if (world.getBlockState(otherPartPos).getBlock() instanceof BedBlock) {
                        world.setBlockState(otherPartPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                    }

                    return false; // Prevents vanilla from dropping the bed item!
                }
            }
            return true;
        });

        // Register player join & disconnect
        ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
            if (gameManager != null) {
                gameManager.handlePlayerJoin(handler.getPlayer().getUuid());
                if (gameManager.getPhase() == GamePhase.WAITING && lobbyGuiManager != null) {
                    lobbyGuiManager.giveLobbyItems(handler.getPlayer());
                }
            }
        });

        // Register player respawn
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (gameManager != null) {
                gameManager.handlePlayerRespawn(newPlayer.getUuid());
                gameManager.ensureLockedItems(newPlayer);
                if (gameManager.getPhase() == GamePhase.WAITING && lobbyGuiManager != null) {
                    lobbyGuiManager.giveLobbyItems(newPlayer);
                }
            }
        });

        // Register server tick (timer, lobby daylight/weather lock, movement collision, HUD updates, void-fall protection)
        ServerTickEvents.END_SERVER_TICK.register(srv -> {
            // Keep Lobby dimension locked at midday (6000 ticks) and clear sunny weather
            ServerWorld lobby = srv.getWorld(LobbyDimension.WORLD_KEY);
            if (lobby != null) {
                lobby.setTimeOfDay(6000);
                if (lobby.isRaining() || lobby.isThundering()) {
                    lobby.setWeather(0, 0, false, false);
                }
            }

            // 1. Nether ejection if disabled
            if (config != null && config.isDisableNether()) {
                for (ServerPlayerEntity p : srv.getPlayerManager().getPlayerList()) {
                    if (p.getServerWorld().getRegistryKey() == World.NETHER) {
                        ServerWorld overworld = srv.getOverworld();
                        if (overworld != null) {
                            p.teleport(overworld, 0.5, 65.0, 0.5, 0f, 0f);
                            p.sendMessage(Text.literal("§c⚠ Измерение Незер (Ад) отключено на этом сервере!"), false);
                        }
                    }
                }
            }

            // 2. Smart Lobby upkeep: void protection, hunger lock, auto-heal, adventure mode
            for (ServerPlayerEntity p : srv.getPlayerManager().getPlayerList()) {
                if (isPlayerInLobby(p)) {
                    double lobbySpawnY = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnY() : 65.0;
                    if (p.getY() < lobbySpawnY - 30.0 || p.getY() < -10.0) {
                        double sx = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnX() : 0.5;
                        double sy = lobbySpawnY;
                        double sz = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnZ() : 0.5;
                        float syaw = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnYaw() : 0f;
                        float spitch = (config != null && config.getLobby() != null) ? config.getLobby().getSpawnPitch() : 0f;
                        p.fallDistance = 0f;
                        p.setVelocity(0, 0, 0);
                        p.teleport(p.getServerWorld(), sx, sy, sz, syaw, spitch);
                        p.sendMessage(Text.literal("§e[Lobby] Вы упали в пустоту и были возвращены на спавн!"), true);
                    }

                    if (p.getHungerManager().getFoodLevel() < 20) {
                        p.getHungerManager().setFoodLevel(20);
                        p.getHungerManager().setSaturationLevel(20.0f);
                    }
                    if (p.getHealth() < p.getMaxHealth()) {
                        p.setHealth(p.getMaxHealth());
                    }
                    if (p.isOnFire()) {
                        p.setFireTicks(0);
                    }

                    if (!p.isCreative() && !p.isSpectator() && p.interactionManager.getGameMode() != GameMode.ADVENTURE) {
                        p.changeGameMode(GameMode.ADVENTURE);
                    }

                    if (lobbyGuiManager != null && !LobbyGuiManager.hasLobbyItems(p)) {
                        lobbyGuiManager.giveLobbyItems(p);
                    }
                } else if (gameManager != null && gameManager.getPhase() == GamePhase.WAITING) {
                    if (lobbyGuiManager != null && !LobbyGuiManager.hasLobbyItems(p)) {
                        lobbyGuiManager.giveLobbyItems(p);
                    }
                }
            }

            if (gameManager == null) return;
            gameManager.tick(1);

            // In PREPARATION: check all players for boundary collision, particle wall, and bounce
            if (gameManager.getPhase() == GamePhase.PREPARATION) {
                for (ServerPlayerEntity player : srv.getPlayerManager().getPlayerList()) {
                    gameManager.handleServerPlayerMovement(player);
                }
            }

            // 3. Update HUD (Top BossBar, Tab List, Bed Compass)
            if (hudManager != null) {
                hudManager.tick(srv, gameManager, teamManager);
            }

            // 4. Update Furry Race passive perks and living mechanics
            if (raceManager != null && gameManager != null) {
                raceManager.tick(srv, gameManager.getPhase());
            }

            // 5. Update Recall channels (Dota + LoL TP)
            if (recallManager != null) {
                recallManager.tick(srv);
            }

            // 6. Update Glyph of Fortification (Dota 2 Glyph)
            if (glyphManager != null) {
                glyphManager.tick(srv);
            }

            // 7. Update Central Emerald Altar
            if (altarManager != null) {
                altarManager.tick(srv);
            }

            // 8. Update Tactical Items (Projectiles, C4, Landmines, Arrows)
            if (tacticalManager != null) {
                tacticalManager.tick(srv);
            }

            // 8. Handle 'F' key offhand swap with Race Artifact
            for (ServerPlayerEntity p : srv.getPlayerManager().getPlayerList()) {
                if (RaceArtifactManager.isRaceArtifact(p.getOffHandStack())) {
                    if (raceManager != null && (gameManager.getPhase() == GamePhase.PREPARATION || gameManager.getPhase() == GamePhase.WAR)) {
                        raceManager.tryActivateAbility(p);
                    }
                    var race = raceManager != null ? raceManager.getPlayerRace(p.getUuid()) : null;
                    if (race != null) {
                        RaceArtifactManager.ensureArtifactInSlot(p, race);
                    }
                    p.getInventory().offHand.set(0, ItemStack.EMPTY);
                }
            }

            // 9. Periodically enforce locked inventory slots (Recall in slot 17, Glyph in slot 16)
            if (srv.getTicks() % 20 == 0 && gameManager != null) {
                for (ServerPlayerEntity p : srv.getPlayerManager().getPlayerList()) {
                    gameManager.ensureLockedItems(p);
                }
            }
        });
    }

    public boolean isPlayerInLobby(ServerPlayerEntity player) {
        if (player == null) return false;
        return isWorldLobby(player.getServerWorld());
    }

    public boolean isWorldLobby(ServerWorld world) {
        if (world == null) return false;
        if (LobbyDimension.isLobbyWorld(world)) return true;
        String configuredLobbyWorld = (config != null && config.getLobby() != null) ? config.getLobby().getDimensionKey() : "furgame:lobby";
        return world.getRegistryKey().getValue().toString().equals(configuredLobbyWorld);
    }

    private void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.serverAdapter = new FabricServerAdapter(server);

        this.teamManager = new TeamManager(config, boundary);
        this.bedManager = new BedManager(teamManager, serverAdapter);
        this.barrierManager = new BarrierVisualManager(serverAdapter, boundary);
        this.raceManager = new RaceManager(serverAdapter, config);
        this.raceManager.setTeamManager(this.teamManager);
        this.raceManager.setOnConfigChanged(this::saveConfig);
        this.gameManager = new GameManager(serverAdapter, config, boundary, teamManager, bedManager, barrierManager, raceManager);
        this.hudManager = new GameHudManager();

        this.glyphManager = new GlyphManager(serverAdapter, teamManager);
        this.tacticalManager = new TacticalItemManager(serverAdapter, teamManager, glyphManager);
        this.recallManager = new RecallManager(serverAdapter, teamManager);
        this.shopManager = new ShopManager(teamManager);
        this.altarManager = new CenterAltarManager(serverAdapter, boundary.getCenterX(), boundary.getCenterZ());
        this.lobbyGuiManager = new LobbyGuiManager(raceManager, teamManager);

        // Spawn immortal base shopkeeper villagers
        this.shopManager.spawnShopkeepers(server);

        LOGGER.info("FurGame server initialized successfully. Ready for match orchestration.");
    }

    private void onServerStopping(MinecraftServer server) {
        LOGGER.info("FurGame server stopping. Cleaning up barrier entities and game state...");
        if (hudManager != null) {
            hudManager.clear();
            hudManager = null;
        }
        if (barrierManager != null) {
            barrierManager.clearAllBarriers();
        }
        if (serverAdapter != null) {
            serverAdapter.removeAllBarriers();
        }
        if (shopManager != null) {
            shopManager.removeShopkeepers(server);
        }
        if (recallManager != null) {
            recallManager.clear();
        }
        if (glyphManager != null) {
            glyphManager.clear();
        }
        if (altarManager != null) {
            altarManager.reset();
        }
        this.server = null;
        this.serverAdapter = null;
        this.gameManager = null;
        this.raceManager = null;
        this.recallManager = null;
        this.glyphManager = null;
        this.shopManager = null;
        this.altarManager = null;
        this.tacticalManager = null;
        this.lobbyGuiManager = null;
    }

    public LobbyGuiManager getLobbyGuiManager() {
        return lobbyGuiManager;
    }

    public RecallManager getRecallManager() {
        return recallManager;
    }

    public GlyphManager getGlyphManager() {
        return glyphManager;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }

    public CenterAltarManager getAltarManager() {
        return altarManager;
    }

    public TacticalItemManager getTacticalManager() {
        return tacticalManager;
    }

    public RaceManager getRaceManager() {
        return raceManager;
    }

    public static FurGameServer getInstance() {
        return instance;
    }

    public FurGameConfig getConfig() {
        return config;
    }

    public MinecraftServer getServer() {
        return server;
    }

    public FabricServerAdapter getServerAdapter() {
        return serverAdapter;
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public MatchStatsManager getStatsManager() {
        return gameManager != null ? gameManager.getStatsManager() : null;
    }

    public TeamManager getTeamManager() {
        return teamManager;
    }

    public BedManager getBedManager() {
        return bedManager;
    }

    public TerritoryBoundary getBoundary() {
        return boundary;
    }

    public BarrierVisualManager getBarrierManager() {
        return barrierManager;
    }


    public void handleInventoryButtonClick(ServerPlayerEntity spe, Slot slot, ItemStack stack, int button, SlotActionType actionType) {
        if (spe == null || stack == null || stack.isEmpty()) return;
        String name = stack.getName().getString();

        // 0. Lobby items (Race Selector, Team Selector, Match Info Book)
        if (LobbyGuiManager.isLobbyItem(stack)) {
            if (lobbyGuiManager != null) {
                if (stack.getItem() == Items.NETHER_STAR) {
                    lobbyGuiManager.openRaceSelector(spe);
                } else if (stack.getItem() == Items.COMPASS) {
                    lobbyGuiManager.openTeamSelector(spe);
                } else if (stack.getItem() == Items.BOOK) {
                    lobbyGuiManager.showMatchGuide(spe);
                }
            }
            return;
        }

        // 1. Recall Scroll button in inventory
        if ((TacticalItemManager.isLockedItem(stack) || stack.getItem() == Items.RECOVERY_COMPASS) && (name.contains("Возвращения") || name.contains("Recall"))) {
            var team = teamManager != null ? teamManager.getPlayerTeam(spe.getUuid()) : null;
            if (team == null) {
                spe.sendMessage(Text.literal("§c⚠ Вы должны быть в команде для использования Свитка Возвращения!"), true);
                spe.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            if (recallManager != null) {
                recallManager.startRecall(spe);
            }
            return;
        }

        // 2. Glyph Core button in inventory
        if ((TacticalItemManager.isLockedItem(stack) || stack.getItem() == Items.NETHER_STAR) && (name.contains("Глиф") || name.contains("Glyph"))) {
            if (config != null && !config.isTacticalItemsEnabled()) {
                spe.sendMessage(Text.literal("§c✖ Тактические предметы отключены администратором!"), true);
                spe.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            var team = teamManager != null ? teamManager.getPlayerTeam(spe.getUuid()) : null;
            if (team == null) {
                spe.sendMessage(Text.literal("§c⚠ Вы должны состоять в команде, чтобы активировать Глиф Укрепления!"), true);
                spe.playSound(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            if (glyphManager != null) {
                glyphManager.activateGlyph(team.getId(), spe.getUuid());
            }
            return;
        }

        // 3. Race Artifact button in inventory
        if (RaceArtifactManager.isRaceArtifact(stack)) {
            if (config != null && !config.isRacesEnabled()) {
                spe.sendMessage(Text.literal("§c✖ Фурри расы отключены администратором на этом матче!"), true);
                return;
            }
            if (raceManager != null && gameManager != null
                    && (gameManager.getPhase() == GamePhase.PREPARATION || gameManager.getPhase() == GamePhase.WAR)) {
                raceManager.tryActivateAbility(spe);
            }
        }
    }

    public Path getConfigPath() {
        return configPath;
    }

    public void saveConfig() {
        if (config != null && configPath != null) {
            try {
                ConfigLoader.save(config, configPath);
                LOGGER.info("Saved FurGame configuration to {}", configPath);
            } catch (Exception e) {
                LOGGER.error("Failed to save FurGame configuration: {}", e.getMessage());
            }
        }
    }
}
