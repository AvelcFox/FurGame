package com.puffspark.furgame.item;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.fortification.GlyphManager;
import com.puffspark.furgame.team.TeamManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages custom tactical item factories, NBT/component tags, and in-game combat effects:
 * - Frost Bomb (freezes ground, puts out lava, freezes enemies)
 * - Dust Arrow (reveals invisibility, glows enemies in 16m like Dota 2 Dust of Appearance)
 * - Grappling Hook (18m tether launch, 4 uses, breaks on damage)
 * - C4 Breach Charge (5s ticking countdown, 2x2 wall breach, defusable)
 * - Landmine (7 dmg, 0.6s delay after click)
 * - Tactical Smoke Canister (8x8 smoke cloud for 12s)
 * - Vortex Grenade (5m pull for 2s)
 * - Flashbang (2.5s blindness if looking)
 * - Parry Ward (1.8s parry, reflects 50% damage)
 * - Decay Arrow (anti-healing)
 * - Scaffold Pod (builds 8 scaffolding blocks)
 * - Glyph Core (activates 18s bed invulnerability)
 */
public class TacticalItemManager {
    public static final String TAG_TACTICAL_ID = "furgame_item_id";

    private final ServerAdapter adapter;
    private final TeamManager teamManager;
    private final GlyphManager glyphManager;

    // Active Parry shields: UUID -> expireTick
    private final Map<UUID, Long> activeParryUntilTick = new ConcurrentHashMap<>();
    // Parry cooldowns: UUID -> lastUseTick
    private final Map<UUID, Long> parryCooldowns = new ConcurrentHashMap<>();

    public enum ThrownType {
        FROST_BOMB,
        FLASHBANG,
        VORTEX_GRENADE,
        FIRE_FLASK,
        EMP_GRENADE,
        SWAP_TRANSLOCATOR,
        MEAT_HOOK,
        RICOCHET_GLAIVE,
        OIL_FLASK,
        SILENCE_ORB,
        ORBITAL_STRIKE_FLARE
    }

    public static class ActiveThrown {
        public final Entity entity;
        public final ThrownType type;
        public final UUID throwerUuid;
        public Vec3d lastPos;
        public int ticksLived;

        public ActiveThrown(Entity entity, ThrownType type, UUID throwerUuid) {
            this.entity = entity;
            this.type = type;
            this.throwerUuid = throwerUuid;
            this.lastPos = entity.getPos();
            this.ticksLived = 0;
        }
    }

    public enum ArrowType {
        DUST,
        DECAY
    }

    public static class ActiveArrow {
        public final PersistentProjectileEntity entity;
        public final ArrowType type;
        public final UUID shooterUuid;
        public Vec3d lastPos;
        public int ticksLived;

        public ActiveArrow(PersistentProjectileEntity entity, ArrowType type, UUID shooterUuid) {
            this.entity = entity;
            this.type = type;
            this.shooterUuid = shooterUuid;
            this.lastPos = entity.getPos();
            this.ticksLived = 0;
        }
    }

    public static class ActiveC4 {
        public final BlockPos pos;
        public final UUID placerUuid;
        public int ticksRemaining;

        public ActiveC4(BlockPos pos, UUID placerUuid) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.ticksRemaining = 100;
        }
    }

    public static class ActiveLandmine {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;
        public boolean triggered;
        public int detonationDelayTicks;

        public ActiveLandmine(BlockPos pos, UUID placerUuid, String teamId) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.teamId = teamId;
            this.triggered = false;
            this.detonationDelayTicks = 6;
        }
    }

    public static class ActiveBlackHole {
        public final Vec3d center;
        public final UUID throwerUuid;
        public int ticksRemaining;

        public ActiveBlackHole(Vec3d center, UUID throwerUuid) {
            this.center = center;
            this.throwerUuid = throwerUuid;
            this.ticksRemaining = 70; // 3.5 seconds
        }
    }

    public static class ActiveWindDome {
        public final Vec3d center;
        public final UUID ownerUuid;
        public int ticksRemaining;

        public ActiveWindDome(Vec3d center, UUID ownerUuid) {
            this.center = center;
            this.ownerUuid = ownerUuid;
            this.ticksRemaining = 160; // 8 seconds
        }
    }

    public static class ActiveFireZone {
        public final BlockPos center;
        public final UUID throwerUuid;
        public final Set<BlockPos> placedFireBlocks = ConcurrentHashMap.newKeySet();
        public int ticksRemaining;

        public ActiveFireZone(BlockPos center, UUID throwerUuid) {
            this.center = center;
            this.throwerUuid = throwerUuid;
            this.ticksRemaining = 140; // 7 seconds
        }
    }

    public static class ActiveSmokeZone {
        public final Vec3d center;
        public int ticksRemaining;

        public ActiveSmokeZone(Vec3d center) {
            this.center = center;
            this.ticksRemaining = 240; // 12 seconds
        }
    }

    public static class ActiveAnchor {
        public final Vec3d pos;
        public final long expireTick;
        public final UUID ownerUuid;

        public ActiveAnchor(Vec3d pos, long expireTick, UUID ownerUuid) {
            this.pos = pos;
            this.expireTick = expireTick;
            this.ownerUuid = ownerUuid;
        }
    }

    public static class ActiveAlarmTrap {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;

        public ActiveAlarmTrap(BlockPos pos, UUID placerUuid, String teamId) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.teamId = teamId;
        }
    }

    public static class ActiveWebSnare {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;

        public ActiveWebSnare(BlockPos pos, UUID placerUuid, String teamId) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.teamId = teamId;
        }
    }

    public static class ActiveThornTrap {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;

        public ActiveThornTrap(BlockPos pos, UUID placerUuid, String teamId) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.teamId = teamId;
        }
    }

    public static class TemporaryWeb {
        public final BlockPos pos;
        public int ticksRemaining;

        public TemporaryWeb(BlockPos pos, int ticksRemaining) {
            this.pos = pos;
            this.ticksRemaining = ticksRemaining;
        }
    }

    public static class ActiveHealingTotem {
        public final Vec3d pos;
        public final UUID placerUuid;
        public final String teamId;
        public int ticksRemaining;

        public ActiveHealingTotem(Vec3d pos, UUID placerUuid, String teamId) {
            this.pos = pos;
            this.placerUuid = placerUuid;
            this.teamId = teamId;
            this.ticksRemaining = 240; // 12 seconds
        }
    }

    public static class ActiveHoloDecoy {
        public Vec3d pos;
        public final Vec3d dir;
        public final UUID placerUuid;
        public int ticksRemaining;

        public ActiveHoloDecoy(Vec3d pos, Vec3d dir, UUID placerUuid) {
            this.pos = pos;
            this.dir = dir;
            this.placerUuid = placerUuid;
            this.ticksRemaining = 120; // 6 seconds
        }
    }

    public static class ActiveOilSlick {
        public final Vec3d center;
        public final UUID throwerUuid;
        public int ticksRemaining;
        public boolean ignited;

        public ActiveOilSlick(Vec3d center, UUID throwerUuid) {
            this.center = center;
            this.throwerUuid = throwerUuid;
            this.ticksRemaining = 160; // 8 seconds
            this.ignited = false;
        }
    }

    public static class ActiveSilenceZone {
        public final Vec3d center;
        public int ticksRemaining;

        public ActiveSilenceZone(Vec3d center) {
            this.center = center;
            this.ticksRemaining = 120; // 6 seconds
        }
    }

    public static class ActiveOrbitalStrike {
        public final Vec3d center;
        public final UUID throwerUuid;
        public int ticksRemaining;

        public ActiveOrbitalStrike(Vec3d center, UUID throwerUuid) {
            this.center = center;
            this.throwerUuid = throwerUuid;
            this.ticksRemaining = 60; // 3 seconds flare
        }
    }

    public static class ReturnSeedState {
        public final Vec3d pos;
        public final long expireTick;
        public ReturnSeedState(Vec3d pos, long expireTick) { this.pos = pos; this.expireTick = expireTick; }
    }
    public static class RespiteChannelState {
        public final Vec3d startPos;
        public int ticksRemaining;
        public RespiteChannelState(Vec3d startPos, int ticksRemaining) { this.startPos = startPos; this.ticksRemaining = ticksRemaining; }
    }
    public static class BarricadeBlock {
        public final BlockPos pos;
        public final BlockState originalState;
        public int ticksRemaining;
        public BarricadeBlock(BlockPos pos, BlockState originalState, int ticksRemaining) { this.pos = pos; this.originalState = originalState; this.ticksRemaining = ticksRemaining; }
    }
    public static class ActiveWarningBell {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;
        public ActiveWarningBell(BlockPos pos, UUID placerUuid, String teamId) { this.pos = pos; this.placerUuid = placerUuid; this.teamId = teamId; }
    }
    public static class ThornBrambleZone {
        public final BlockPos center;
        public final UUID placerUuid;
        public int ticksRemaining;
        public ThornBrambleZone(BlockPos center, UUID placerUuid, int ticksRemaining) { this.center = center; this.placerUuid = placerUuid; this.ticksRemaining = ticksRemaining; }
    }
    public static class BarrierWall {
        public final List<BlockPos> blocks;
        public int ticksRemaining;
        public BarrierWall(List<BlockPos> blocks, int ticksRemaining) { this.blocks = blocks; this.ticksRemaining = ticksRemaining; }
    }
    public static class SquadHeartAura {
        public final UUID userUuid;
        public int ticksRemaining;
        public SquadHeartAura(UUID userUuid, int ticksRemaining) { this.userUuid = userUuid; this.ticksRemaining = ticksRemaining; }
    }
    public static class PhoenixEggTotem {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;
        public int ticksRemaining;
        public PhoenixEggTotem(BlockPos pos, UUID placerUuid, String teamId, int ticksRemaining) { this.pos = pos; this.placerUuid = placerUuid; this.teamId = teamId; this.ticksRemaining = ticksRemaining; }
    }
    public static class ShelterTreeZone {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;
        public int ticksRemaining;
        public float health;
        public ShelterTreeZone(BlockPos pos, UUID placerUuid, String teamId, int ticksRemaining, float health) { this.pos = pos; this.placerUuid = placerUuid; this.teamId = teamId; this.ticksRemaining = ticksRemaining; this.health = health; }
    }
    public static class PortalPair {
        public final Vec3d posA;
        public final Vec3d posB;
        public int ticksRemaining;
        public final Map<UUID, Long> teleportCooldown = new ConcurrentHashMap<>();
        public PortalPair(Vec3d posA, Vec3d posB, int ticksRemaining) { this.posA = posA; this.posB = posB; this.ticksRemaining = ticksRemaining; }
    }
    public static class ActiveRecallBeacon {
        public final BlockPos pos;
        public final UUID placerUuid;
        public final String teamId;
        public int ticksRemaining;
        public ActiveRecallBeacon(BlockPos pos, UUID placerUuid, String teamId, int ticksRemaining) { this.pos = pos; this.placerUuid = placerUuid; this.teamId = teamId; this.ticksRemaining = ticksRemaining; }
    }
    public static class CamouflageState {
        public final Vec3d startPos;
        public final long expireTick;
        public CamouflageState(Vec3d startPos, long expireTick) { this.startPos = startPos; this.expireTick = expireTick; }
    }

    private final List<ActiveThrown> activeThrownList = new CopyOnWriteArrayList<>();
    private final List<ActiveArrow> activeArrows = new CopyOnWriteArrayList<>();
    private final Map<BlockPos, ActiveC4> activeC4Charges = new ConcurrentHashMap<>();
    private final Map<BlockPos, ActiveLandmine> activeLandmines = new ConcurrentHashMap<>();
    private final Map<BlockPos, ActiveAlarmTrap> activeAlarmTraps = new ConcurrentHashMap<>();
    private final Map<BlockPos, ActiveWebSnare> activeWebSnares = new ConcurrentHashMap<>();
    private final Map<BlockPos, ActiveThornTrap> activeThornTraps = new ConcurrentHashMap<>();
    private final List<TemporaryWeb> temporaryWebs = new CopyOnWriteArrayList<>();
    private final List<ActiveBlackHole> activeBlackHoles = new CopyOnWriteArrayList<>();
    private final List<ActiveWindDome> activeWindDomes = new CopyOnWriteArrayList<>();
    private final List<ActiveFireZone> activeFireZones = new CopyOnWriteArrayList<>();
    private final List<ActiveSmokeZone> activeSmokeZones = new CopyOnWriteArrayList<>();
    private final List<ActiveHealingTotem> activeHealingTotems = new CopyOnWriteArrayList<>();
    private final List<ActiveHoloDecoy> activeHoloDecoys = new CopyOnWriteArrayList<>();
    private final List<ActiveOilSlick> activeOilSlicks = new CopyOnWriteArrayList<>();
    private final List<ActiveSilenceZone> activeSilenceZones = new CopyOnWriteArrayList<>();
    private final List<ActiveOrbitalStrike> activeOrbitalStrikes = new CopyOnWriteArrayList<>();
    private final Map<UUID, Long> smokeInvisPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveAnchor> activeAnchors = new ConcurrentHashMap<>();
    private final Set<BlockPos> activeLaunchPads = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> seismicCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> silencedUntilTick = new ConcurrentHashMap<>();
    private final Map<UUID, Long> berserkUntilTick = new ConcurrentHashMap<>();

    // 32 New Tactical Items runtime tracking maps
    private final Map<UUID, ReturnSeedState> activeReturnSeeds = new ConcurrentHashMap<>();
    private final Map<UUID, RespiteChannelState> activeRespiteChannels = new ConcurrentHashMap<>();
    private final List<BarricadeBlock> activeBarricades = new CopyOnWriteArrayList<>();
    private final Map<BlockPos, ActiveWarningBell> activeWarningBells = new ConcurrentHashMap<>();
    private final List<ThornBrambleZone> activeThornBrambles = new CopyOnWriteArrayList<>();
    private final List<BarrierWall> activeBarrierWalls = new CopyOnWriteArrayList<>();
    private final List<SquadHeartAura> activeSquadHearts = new CopyOnWriteArrayList<>();
    private final Map<BlockPos, PhoenixEggTotem> activePhoenixEggs = new ConcurrentHashMap<>();
    private final Map<BlockPos, ShelterTreeZone> activeShelterTrees = new ConcurrentHashMap<>();
    private final List<PortalPair> activePortals = new CopyOnWriteArrayList<>();
    private final Map<BlockPos, ActiveRecallBeacon> activeRecallBeacons = new ConcurrentHashMap<>();
    private final Map<UUID, CamouflageState> activeCamouflage = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeAnchorStones = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeSecondWindSparks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeDischargeCells = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeStabilityCrystals = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeLightStep = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeObserverMasks = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastDamagedByAttacker = new ConcurrentHashMap<>();
    private final Map<UUID, Long> phoenixRespawnBuffPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Vec3d> pendingPortalA = new ConcurrentHashMap<>();

    public boolean isPlayerSilenced(UUID uuid) {
        if (uuid == null) return false;
        Long until = silencedUntilTick.get(uuid);
        long current = adapter != null ? adapter.getCurrentTick() : 0;
        return until != null && current <= until;
    }

    public boolean isPlayerBerserk(UUID uuid) {
        if (uuid == null) return false;
        Long until = berserkUntilTick.get(uuid);
        long current = adapter != null ? adapter.getCurrentTick() : 0;
        return until != null && current <= until;
    }

    public TacticalItemManager(ServerAdapter adapter, TeamManager teamManager, GlyphManager glyphManager) {
        this.adapter = adapter;
        this.teamManager = teamManager;
        this.glyphManager = glyphManager;
    }

    // ---------------------------------------------------------
    // Item Factory Methods
    // ---------------------------------------------------------

    public static ItemStack createItem(String id) {
        return switch (id.toLowerCase()) {
            case "frost_bomb" -> createFrostBomb();
            case "dust_powder", "dust_arrow" -> createDustPowder();
            case "grappling_hook" -> createGrapplingHook();
            case "breach_charge" -> createBreachCharge();
            case "landmine" -> createLandmine();
            case "smoke_canister" -> createSmokeCanister();
            case "vortex_grenade" -> createVortexGrenade();
            case "flashbang" -> createFlashbang();
            case "parry_ward" -> createParryWard();
            case "decay_arrow" -> createDecayArrow();
            case "scaffold_pod" -> createScaffoldPod();
            case "glyph_core" -> createGlyphCore();
            case "recall_scroll" -> createRecallScroll();
            case "launch_pad" -> createLaunchPad();
            case "wind_dome" -> createWindDome();
            case "seismic_slam" -> createSeismicSlam();
            case "thunder_maul" -> createThunderMaul();
            case "phoenix_wing" -> createPhoenixWing();
            case "shadow_step" -> createShadowStep();
            case "emp_grenade" -> createEmpGrenade();
            case "holo_decoy" -> createHoloDecoy();
            case "healing_totem" -> createHealingTotem();
            case "swap_translocator" -> createSwapTranslocator();
            case "meat_hook" -> createMeatHook();
            case "ricochet_glaive" -> createRicochetGlaive();
            case "oil_flask" -> createOilFlask();
            case "force_repulsor" -> createForceRepulsor();
            case "silence_orb" -> createSilenceOrb();
            case "zipline_cable" -> createZiplineCable();
            case "orbital_strike" -> createOrbitalStrike();
            case "bloodlust_flask" -> createBloodlustFlask();
            case "fire_flask" -> createFireFlask();
            case "phase_anchor" -> createPhaseAnchor();
            case "alarm_trap" -> createAlarmTrap();
            case "web_snare" -> createWebSnare();
            case "thorn_trap" -> createThornTrap();
            // 32 New Tactical Items [BETA]
            case "return_seed" -> createReturnSeed();
            case "scout_firefly" -> createScoutFirefly();
            case "respite_crystal" -> createRespiteCrystal();
            case "runic_patch" -> createRunicPatch();
            case "vigor_shroom" -> createVigorShroom();
            case "trail_compass" -> createTrailCompass();
            case "anchor_stone" -> createAnchorStone();
            case "pocket_barricade" -> createPocketBarricade();
            case "sapper_beetle" -> createSapperBeetle();
            case "tempo_hourglass" -> createTempoHourglass();
            case "warning_bell" -> createWarningBell();
            case "diversion_mirror" -> createDiversionMirror();
            case "thorn_seed" -> createThornSeed();
            case "second_wind_spark" -> createSecondWindSpark();
            case "magnetic_disk" -> createMagneticDisk();
            case "light_step_elixir" -> createLightStepElixir();
            case "portable_barrier" -> createPortableBarrier();
            case "phase_lantern" -> createPhaseLantern();
            case "discharge_cell" -> createDischargeCell();
            case "last_chance_flower" -> createLastChanceFlower();
            case "courier_drone" -> createCourierDrone();
            case "stability_crystal" -> createStabilityCrystal();
            case "camouflaging_seed" -> createCamouflagingSeed();
            case "hunter_chronometer" -> createHunterChronometer();
            case "squad_heart" -> createSquadHeart();
            case "phoenix_egg" -> createPhoenixEgg();
            case "rewind_sigil" -> createRewindSigil();
            case "shelter_tree" -> createShelterTree();
            case "observer_mask" -> createObserverMask();
            case "portable_portal" -> createPortablePortal();
            case "last_stand_ward" -> createLastStandWard();
            case "recall_beacon" -> createRecallBeacon();
            // Batch 2 Tier 1 (Iron)
            case "soft_feather" -> createSoftFeather();
            case "bandage_pack" -> createBandagePack();
            case "rebound_stone" -> createReboundStone();
            case "emergency_bridge" -> createEmergencyBridge();
            case "signal_flare" -> createSignalFlare();
            case "tracker_chalk" -> createTrackerChalk();
            case "trap_jammer" -> createTrapJammer();
            case "folding_shelter" -> createFoldingShelter();
            case "dash_tonic" -> createDashTonic();
            case "sticky_gel" -> createStickyGel();
            case "quench_powder" -> createQuenchPowder();
            case "cushion_pad" -> createCushionPad();
            case "mimic_block" -> createMimicBlock();
            case "resource_collector" -> createResourceCollector();
            case "spring_trap" -> createSpringTrap();

            // Batch 2 Tier 2 (Gold)
            case "tracker_dart" -> createTrackerDart();
            case "disruption_net" -> createDisruptionNet();
            case "false_siren" -> createFalseSiren();
            case "corrosive_flask" -> createCorrosiveFlask();
            case "smoke_tag" -> createSmokeTag();
            case "bridge_cutter" -> createBridgeCutter();
            case "pain_bolt" -> createPainBolt();
            case "echo_beacon" -> createEchoBeacon();
            case "anti_portal_ward" -> createAntiPortalWard();
            case "illusory_runner" -> createIllusoryRunner();
            case "noise_capsule" -> createNoiseCapsule();
            case "trail_obscurer" -> createTrailObscurer();
            case "rescue_rope" -> createRescueRope();
            case "tripwire_alarm" -> createTripwireAlarm();
            case "purifying_capsule" -> createPurifyingCapsule();

            // Batch 2 Tier 3 (Diamond)
            case "gravity_wedge" -> createGravityWedge();
            case "prismatic_shield" -> createPrismaticShield();
            case "revelation_pulse" -> createRevelationPulse();
            case "anchor_mine" -> createAnchorMine();
            case "seismic_charge" -> createSeismicCharge();
            case "resistance_standard" -> createResistanceStandard();
            case "phase_cloak" -> createPhaseCloak();
            case "kinetic_boots" -> createKineticBoots();
            case "splitting_orb" -> createSplittingOrb();
            case "stabilizer_beacon" -> createStabilizerBeacon();
            case "sapper_pulse" -> createSapperPulse();
            case "insurance_capsule" -> createInsuranceCapsule();
            case "reversal_rune" -> createReversalRune();
            case "vulnerability_pulse" -> createVulnerabilityPulse();
            case "adrenaline_injector" -> createAdrenalineInjector();

            // Batch 2 Tier 4 (Emerald)
            case "retribution_crystal" -> createRetributionCrystal();
            case "eagle_command" -> createEagleCommand();
            case "unity_standard" -> createUnityStandard();
            case "last_step_ward" -> createLastStepWard();
            case "null_field_prism" -> createNullFieldPrism();
            case "storm_core" -> createStormCore();
            case "distant_rift" -> createDistantRift();
            case "supply_generator" -> createSupplyGenerator();
            case "fortification_totem" -> createFortificationTotem();
            case "interception_prism" -> createInterceptionPrism();
            case "hunter_swarm" -> createHunterSwarm();
            case "trap_neutralizer" -> createTrapNeutralizer();
            case "gravity_core" -> createGravityCore();
            case "breach_brand" -> createBreachBrand();
            case "cooldown_crystal" -> createCooldownCrystal();
            default -> {
                TacticalItemCatalog.ItemSpec spec = TacticalItemCatalog.findById(id);
                yield spec != null ? createTacticalSpecItem(Items.FEATHER, id) : ItemStack.EMPTY;
            }
        };
    }

    public static ItemStack createFrostBomb() {
        ItemStack stack = new ItemStack(Items.SNOWBALL, 1);
        setNameAndLore(stack, "§b§lЛедяная Бомба", List.of(
            "§8Тактический бросок",
            "§7Замораживает воду и тушит огонь.",
            "§7Сковывает врагов в радиусе §f4.5м §7на §b2.5 сек§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createDustPowder() {
        ItemStack stack = new ItemStack(Items.GLOWSTONE_DUST, 1);
        setNameAndLore(stack, "§e§lПыль Раскрытия (Дасты)", List.of(
            "§8Раскрытие невидимости (ПКМ)",
            "§7Распыляет светящуюся пыль в радиусе §f18м§7.",
            "§7Подсвечивает всех врагов (Свечение на §e12 сек§7).",
            "§7Невидимые враги замедляются на §c20% §7(на 8 сек)."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createDustArrow() {
        return createDustPowder();
    }

    public static ItemStack createGrapplingHook() {
        ItemStack stack = new ItemStack(Items.FISHING_ROD, 1);
        setNameAndLore(stack, "§6§lШтурмовой Крюк-Кошка", List.of(
            "§8Мобильность",
            "§7Подтягивает к блоку зацепа (до 18м).",
            "§7Прочность: §f8 использований§7.",
            "§8Перезарядка: 10 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createBreachCharge() {
        ItemStack stack = new ItemStack(Items.TNT, 1);
        setNameAndLore(stack, "§c§lПробивной Заряд C4", List.of(
            "§8Осадный заряд",
            "§7Крепится к стене базы (таймер 5 сек).",
            "§7Пробивает брешь 2х2х2 блока.",
            "§cОбезвреживается ударами меча или водой."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createLandmine() {
        ItemStack stack = new ItemStack(Items.HEAVY_WEIGHTED_PRESSURE_PLATE, 1);
        setNameAndLore(stack, "§8§lПротивопехотная Мина", List.of(
            "§8Защитная ловушка",
            "§7Взрывается через 0.6 сек после наступления врага.",
            "§7Наносит §c7 ед. урона §7и замедляет.",
            "§8Блокируется щитом."
        ));
        return stack;
    }

    public static ItemStack createSmokeCanister() {
        ItemStack stack = new ItemStack(Items.FIREWORK_STAR, 1);
        setNameAndLore(stack, "§8§lДымовая Шашка", List.of(
            "§8Тактическая маскировка (ПКМ)",
            "§7Создает облако дыма на §f12 сек§7.",
            "§7Дарует невидимость всем союзникам в радиусе §a6м§7.",
            "§7Невидимость спадет при дастах или взгляде врага вблизи (§c7м§7)."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createVortexGrenade() {
        ItemStack stack = new ItemStack(Items.ENDER_PEARL, 1);
        setNameAndLore(stack, "§5§lВортекс-Граната", List.of(
            "§8Контроль",
            "§7Стягивает врагов в радиусе §f5м §7в центр на §d2 сек§7.",
            "§8Не блокирует использование предметов."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createFlashbang() {
        ItemStack stack = new ItemStack(Items.EGG, 1);
        setNameAndLore(stack, "§e§lСветошумовая Граната", List.of(
            "§8Дезориентация",
            "§7Ослепляет врагов в радиусе 6м на §e2.5 сек§7.",
            "§8Блокируется взглядом в сторону или щитом."
        ));
        return stack;
    }

    public static ItemStack createParryWard() {
        ItemStack stack = new ItemStack(Items.AMETHYST_SHARD, 1);
        setNameAndLore(stack, "§4§lШипастый Оберег (Терновник)", List.of(
            "§8Защита и Отражение (ПКМ)",
            "§7Окружает щитом шипов на §f9.0 сек§7.",
            "§7Возвращает §c80% полученного урона §7обратно во врага!",
            "§8Перезарядка: 25 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createDecayArrow() {
        ItemStack stack = new ItemStack(Items.ARROW, 16);
        setNameAndLore(stack, "§8§lСтрелы Разложения (x16)", List.of(
            "§8Подавление",
            "§7Комплект из 16 стрел.",
            "§7Снижает исцеление цели на §c50% §7на §85 сек§7.",
            "§7Ослабляет золотые яблоки и регенерацию."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createScaffoldPod() {
        ItemStack stack = new ItemStack(Items.SCAFFOLDING, 1);
        setNameAndLore(stack, "§e§lШтурмовой Трап", List.of(
            "§8Осадный подъем",
            "§7При броске мгновенно строит шест высотой §e8 блоков§7."
        ));
        return stack;
    }

    public static ItemStack createGlyphCore() {
        ItemStack stack = new ItemStack(Items.NETHER_STAR, 1);
        setNameAndLore(stack, "§6§lЯдро Глифа Укрепления", List.of(
            "§8Защита базы",
            "§7Делает кровать команды неуязвимой на §e18 сек§7.",
            "§8Перезарядка команды: 100 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRecallScroll() {
        ItemStack stack = new ItemStack(Items.RECOVERY_COMPASS, 1);
        setNameAndLore(stack, "§b§lСвиток Возвращения", List.of(
            "§8Телепортация на базу (ПКМ)",
            "§7Подготовка: §f6 сек §7(неподвижно, без урона).",
            "§7Телепортирует прямо к вашей кровати.",
            "§8Перезарядка: 90 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createLaunchPad() {
        ItemStack stack = new ItemStack(Items.SLIME_BLOCK, 1);
        setNameAndLore(stack, "§a§lШтурмовой Батут", List.of(
            "§8Мобильность",
            "§7Катапультирует вперед на §a16 блоков§7.",
            "§7Дает защиту от урона при падении."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createWindDome() {
        ItemStack stack = new ItemStack(Items.BREEZE_ROD, 1);
        setNameAndLore(stack, "§b§lКупол Ветров", List.of(
            "§8Защитная сфера (ПКМ)",
            "§7Создает вихревой купол на §b8 сек§7.",
            "§7Отражает и сдувает вражеские стрелы."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSeismicSlam() {
        ItemStack stack = new ItemStack(Items.MACE, 1);
        setNameAndLore(stack, "§6§lСейсмический Молот", List.of(
            "§8Ударная волна (ПКМ)",
            "§7Волна на 8м подбрасывает врагов в воздух.",
            "§7Отключает щиты на §c3 сек§7.",
            "§8Перезарядка: 30 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createFireFlask() {
        ItemStack stack = new ItemStack(Items.SPLASH_POTION, 1);
        setNameAndLore(stack, "§c§lОгнесмесь", List.of(
            "§8Зональный урон",
            "§7Разливает пламя 4х4 на §c7 сек§7.",
            "§7Блокирует мосты и узкие проходы."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPhaseAnchor() {
        ItemStack stack = new ItemStack(Items.BEACON, 1);
        setNameAndLore(stack, "§d§lКвантовый Фазовый Маяк", List.of(
            "§8Элитный маяк (Центр)",
            "§71-й клик: устанавливает маяк на §e45 сек§7.",
            "§7Клик по детонатору: возврат к маяку из любой точки,",
            "§7ударная волна врагам и §6+4 золотых сердца§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createQuantumDetonator(Vec3d anchorPos) {
        ItemStack stack = new ItemStack(Items.RECOVERY_COMPASS, 1);
        setNameAndLore(stack, "§b§lКвантовый Детонатор", List.of(
            "§8Активация (ПКМ)",
            "§7Мгновенная телепортация к установленному маяку.",
            "§7Снимает негативные эффекты и дарует Скорость II."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createAlarmTrap() {
        ItemStack stack = new ItemStack(Items.BELL, 1);
        setNameAndLore(stack, "§e§lСигнализация Базы", List.of(
            "§8Защитная ловушка",
            "§7Срабатывает при приближении врага на 4м.",
            "§7Оповещает команду звуком и подсвечивает лазутчика."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createWebSnare() {
        ItemStack stack = new ItemStack(Items.COBWEB, 1);
        setNameAndLore(stack, "§f§lПаутинная Растяжка", List.of(
            "§8Защитная ловушка",
            "§7Опутывает наступившего врага паутиной на §f5 сек§7.",
            "§7Накладывает Замедление IV и срывает штурм."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createThornTrap() {
        ItemStack stack = new ItemStack(Items.HEAVY_WEIGHTED_PRESSURE_PLATE, 1);
        setNameAndLore(stack, "§7§lШипастый Капкан", List.of(
            "§8Защитная ловушка",
            "§7Захлопывается под врагом и приковывает на §c2.5 сек§7.",
            "§7Накладывает кровотечение. Союзники не активируют."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createThunderMaul() {
        ItemStack stack = new ItemStack(Items.GOLDEN_AXE, 1);
        setNameAndLore(stack, "§e§lГромовой Молот", List.of(
            "§8Громовой удар (ПКМ)",
            "§7Оглушает всех в радиусе §f5.5м §7на §e2.0 сек§7.",
            "§c⚠ Внимание: оглушает также и ваших союзников!",
            "§8Перезарядка: 25 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPhoenixWing() {
        ItemStack stack = new ItemStack(Items.FEATHER, 1);
        setNameAndLore(stack, "§6§lГлайдер Феникса", List.of(
            "§8Мобильность (ПКМ)",
            "§7Дает плавное парение (Плавное падение) на §f8 сек§7.",
            "§7Совершает мощный горизонтальный рывок вперед.",
            "§8Перезарядка: 15 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createShadowStep() {
        ItemStack stack = new ItemStack(Items.ECHO_SHARD, 1);
        setNameAndLore(stack, "§5§lТеневой Шаг", List.of(
            "§8Телепортация (ПКМ)",
            "§7Мгновенный скачок на §d8 блоков вперед§7.",
            "§7Проходит сквозь одиночные преграды.",
            "§8Перезарядка: 12 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createEmpGrenade() {
        ItemStack stack = new ItemStack(Items.PRISMARINE_CRYSTALS, 1);
        setNameAndLore(stack, "§b§lЭМИ-Граната", List.of(
            "§8Тактический бросок (ПКМ)",
            "§7Обезвреживает все вражеские ловушки в радиусе §f7м§7.",
            "§7Сбивает щиты и развеивает баффы врагов.",
            "§8Перезарядка: 15 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createHoloDecoy() {
        ItemStack stack = new ItemStack(Items.PHANTOM_MEMBRANE, 1);
        setNameAndLore(stack, "§a§lГоло-Приманка", List.of(
            "§8Тактический обман (ПКМ)",
            "§7Запускает иллюзию, бегущую вперед на §f6 сек§7.",
            "§7Активирует на пути вражеские ловушки и мины.",
            "§8Перезарядка: 20 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createHealingTotem() {
        ItemStack stack = new ItemStack(Items.TOTEM_OF_UNDYING, 1);
        setNameAndLore(stack, "§d§lТотем Исцеления", List.of(
            "§8Поддержка команды (ПКМ)",
            "§7Устанавливает тотем на §f12 сек§7.",
            "§7Восстанавливает здоровье союзникам в радиусе §a6м§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSwapTranslocator() {
        ItemStack stack = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        setNameAndLore(stack, "§3§lФазовый Обменник", List.of(
            "§8Квантовая перестановка (ПКМ)",
            "§7Бросок сферы: при попадании во врага меняет вас местами!",
            "§7Если попадает в блок — телепортирует к месту приземления.",
            "§8Перезарядка: 20 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createMeatHook() {
        ItemStack stack = new ItemStack(Items.CHAIN, 1);
        setNameAndLore(stack, "§6§lКрюк Мясника", List.of(
            "§8Бросок гарпуна (ПКМ)",
            "§7Притягивает пораженного врага прямо к вам (до 16м).",
            "§7Наносит §c3.5 ед. урона §7и замедляет.",
            "§8Перезарядка: 15 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRicochetGlaive() {
        ItemStack stack = new ItemStack(Items.IRON_NUGGET, 1);
        setNameAndLore(stack, "§f§lРикошетная Чакра", List.of(
            "§8Бросок клинка (ПКМ)",
            "§7Наносит §c5 ед. урона §7первой цели.",
            "§7Отскакивает еще в §e2 ближайших врагов §7(по 3.5 урона).",
            "§8Перезарядка: 12 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createOilFlask() {
        ItemStack stack = new ItemStack(Items.SPLASH_POTION, 1);
        setNameAndLore(stack, "§8§lСклянка со Смолой", List.of(
            "§8Контроль зоны (ПКМ)",
            "§7Разливает скользкую смолу 5х5 на §f8 сек§7.",
            "§7Враги скользят и не могут прыгать.",
            "§c🔥 Взрывается адским пламенем при контакте с огнем!",
            "§8Перезарядка: 10 сек"
        ));
        return stack;
    }

    public static ItemStack createForceRepulsor() {
        ItemStack stack = new ItemStack(Items.BREEZE_ROD, 1);
        setNameAndLore(stack, "§b§lКинетический Репульсор", List.of(
            "§8Отталкивание (ПКМ)",
            "§7Выпускает мощную кинетическую волну 6м.",
            "§7С огромной силой сдувает всех врагов назад!",
            "§8Перезарядка: 16 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSilenceOrb() {
        ItemStack stack = new ItemStack(Items.ECHO_SHARD, 1);
        setNameAndLore(stack, "§5§lСфера Безмолвия", List.of(
            "§8Подавление (ПКМ)",
            "§7Создает сферу радиусом 6м на §f6 сек§7.",
            "§5Блокирует активные способности рас и тактические предметы!",
            "§8Перезарядка: 25 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createZiplineCable() {
        ItemStack stack = new ItemStack(Items.LEAD, 1);
        setNameAndLore(stack, "§e§lЗиплайн-Пушка", List.of(
            "§8Мобильность (ПКМ)",
            "§7Стреляет тросом в блок (до 25м).",
            "§7Позволяет мгновенно переехать над бездной без урона.",
            "§8Перезарядка: 8 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createOrbitalStrike() {
        ItemStack stack = new ItemStack(Items.REDSTONE_TORCH, 1);
        setNameAndLore(stack, "§c§lОрбитальный Удар (Sunstrike)", List.of(
            "§8Орбитальный маяк (ПКМ)",
            "§7Через 3 сек призывает солнечный луч 5м.",
            "§7Наносит §c9 ед. урона §7и поджигает врагов.",
            "§a✔ Не повреждает блоки базы и защиту кровати!",
            "§8Перезарядка: 20 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createBloodlustFlask() {
        ItemStack stack = new ItemStack(Items.POTION, 1);
        setNameAndLore(stack, "§4§lЭликсир Берсерка", List.of(
            "§8Боевой транс (ПКМ)",
            "§7Дарует §cСкорость III, Силу II и Спешку II §7на §48 сек§7.",
            "§c⚠ Вы теряете здоровье и не можете исцеляться!",
            "§8Перезарядка: 30 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    // ---------------------------------------------------------
    // 32 New Tactical Items [BETA] Factories
    // ---------------------------------------------------------

    public static ItemStack createReturnSeed() {
        ItemStack stack = new ItemStack(Items.WHEAT_SEEDS, 1);
        setNameAndLore(stack, "§a§lСемя Возвращения [BETA]", List.of(
            "§8Фиксация точки (ПКМ)",
            "§71-й клик: закрепляет точку возврата (30с).",
            "§72-й клик: переносит обратно в радиусе 20м и дает +2 HP."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createScoutFirefly() {
        ItemStack stack = new ItemStack(Items.GLOW_BERRIES, 1);
        setNameAndLore(stack, "§e§lСветлячок-Разведчик [BETA]", List.of(
            "§8Разведка (ПКМ)",
            "§7Летит вперед на 12м и подсвечивает путь.",
            "§7Раскрывает все вражеские ловушки в радиусе 8м на 8с."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRespiteCrystal() {
        ItemStack stack = new ItemStack(Items.AMETHYST_SHARD, 1);
        setNameAndLore(stack, "§d§lКристалл Передышки [BETA]", List.of(
            "§8Исцеление (ПКМ)",
            "§7Поддерживаемый каст: 3 сек без движения.",
            "§7Восстанавливает 4 HP. Прерывается уроном!"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRunicPatch() {
        ItemStack stack = new ItemStack(Items.LEATHER, 1);
        setNameAndLore(stack, "§6§lРуническая Заплатка [BETA]", List.of(
            "§8Защитный щит (ПКМ)",
            "§7Дарует щит поглощения на §e4 HP §7на §f4 секунды§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createVigorShroom() {
        ItemStack stack = new ItemStack(Items.BROWN_MUSHROOM, 1);
        setNameAndLore(stack, "§c§lГриб Бодрости [BETA]", List.of(
            "§8Очищение (ПКМ)",
            "§7Снимает эффекты замедления и утомления.",
            "§7Дает §aСкорость I §7на §f4 секунды§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createTrailCompass() {
        ItemStack stack = new ItemStack(Items.COMPASS, 1);
        setNameAndLore(stack, "§3§lКомпас Обратного Следа [BETA]", List.of(
            "§8Слежение (ПКМ)",
            "§7Указывает направление на последнего врага,",
            "§7нанесшего вам урон (активно 10 сек)."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createAnchorStone() {
        ItemStack stack = new ItemStack(Items.FLINT, 1);
        setNameAndLore(stack, "§8§lКамень Якоря [BETA]", List.of(
            "§8Стойкость (ПКМ)",
            "§7Снижает получаемое отбрасывание на §f70% §7на §f3 секунды§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPocketBarricade() {
        ItemStack stack = new ItemStack(Items.BRICK, 1);
        setNameAndLore(stack, "§c§lКарманная Баррикада [BETA]", List.of(
            "§8Быстрое укрытие (ПКМ)",
            "§7Создает 3 временных блока перед вами на §f20 секунд§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSapperBeetle() {
        ItemStack stack = new ItemStack(Items.FERMENTED_SPIDER_EYE, 1);
        setNameAndLore(stack, "§2§lЖук-Сапёр [BETA]", List.of(
            "§8Разминирование (ПКМ)",
            "§7Ползет вперед на 8м.",
            "§7Автоматически находит и обезвреживает 1 мину или ловушку врага."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createTempoHourglass() {
        ItemStack stack = new ItemStack(Items.CLOCK, 1);
        setNameAndLore(stack, "§e§lПесочные Часы Темпа [BETA]", List.of(
            "§8Ускорение (ПКМ)",
            "§7Дает §eСпешку I §7и быстрое использование предметов на §f5 сек§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createWarningBell() {
        ItemStack stack = new ItemStack(Items.BELL, 1);
        setNameAndLore(stack, "§6§lКолокол Тревоги [BETA]", List.of(
            "§8Охранная сигнализация",
            "§7Устанавливается на блок.",
            "§7При приближении врага на 6м звонит и предупреждает владельца."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createDiversionMirror() {
        ItemStack stack = new ItemStack(Items.GLASS, 1);
        setNameAndLore(stack, "§b§lЗеркало Отвода [BETA]", List.of(
            "§8Тактический обман (ПКМ)",
            "§7Оставляет зеркальную копию на месте на §f2 сек§7,",
            "§7давая рывок и Скорость II.",
            "§8Перезарядка: 20 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createThornSeed() {
        ItemStack stack = new ItemStack(Items.SWEET_BERRIES, 1);
        setNameAndLore(stack, "§4§lСемя Шипов [BETA]", List.of(
            "§8Зональный контроль (ПКМ)",
            "§7Создает колючие заросли 3х3 на §f12 сек§7.",
            "§7Враги внутри получают 1 урон/сек и замедление."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSecondWindSpark() {
        ItemStack stack = new ItemStack(Items.FIREWORK_STAR, 1);
        setNameAndLore(stack, "§6§lИскра Второго Дыхания [BETA]", List.of(
            "§8Контратака (ПКМ)",
            "§7Заряжается на 8 сек.",
            "§7Следующий полученный урон активирует §aСкорость II §7и §dРегенерацию §7на 2 сек."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createMagneticDisk() {
        ItemStack stack = new ItemStack(Items.MUSIC_DISC_13, 1);
        setNameAndLore(stack, "§e§lМагнитный Диск [BETA]", List.of(
            "§8Сбор ресурсов (ПКМ)",
            "§7Мгновенно притягивает все лежащие ресурсы в радиусе §f5м§7.",
            "§8Перезарядка: 15 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createLightStepElixir() {
        ItemStack stack = new ItemStack(Items.POTION, 1);
        setNameAndLore(stack, "§a§lЭликсир Лёгкого Шага [BETA]", List.of(
            "§8Скрытность и ловкость (ПКМ)",
            "§76 сек бесшумного бега, иммунитет к замедлению полов",
            "§7и снижение урона от падений."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPortableBarrier() {
        ItemStack stack = new ItemStack(Items.SHIELD, 1);
        setNameAndLore(stack, "§9§lПереносной Барьер [BETA]", List.of(
            "§8Защитная стена (ПКМ)",
            "§7Устанавливает барьерную стену 3х3 на §f6 секунд§7.",
            "§7Блокирует стрелы и проход врагов."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPhaseLantern() {
        ItemStack stack = new ItemStack(Items.SOUL_LANTERN, 1);
        setNameAndLore(stack, "§3§lФазовый Фонарь [BETA]", List.of(
            "§8Раскрытие (ПКМ)",
            "§7Подсвечивает недавние блоки врагов в радиусе 10м на §f5 сек§7.",
            "§8Перезарядка: 25 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createDischargeCell() {
        ItemStack stack = new ItemStack(Items.COPPER_INGOT, 1);
        setNameAndLore(stack, "§6§lРазрядный Накопитель [BETA]", List.of(
            "§8Кинетический заряд (ПКМ)",
            "§7Заряжает следующий удар в ближнем бою:",
            "§7наносит §c+2.0 урона §7и отбрасывает врага импульсом."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createLastChanceFlower() {
        ItemStack stack = new ItemStack(Items.POPPY, 1);
        setNameAndLore(stack, "§c§lЦветок Последнего Шанса [BETA]", List.of(
            "§8Экстренное спасение (ПКМ)",
            "§7Работает только при §c<25% HP§7.",
            "§7Восстанавливает §a3 HP§7, очищает замедление и дает Стойкость на 2с."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createCourierDrone() {
        ItemStack stack = new ItemStack(Items.ENDER_EYE, 1);
        setNameAndLore(stack, "§2§lДрон-Курьер [BETA]", List.of(
            "§8Доставка на базу (ПКМ)",
            "§7Отправляет до 8 ресурсов из инвентаря",
            "§7прямо в командный сундук базы (до 25м)."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createStabilityCrystal() {
        ItemStack stack = new ItemStack(Items.QUARTZ, 1);
        setNameAndLore(stack, "§f§lКристалл Устойчивости [BETA]", List.of(
            "§8Абсолютная стойкость (ПКМ)",
            "§7Дарует полный иммунитет к замедлениям,",
            "§7обездвиживанию и отбрасыванию на §f5 секунд§7."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createCamouflagingSeed() {
        ItemStack stack = new ItemStack(Items.MELON_SEEDS, 1);
        setNameAndLore(stack, "§a§lСемя Маскировки [BETA]", List.of(
            "§8Маскировка (ПКМ)",
            "§7При неподвижности маскирует вас на §f15 сек§7.",
            "§7Движение или атака прерывают маскировку."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createHunterChronometer() {
        ItemStack stack = new ItemStack(Items.CLOCK, 1);
        setNameAndLore(stack, "§b§lХронометр Охотника [BETA]", List.of(
            "§8Тактический скан (ПКМ)",
            "§7Сканирует радиус 12м: отображает вражеские ловушки",
            "§7и длительность щитов на 6 сек.",
            "§8Перезарядка: 25 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createSquadHeart() {
        ItemStack stack = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        setNameAndLore(stack, "§b§lСердце Отряда [BETA]", List.of(
            "§8Аура исцеления (ПКМ)",
            "§7В течение 8 сек пульсирует волной лечения §a2 HP/сек§7",
            "§7всем союзникам в радиусе 6м."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPhoenixEgg() {
        ItemStack stack = new ItemStack(Items.SNIFFER_EGG, 1);
        setNameAndLore(stack, "§6§lЯйцо Феникса [BETA]", List.of(
            "§8Тотем возрождения (ПКМ)",
            "§7Устанавливается на 20 сек.",
            "§7Союзники, погибшие в радиусе 6м, получают Скорость II при возрождении."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRewindSigil() {
        ItemStack stack = new ItemStack(Items.NAME_TAG, 1);
        setNameAndLore(stack, "§d§lПечать Отката [BETA]", List.of(
            "§8Мгновенное очищение (ПКМ)",
            "§7Снимает все отрицательные эффекты,",
            "§7полученные за последние 3 секунды."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createShelterTree() {
        ItemStack stack = new ItemStack(Items.OAK_SAPLING, 1);
        setNameAndLore(stack, "§a§lДрево Убежища [BETA]", List.of(
            "§8Купол убежища (ПКМ)",
            "§7Создает безопасную зону 4м на §f10 сек§7.",
            "§7Союзники внутри получают Регенерацию и Стойкость.",
            "§cВраги могут срубить древо (12 HP)."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createObserverMask() {
        ItemStack stack = new ItemStack(Items.CARVED_PUMPKIN, 1);
        setNameAndLore(stack, "§e§lМаска Наблюдателя [BETA]", List.of(
            "§8Анализ целей (ПКМ)",
            "§7В течение 8 сек показывает точное здоровье",
            "§7и броню всех противников в поле зрения.",
            "§8Перезарядка: 20 сек"
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createPortablePortal() {
        ItemStack stack = new ItemStack(Items.NETHERITE_INGOT, 1);
        setNameAndLore(stack, "§5§lПортативный Портал [BETA]", List.of(
            "§8Парный телепорт (ПКМ)",
            "§71-й клик: создает узел Входа А.",
            "§72-й клик (до 12м): создает узел Выхода B на 10 сек."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createLastStandWard() {
        ItemStack stack = new ItemStack(Items.TOTEM_OF_UNDYING, 1);
        setNameAndLore(stack, "§6§lОберег Последнего Рубежа [BETA]", List.of(
            "§8Защитный тотем (ПКМ)",
            "§7Дарует §680% защиту от отбрасывания §7и §e4 золотых сердца §7на 6 сек."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createRecallBeacon() {
        ItemStack stack = new ItemStack(Items.BEACON, 1);
        setNameAndLore(stack, "§b§lМаяк Возвращения [BETA]", List.of(
            "§8Полевой маяк (ПКМ)",
            "§7Устанавливает маяк на 30 сек.",
            "§7Любой союзник при клике начинает 4-секундный каст телепорта на базу."
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static ItemStack createTacticalSpecItem(Item material, String id) {
        TacticalItemCatalog.ItemSpec spec = TacticalItemCatalog.findById(id);
        if (spec == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(material, 1);
        setNameAndLore(stack, "§e§l" + spec.name(), List.of(
            "§8Тактический предмет [BETA]",
            "§7" + spec.summary()
        ));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    // Batch 2 Tier 1 (Iron)
    public static ItemStack createSoftFeather() { return createTacticalSpecItem(Items.FEATHER, "soft_feather"); }
    public static ItemStack createBandagePack() { return createTacticalSpecItem(Items.PAPER, "bandage_pack"); }
    public static ItemStack createReboundStone() { return createTacticalSpecItem(Items.SLIME_BALL, "rebound_stone"); }
    public static ItemStack createEmergencyBridge() { return createTacticalSpecItem(Items.WHITE_WOOL, "emergency_bridge"); }
    public static ItemStack createSignalFlare() { return createTacticalSpecItem(Items.FIREWORK_ROCKET, "signal_flare"); }
    public static ItemStack createTrackerChalk() { return createTacticalSpecItem(Items.WHITE_DYE, "tracker_chalk"); }
    public static ItemStack createTrapJammer() { return createTacticalSpecItem(Items.SHEARS, "trap_jammer"); }
    public static ItemStack createFoldingShelter() { return createTacticalSpecItem(Items.SHIELD, "folding_shelter"); }
    public static ItemStack createDashTonic() { return createTacticalSpecItem(Items.POTION, "dash_tonic"); }
    public static ItemStack createStickyGel() { return createTacticalSpecItem(Items.HONEY_BOTTLE, "sticky_gel"); }
    public static ItemStack createQuenchPowder() { return createTacticalSpecItem(Items.SUGAR, "quench_powder"); }
    public static ItemStack createCushionPad() { return createTacticalSpecItem(Items.WHITE_CARPET, "cushion_pad"); }
    public static ItemStack createMimicBlock() { return createTacticalSpecItem(Items.STONE, "mimic_block"); }
    public static ItemStack createResourceCollector() { return createTacticalSpecItem(Items.HOPPER, "resource_collector"); }
    public static ItemStack createSpringTrap() { return createTacticalSpecItem(Items.PISTON, "spring_trap"); }

    // Batch 2 Tier 2 (Gold)
    public static ItemStack createTrackerDart() { return createTacticalSpecItem(Items.ARROW, "tracker_dart"); }
    public static ItemStack createDisruptionNet() { return createTacticalSpecItem(Items.COBWEB, "disruption_net"); }
    public static ItemStack createFalseSiren() { return createTacticalSpecItem(Items.BELL, "false_siren"); }
    public static ItemStack createCorrosiveFlask() { return createTacticalSpecItem(Items.SPLASH_POTION, "corrosive_flask"); }
    public static ItemStack createSmokeTag() { return createTacticalSpecItem(Items.GUNPOWDER, "smoke_tag"); }
    public static ItemStack createBridgeCutter() { return createTacticalSpecItem(Items.SHEARS, "bridge_cutter"); }
    public static ItemStack createPainBolt() { return createTacticalSpecItem(Items.SPECTRAL_ARROW, "pain_bolt"); }
    public static ItemStack createEchoBeacon() { return createTacticalSpecItem(Items.ECHO_SHARD, "echo_beacon"); }
    public static ItemStack createAntiPortalWard() { return createTacticalSpecItem(Items.ENDER_EYE, "anti_portal_ward"); }
    public static ItemStack createIllusoryRunner() { return createTacticalSpecItem(Items.ARMOR_STAND, "illusory_runner"); }
    public static ItemStack createNoiseCapsule() { return createTacticalSpecItem(Items.NOTE_BLOCK, "noise_capsule"); }
    public static ItemStack createTrailObscurer() { return createTacticalSpecItem(Items.INK_SAC, "trail_obscurer"); }
    public static ItemStack createRescueRope() { return createTacticalSpecItem(Items.LEAD, "rescue_rope"); }
    public static ItemStack createTripwireAlarm() { return createTacticalSpecItem(Items.TRIPWIRE_HOOK, "tripwire_alarm"); }
    public static ItemStack createPurifyingCapsule() { return createTacticalSpecItem(Items.MILK_BUCKET, "purifying_capsule"); }

    // Batch 2 Tier 3 (Diamond)
    public static ItemStack createGravityWedge() { return createTacticalSpecItem(Items.ANVIL, "gravity_wedge"); }
    public static ItemStack createPrismaticShield() { return createTacticalSpecItem(Items.PRISMARINE_SHARD, "prismatic_shield"); }
    public static ItemStack createRevelationPulse() { return createTacticalSpecItem(Items.GLOW_INK_SAC, "revelation_pulse"); }
    public static ItemStack createAnchorMine() { return createTacticalSpecItem(Items.HEAVY_WEIGHTED_PRESSURE_PLATE, "anchor_mine"); }
    public static ItemStack createSeismicCharge() { return createTacticalSpecItem(Items.FIRE_CHARGE, "seismic_charge"); }
    public static ItemStack createResistanceStandard() { return createTacticalSpecItem(Items.WHITE_BANNER, "resistance_standard"); }
    public static ItemStack createPhaseCloak() { return createTacticalSpecItem(Items.PHANTOM_MEMBRANE, "phase_cloak"); }
    public static ItemStack createKineticBoots() { return createTacticalSpecItem(Items.IRON_BOOTS, "kinetic_boots"); }
    public static ItemStack createSplittingOrb() { return createTacticalSpecItem(Items.MAGMA_CREAM, "splitting_orb"); }
    public static ItemStack createStabilizerBeacon() { return createTacticalSpecItem(Items.CONDUIT, "stabilizer_beacon"); }
    public static ItemStack createSapperPulse() { return createTacticalSpecItem(Items.REDSTONE_TORCH, "sapper_pulse"); }
    public static ItemStack createInsuranceCapsule() { return createTacticalSpecItem(Items.ENDER_CHEST, "insurance_capsule"); }
    public static ItemStack createReversalRune() { return createTacticalSpecItem(Items.ENCHANTED_BOOK, "reversal_rune"); }
    public static ItemStack createVulnerabilityPulse() { return createTacticalSpecItem(Items.FERMENTED_SPIDER_EYE, "vulnerability_pulse"); }
    public static ItemStack createAdrenalineInjector() { return createTacticalSpecItem(Items.BLAZE_POWDER, "adrenaline_injector"); }

    // Batch 2 Tier 4 (Emerald)
    public static ItemStack createRetributionCrystal() { return createTacticalSpecItem(Items.NETHER_STAR, "retribution_crystal"); }
    public static ItemStack createEagleCommand() { return createTacticalSpecItem(Items.SPYGLASS, "eagle_command"); }
    public static ItemStack createUnityStandard() { return createTacticalSpecItem(Items.YELLOW_BANNER, "unity_standard"); }
    public static ItemStack createLastStepWard() { return createTacticalSpecItem(Items.TOTEM_OF_UNDYING, "last_step_ward"); }
    public static ItemStack createNullFieldPrism() { return createTacticalSpecItem(Items.SEA_LANTERN, "null_field_prism"); }
    public static ItemStack createStormCore() { return createTacticalSpecItem(Items.LIGHTNING_ROD, "storm_core"); }
    public static ItemStack createDistantRift() { return createTacticalSpecItem(Items.CHORUS_FRUIT, "distant_rift"); }
    public static ItemStack createSupplyGenerator() { return createTacticalSpecItem(Items.DISPENSER, "supply_generator"); }
    public static ItemStack createFortificationTotem() { return createTacticalSpecItem(Items.OBSIDIAN, "fortification_totem"); }
    public static ItemStack createInterceptionPrism() { return createTacticalSpecItem(Items.END_ROD, "interception_prism"); }
    public static ItemStack createHunterSwarm() { return createTacticalSpecItem(Items.BEE_NEST, "hunter_swarm"); }
    public static ItemStack createTrapNeutralizer() { return createTacticalSpecItem(Items.REDSTONE_LAMP, "trap_neutralizer"); }
    public static ItemStack createGravityCore() { return createTacticalSpecItem(Items.LODESTONE, "gravity_core"); }
    public static ItemStack createBreachBrand() { return createTacticalSpecItem(Items.DIAMOND_PICKAXE, "breach_brand"); }
    public static ItemStack createCooldownCrystal() { return createTacticalSpecItem(Items.AMETHYST_CLUSTER, "cooldown_crystal"); }

    public static boolean isLockedItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String name = stack.getName().getString();
        return name.contains("Свиток Возвращения") || name.contains("Ядро Глифа") || name.contains("Зафиксировано");
    }

    public static boolean isTacticalItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String name = stack.getName().getString();
        if (name.contains("[BETA]")) return true;
        Item item = stack.getItem();
        if (item == Items.SNOWBALL && (name.contains("Ледяная") || name.contains("Frost"))) return true;
        if (item == Items.EGG && (name.contains("Светошумовая") || name.contains("Flashbang"))) return true;
        if (item == Items.ENDER_PEARL && (name.contains("Вортекс") || name.contains("Vortex"))) return true;
        if (item == Items.FISHING_ROD && name.contains("Крюк")) return true;
        if (item == Items.AMETHYST_SHARD && name.contains("Оберег")) return true;
        if (item == Items.FIREWORK_STAR && (name.contains("Дымовая") || name.contains("Второго Дыхания"))) return true;
        if (item == Items.GLOWSTONE_DUST && name.contains("Пыль")) return true;
        if (item == Items.SPLASH_POTION && (name.contains("Огнесмесь") || name.contains("Молотов") || name.contains("Смолой"))) return true;
        if (item == Items.BREEZE_ROD && (name.contains("Купол") || name.contains("Репульсор"))) return true;
        if (item == Items.MACE && name.contains("Сейсмический")) return true;
        if (item == Items.GOLDEN_AXE && name.contains("Громовой")) return true;
        if (item == Items.FEATHER && name.contains("Глайдер")) return true;
        if (item == Items.ECHO_SHARD && (name.contains("Теневой") || name.contains("Безмолвия"))) return true;
        if (item == Items.PRISMARINE_CRYSTALS && name.contains("ЭМИ")) return true;
        if (item == Items.PHANTOM_MEMBRANE && name.contains("Приманка")) return true;
        if (item == Items.TOTEM_OF_UNDYING && (name.contains("Тотем") || name.contains("Рубежа"))) return true;
        if (item == Items.HEART_OF_THE_SEA && (name.contains("Обменник") || name.contains("Сердце"))) return true;
        if (item == Items.CHAIN && name.contains("Крюк")) return true;
        if (item == Items.IRON_NUGGET && name.contains("Чакра")) return true;
        if (item == Items.LEAD && name.contains("Зиплайн")) return true;
        if (item == Items.REDSTONE_TORCH && name.contains("Орбитальный")) return true;
        if (item == Items.POTION && (name.contains("Берсерка") || name.contains("Шага"))) return true;
        if (name.contains("Маяк") || name.contains("Детонатор")) return true;
        if (item == Items.TNT && name.contains("C4")) return true;
        if ((item == Items.HEAVY_WEIGHTED_PRESSURE_PLATE || item == Items.MOSS_CARPET || item == Items.GRAY_CARPET) && name.contains("Мина")) return true;
        if (item == Items.BELL && (name.contains("Сигнализация") || name.contains("Колокол"))) return true;
        if (item == Items.COBWEB && name.contains("Растяжка")) return true;
        if (item == Items.HEAVY_WEIGHTED_PRESSURE_PLATE && name.contains("Капкан")) return true;
        if (item == Items.WHEAT_SEEDS && name.contains("Возвращения")) return true;
        if (item == Items.GLOW_BERRIES && name.contains("Светлячок")) return true;
        if (item == Items.LEATHER && name.contains("Заплатка")) return true;
        if (item == Items.BROWN_MUSHROOM && name.contains("Бодрости")) return true;
        if (item == Items.COMPASS && name.contains("Следа")) return true;
        if (item == Items.FLINT && name.contains("Якоря")) return true;
        if (item == Items.BRICK && name.contains("Баррикада")) return true;
        if (item == Items.FERMENTED_SPIDER_EYE && name.contains("Сапёр")) return true;
        if (item == Items.CLOCK && (name.contains("Часы") || name.contains("Хронометр"))) return true;
        if (item == Items.GLASS && name.contains("Отвода")) return true;
        if (item == Items.SWEET_BERRIES && name.contains("Шипов")) return true;
        if (item == Items.MUSIC_DISC_13 && name.contains("Магнитный")) return true;
        if (item == Items.SHIELD && name.contains("Барьер")) return true;
        if (item == Items.SOUL_LANTERN && name.contains("Фонарь")) return true;
        if (item == Items.COPPER_INGOT && name.contains("Разрядный")) return true;
        if (item == Items.POPPY && name.contains("Шанса")) return true;
        if (item == Items.ENDER_EYE && name.contains("Курьер")) return true;
        if (item == Items.QUARTZ && name.contains("Устойчивости")) return true;
        if (item == Items.MELON_SEEDS && name.contains("Маскировки")) return true;
        if (item == Items.SNIFFER_EGG && name.contains("Феникса")) return true;
        if (item == Items.NAME_TAG && name.contains("Отката")) return true;
        if (item == Items.OAK_SAPLING && name.contains("Убежища")) return true;
        if (item == Items.CARVED_PUMPKIN && name.contains("Наблюдателя")) return true;
        if (item == Items.NETHERITE_INGOT && name.contains("Портал")) return true;
        return false;
    }

    private static void setNameAndLore(ItemStack stack, String name, List<String> loreLines) {
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name));
        List<Text> textList = new ArrayList<>();
        for (String line : loreLines) {
            textList.add(Text.literal(line));
        }
        stack.set(DataComponentTypes.LORE, new LoreComponent(textList));
    }

    // ---------------------------------------------------------
    // In-game Action Handlers
    // ---------------------------------------------------------

    /**
     * Executes Frost Bomb explosion: extinguishes fire/lava, freezes floor, freezes enemies.
     */
    public void handleFrostBombImpact(ServerWorld world, double x, double y, double z, ServerPlayerEntity thrower) {
        UUID throwerId = thrower != null ? thrower.getUuid() : null;

        // 1. Extinguish fire and freeze water/lava in 4-block radius
        BlockPos center = BlockPos.ofFloored(x, y, z);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx*dx + dy*dy + dz*dz <= 12) {
                        BlockPos p = center.add(dx, dy, dz);
                        var state = world.getBlockState(p);
                        if (state.isOf(Blocks.FIRE) || state.isOf(Blocks.SOUL_FIRE)) {
                            world.setBlockState(p, Blocks.AIR.getDefaultState());
                        } else if (state.isOf(Blocks.LAVA)) {
                            world.setBlockState(p, Blocks.OBSIDIAN.getDefaultState());
                        } else if (state.isOf(Blocks.WATER)) {
                            world.setBlockState(p, Blocks.FROSTED_ICE.getDefaultState());
                        }
                    }
                }
            }
        }

        // 2. Freeze enemies in 4.5m
        Box box = new Box(x - 4.5, y - 2.5, z - 4.5, x + 4.5, y + 2.5, z + 4.5);
        for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, target.getUuid())) {
                target.setFrozenTicks(160); // 8 seconds of frostbite freezing effect
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, false, true));
                target.sendMessage(Text.literal("§b❄ Вас заморозило Ледяной Бомбой!"), true);
            }
        }

        world.spawnParticles(ParticleTypes.SNOWFLAKE, x, y + 0.5, z, 50, 1.2, 0.8, 1.2, 0.05);
        world.spawnParticles(ParticleTypes.ITEM_SNOWBALL, x, y + 0.5, z, 20, 0.6, 0.6, 0.6, 0.1);
        if (adapter != null) {
            adapter.playSound("block.powder_snow.break", 1.4f, 0.8f);
            adapter.playSound("block.glass.break", 1.0f, 1.4f);
        }
    }

    /**
     * Executes Dust Arrow / Dust Powder hit: glows enemies in 18m radius (like Dota 2 Dust of Appearance).
     * Does NOT remove invisibility, but glows all enemies and slows invisible enemies by 20%.
     */
    public void handleDustArrowImpact(ServerWorld world, double x, double y, double z, ServerPlayerEntity shooter) {
        UUID shooterId = shooter != null ? shooter.getUuid() : null;

        Box box = new Box(x - 18.0, y - 8.0, z - 18.0, x + 18.0, y + 8.0, z + 18.0);
        int revealedCount = 0;

        for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            if (shooterId == null || teamManager == null || !teamManager.areTeammates(shooterId, target.getUuid())) {
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 240, 0, false, true));
                if (target.hasStatusEffect(StatusEffects.INVISIBILITY)) {
                    target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 160, 0, false, true)); // 20% slow for 8s
                    target.sendMessage(Text.literal("§e👁 Дасты подсветили ваш силуэт и замедлили на 20%!"), true);
                } else {
                    target.sendMessage(Text.literal("§e👁 Дасты подсветили вас на 12 секунд!"), true);
                }
                revealedCount++;
            }
        }

        // Golden glowing dust ring
        world.spawnParticles(ParticleTypes.GLOW, x, y + 0.5, z, 70, 3.0, 1.2, 3.0, 0.05);
        world.spawnParticles(new DustParticleEffect(new Vector3f(1.0f, 0.85f, 0.1f), 1.6f), x, y + 1.0, z, 50, 2.5, 0.8, 2.5, 0);

        world.playSound(null, x, y, z, SoundEvents.ENTITY_ILLUSIONER_PREPARE_BLINDNESS, SoundCategory.PLAYERS, 1.4f, 1.1f);
        if (shooter != null) {
            shooter.sendMessage(Text.literal("§e[Дасты] Раскрыто врагов в области: §f" + revealedCount), true);
        }
    }

    /**
     * Uses standalone Dust of Appearance (Right-click): 18m radius glow + slow on invisible units.
     */
    public void useDust(ServerPlayerEntity user) {
        ServerWorld world = user.getServerWorld();
        handleDustArrowImpact(world, user.getX(), user.getY(), user.getZ(), user);
    }

    /**
     * Dispels positive buffs on an invisible player when hit by an arrow.
     */
    public boolean dispelPositiveBuffs(ServerPlayerEntity victim) {
        List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect>> buffs = List.of(
            StatusEffects.SPEED,
            StatusEffects.STRENGTH,
            StatusEffects.REGENERATION,
            StatusEffects.RESISTANCE,
            StatusEffects.ABSORPTION,
            StatusEffects.FIRE_RESISTANCE,
            StatusEffects.JUMP_BOOST,
            StatusEffects.HASTE
        );
        boolean dispelled = false;
        for (var buff : buffs) {
            if (victim.hasStatusEffect(buff)) {
                victim.removeStatusEffect(buff);
                dispelled = true;
            }
        }
        if (dispelled) {
            victim.sendMessage(Text.literal("§c🏹 Попадание стрелы развеяло ваши усиливающие баффы!"), true);
            victim.getServerWorld().spawnParticles(ParticleTypes.ENCHANTED_HIT, victim.getX(), victim.getY() + 1.0, victim.getZ(), 25, 0.4, 0.4, 0.4, 0.1);
            victim.getServerWorld().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.ENTITY_SPLASH_POTION_BREAK, SoundCategory.PLAYERS, 1.2f, 1.4f);
        }
        return dispelled;
    }

    /**
     * Executes Smoke Canister explosion: creates smoke cloud and grants tactical invisibility to allies within 6m.
     */
    public void handleSmokeCanisterImpact(ServerWorld world, double x, double y, double z) {
        handleSmokeCanisterImpact(world, x, y, z, null);
    }

    public void handleSmokeCanisterImpact(ServerWorld world, double x, double y, double z, ServerPlayerEntity user) {
        Vec3d center = new Vec3d(x, y, z);
        activeSmokeZones.add(new ActiveSmokeZone(center));

        world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.5, z, 80, 2.5, 1.0, 2.5, 0.03);
        world.spawnParticles(ParticleTypes.SQUID_INK, x, y + 0.5, z, 25, 1.5, 0.5, 1.5, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.8f, 1.4f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 1.2f, 0.8f);

        UUID userId = user != null ? user.getUuid() : null;
        Box box = new Box(x - 6.0, y - 3.0, z - 6.0, x + 6.0, y + 4.0, z + 6.0);
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;

        for (ServerPlayerEntity ally : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            boolean isAlly = (userId == null) || (ally.getUuid().equals(userId)) ||
                    (teamManager != null && teamManager.areTeammates(userId, ally.getUuid()));
            if (isAlly) {
                ally.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 1000000, 0, false, true)); // Indefinite tactical invisibility
                ally.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 100, 0, false, true)); // 5s Speed I
                smokeInvisPlayers.put(ally.getUuid(), Long.MAX_VALUE);
                ally.sendMessage(Text.literal("§8☁ [Дымовая Завеса] Вы получили тактическую невидимость! Спадет при использовании предмета, атаке, дастах или сближении с врагом."), true);
            }
        }
    }

    public void breakTacticalInvisibility(ServerPlayerEntity player, String reason) {
        if (player == null) return;
        boolean wasInvis = smokeInvisPlayers.remove(player.getUuid()) != null || player.hasStatusEffect(StatusEffects.INVISIBILITY);
        if (wasInvis) {
            player.removeStatusEffect(StatusEffects.INVISIBILITY);
            if (reason != null && !reason.isBlank()) {
                player.sendMessage(Text.literal(reason), true);
            }
            ServerWorld world = player.getServerWorld();
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1.0f, 1.5f);
            world.spawnParticles(ParticleTypes.POOF, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.5, 0.3, 0.05);
        }
    }

    /**
     * Executes Flashbang impact: blinds enemies in 6m looking towards explosion.
     */
    public void handleFlashbangImpact(ServerWorld world, double x, double y, double z) {
        Box box = new Box(x - 6.0, y - 4.0, z - 6.0, x + 6.0, y + 4.0, z + 6.0);
        Vec3d blastPos = new Vec3d(x, y, z);

        for (ServerPlayerEntity target : world.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            Vec3d diff = blastPos.subtract(target.getEyePos());
            if (diff.lengthSquared() > 1e-4) {
                Vec3d toBlast = diff.normalize();
                Vec3d look = target.getRotationVec(1.0f);

                // If player is looking roughly towards the blast (dot product > 0.25) and not blocking with shield
                if (look.dotProduct(toBlast) > 0.25 && !target.isBlocking()) {
                    target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 60, 0, false, true));
                    target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, false, true));
                    target.sendMessage(Text.literal("§e💥 Вы ослеплены светошумовой гранатой!"), true);
                }
            }
        }

        world.spawnParticles(ParticleTypes.EXPLOSION, x, y + 0.5, z, 3, 0.4, 0.2, 0.4, 0.05);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 1.0, z, 30, 0.8, 0.8, 0.8, 0.1);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.2f, 1.4f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 1.0f, 1.8f);
    }

    /**
     * Executes Vortex Grenade impact: spawns continuous Black Hole for 3.5s (70 ticks).
     */
    public void handleVortexGrenadeImpact(ServerWorld world, double x, double y, double z, ServerPlayerEntity thrower) {
        UUID throwerId = thrower != null ? thrower.getUuid() : null;
        Vec3d center = new Vec3d(x, y, z);
        activeBlackHoles.add(new ActiveBlackHole(center, throwerId));

        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1.0, z, 50, 2.0, 1.0, 2.0, 0.2);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 1.5f, 0.9f);
    }

    /**
     * Executes Fire Flask impact: creates sticky Greek fire zone 4x4 for 7 seconds.
     */
    public void handleFireFlaskImpact(ServerWorld world, double x, double y, double z) {
        handleFireFlaskImpact(world, x, y, z, null);
    }

    public void handleFireFlaskImpact(ServerWorld world, double x, double y, double z, ServerPlayerEntity thrower) {
        BlockPos center = BlockPos.ofFloored(x, y, z);
        ActiveFireZone zone = new ActiveFireZone(center, thrower != null ? thrower.getUuid() : null);
        activeFireZones.add(zone);

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx * dx + dz * dz <= 6) {
                    for (int dy = 2; dy >= -2; dy--) {
                        BlockPos check = center.add(dx, dy, dz);
                        if (world.getBlockState(check).isAir() && !world.getBlockState(check.down()).isAir() && !world.getBlockState(check.down()).isLiquid()) {
                            world.setBlockState(check, Blocks.FIRE.getDefaultState());
                            zone.placedFireBlocks.add(check);
                            break;
                        }
                    }
                }
            }
        }

        world.spawnParticles(ParticleTypes.FLAME, x, y + 0.5, z, 70, 1.8, 0.5, 1.8, 0.05);
        world.spawnParticles(ParticleTypes.LAVA, x, y + 0.5, z, 20, 1.0, 0.5, 1.0, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ITEM_FIRECHARGE_USE, SoundCategory.PLAYERS, 1.5f, 0.8f);
    }

    /**
     * Executes Scaffold Pod impact: deploys 8 vertical scaffolding blocks.
     */
    public void handleScaffoldPodImpact(ServerWorld world, double x, double y, double z) {
        BlockPos start = BlockPos.ofFloored(x, y, z);
        for (int dy = 0; dy < 8; dy++) {
            BlockPos p = start.up(dy);
            if (world.getBlockState(p).isAir() || world.getBlockState(p).isLiquid()) {
                world.setBlockState(p, Blocks.SCAFFOLDING.getDefaultState());
            }
        }
        world.spawnParticles(ParticleTypes.POOF, x, y + 2.0, z, 15, 0.3, 1.5, 0.3, 0.05);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_SCAFFOLDING_PLACE, SoundCategory.BLOCKS, 1.2f, 1.0f);
    }

    /**
     * Activates Thorn/Parry Ward on right click (9.0s active thorns shield).
     */
    public boolean activateParryWard(ServerPlayerEntity player) {
        UUID uuid = player.getUuid();
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;

        Long lastUsed = parryCooldowns.get(uuid);
        if (lastUsed != null && (currentTick - lastUsed) < 500) { // 25 seconds CD (500 ticks)
            int remSec = (int) ((500 - (currentTick - lastUsed) + 19) / 20);
            player.sendMessage(Text.literal("§c⏳ Шипастый оберег перезаряжается! Осталось: §e" + remSec + "с"), true);
            return false;
        }

        parryCooldowns.put(uuid, currentTick);
        activeParryUntilTick.put(uuid, currentTick + 180); // 9.0 seconds (180 ticks) active thorns window

        player.sendMessage(Text.literal("§4🌹 [Шипастый Оберег] Щит терновника активен (9.0с)! Отражает 80% входящего урона во врагов."), true);
        player.getServerWorld().spawnParticles(ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
        player.getServerWorld().spawnParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.6, 0.6, 0.6, 0.05);
        player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANT_THORNS_HIT, SoundCategory.PLAYERS, 1.6f, 1.2f);
        return true;
    }

    /**
     * Checks if player has active thorn ward, and reflects 80% of incoming damage back to attacker.
     */
    public boolean checkAndReflectParryDamage(ServerPlayerEntity victim, LivingEntity attacker, float incomingDamage) {
        UUID victimId = victim.getUuid();
        Long parryExpiry = activeParryUntilTick.get(victimId);
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;

        if (parryExpiry != null && currentTick <= parryExpiry) {
            float reflected = Math.max(1.0f, incomingDamage * 0.8f);
            if (attacker != null) {
                attacker.damage(victim.getServerWorld().getDamageSources().thorns(victim), reflected);
                double dx = attacker.getX() - victim.getX();
                double dz = attacker.getZ() - victim.getZ();
                attacker.takeKnockback(0.4, -dx, -dz);
                attacker.sendMessage(Text.literal(String.format("§4🌹 Шипы оберега вернули вам 80%% урона (-%.1f HP)!", reflected)));
            }

            victim.sendMessage(Text.literal(String.format("§4🌹 [Шипы] Отражено 80%% урона во врага (-%.1f HP)!", reflected)), true);
            victim.getServerWorld().spawnParticles(ParticleTypes.DAMAGE_INDICATOR, victim.getX(), victim.getY() + 1.0, victim.getZ(), 10, 0.4, 0.4, 0.4, 0.05);
            victim.getServerWorld().spawnParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.0, victim.getZ(), 10, 0.3, 0.3, 0.3, 0.08);
            victim.getServerWorld().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.ENCHANT_THORNS_HIT, SoundCategory.PLAYERS, 1.4f, 1.2f);
            victim.getServerWorld().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, SoundCategory.PLAYERS, 1.2f, 0.8f);
            return false; // Thorns reflect damage, victim takes hit normally
        }
        return false;
    }

    public boolean tryGrapple(ServerPlayerEntity spe, ItemStack held) {
        HitResult hit = spe.raycast(18.0, 0.0f, false);
        Vec3d targetPos = null;
        if (hit.getType() == HitResult.Type.BLOCK) {
            targetPos = hit.getPos();
        } else if (spe.fishHook != null) {
            targetPos = spe.fishHook.getPos();
            spe.fishHook.discard();
            spe.fishHook = null;
        }

        if (targetPos != null) {
            Vec3d diff = targetPos.subtract(spe.getPos());
            double dist = diff.length();
            if (dist > 1.2 && dist <= 25.0) {
                Vec3d dir = diff.normalize();
                double strength = Math.min(2.2, 0.9 + dist * 0.06);
                spe.setVelocity(dir.x * strength, Math.max(0.48, dir.y * strength + 0.35), dir.z * strength);
                spe.velocityModified = true;
                spe.fallDistance = 0f;

                ServerWorld sw = spe.getServerWorld();
                for (double step = 0; step < dist; step += 0.5) {
                    Vec3d pt = spe.getEyePos().add(dir.multiply(step));
                    sw.spawnParticles(ParticleTypes.CRIT, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
                }
                sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 1.2f, 1.8f);
                sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                        SoundEvents.ENTITY_FISHING_BOBBER_RETRIEVE, SoundCategory.PLAYERS, 1.0f, 1.4f);

                held.damage(8, sw, spe, item -> {});
                spe.sendMessage(Text.literal("§6🪝 [Крюк-кошка] Зацеп и подтягивание!"), true);
                return true;
            }
        }
        return false;
    }

    public void trackThrown(Entity entity, ThrownType type, UUID throwerUuid) {
        activeThrownList.add(new ActiveThrown(entity, type, throwerUuid));
    }

    public void trackArrow(PersistentProjectileEntity arrow, ArrowType type, UUID shooterUuid) {
        activeArrows.add(new ActiveArrow(arrow, type, shooterUuid));
    }

    public boolean isDecayArrow(PersistentProjectileEntity arrow) {
        for (ActiveArrow aa : activeArrows) {
            if (aa.entity == arrow && aa.type == ArrowType.DECAY) {
                return true;
            }
        }
        return false;
    }

    public void applyDecayEffect(ServerPlayerEntity victim, ServerPlayerEntity shooter) {
        victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 100, 1, false, true));
        victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 0, false, true));
        victim.sendMessage(Text.literal("§8☠ Стрела Разложения поразила вас! Регенерация подавлена!"), true);
        if (shooter != null) {
            shooter.sendMessage(Text.literal("§8[Разложение] Цель поражена анти-хил стрелой!"), true);
        }
    }

    public void deployC4(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        world.setBlockState(pos, Blocks.TNT.getDefaultState());
        activeC4Charges.put(pos, new ActiveC4(pos, placer.getUuid()));
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.BLOCKS, 1.5f, 1.0f);
        placer.sendMessage(Text.literal("§c💣 Пробивной заряд C4 установлен на стену! (Взрыв через 5 секунд)"), true);
    }

    public boolean isC4(BlockPos pos) {
        return activeC4Charges.containsKey(pos);
    }

    public boolean defuseC4(World world, BlockPos pos, PlayerEntity player) {
        ActiveC4 c4 = activeC4Charges.remove(pos);
        if (c4 != null) {
            world.setBlockState(pos, Blocks.AIR.getDefaultState());
            if (world instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 15, 0.3, 0.3, 0.3, 0.05);
                sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 1.2f, 1.0f);
            }
            player.sendMessage(Text.literal("§a✔ Заряд C4 успешно обезврежен!"), true);
            return true;
        }
        return false;
    }

    public void detonateC4(ServerWorld sw, BlockPos center) {
        sw.setBlockState(center, Blocks.AIR.getDefaultState());

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    var bs = sw.getBlockState(p);
                    if (!bs.isAir() && bs.getBlock() != Blocks.BEDROCK && bs.getBlock() != Blocks.BARRIER) {
                        sw.breakBlock(p, false);
                    }
                }
            }
        }

        sw.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, 1, 0, 0, 0, 0);
        sw.playSound(null, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.BLOCKS, 2.0f, 0.8f);

        Box blastBox = new Box(center).expand(4.0);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, blastBox, p -> p.isAlive() && !p.isSpectator())) {
            victim.damage(sw.getDamageSources().explosion(null, null), 16.0f);
            Vec3d knock = victim.getPos().subtract(center.toCenterPos()).normalize().multiply(1.2);
            victim.addVelocity(knock.x, 0.4, knock.z);
            victim.velocityModified = true;
        }
    }

    public void deployLandmine(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(placer.getUuid()) != null ? teamManager.getPlayerTeam(placer.getUuid()).getId() : null) : null;
        var below = world.getBlockState(pos.down());
        if (below.isOf(Blocks.GRASS_BLOCK) || below.isOf(Blocks.DIRT) || below.isOf(Blocks.MOSS_BLOCK)) {
            world.setBlockState(pos, Blocks.MOSS_CARPET.getDefaultState());
        } else {
            world.setBlockState(pos, Blocks.GRAY_CARPET.getDefaultState());
        }
        activeLandmines.put(pos, new ActiveLandmine(pos, placer.getUuid(), teamId));
    }

    public boolean isLandmine(BlockPos pos) {
        return activeLandmines.containsKey(pos);
    }

    public void detonateLandmine(ServerWorld sw, BlockPos pos) {
        sw.setBlockState(pos, Blocks.AIR.getDefaultState());
        sw.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 1, 0, 0, 0, 0);
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5,
                SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.BLOCKS, 1.8f, 1.0f);

        Box blastBox = new Box(pos).expand(2.8, 2.0, 2.8);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, blastBox, p -> p.isAlive() && !p.isSpectator())) {
            victim.damage(sw.getDamageSources().explosion(null, null), 14.0f);
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, false, true));
            victim.sendMessage(Text.literal("§c💥 Вы наступили на скрытую противопехотную мину!"), true);
        }
    }

    public void deployAlarmTrap(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(placer.getUuid()) != null ? teamManager.getPlayerTeam(placer.getUuid()).getId() : null) : null;
        world.setBlockState(pos, Blocks.TRIPWIRE_HOOK.getDefaultState());
        activeAlarmTraps.put(pos, new ActiveAlarmTrap(pos, placer.getUuid(), teamId));
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_TRIPWIRE_ATTACH, SoundCategory.BLOCKS, 1.2f, 1.0f);
        placer.sendMessage(Text.literal("§e🚨 Сигнализация установлена! Оповестит при приближении врага на 4м."), true);
    }

    public void deployWebSnare(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(placer.getUuid()) != null ? teamManager.getPlayerTeam(placer.getUuid()).getId() : null) : null;
        world.setBlockState(pos, Blocks.TRIPWIRE.getDefaultState());
        activeWebSnares.put(pos, new ActiveWebSnare(pos, placer.getUuid(), teamId));
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.BLOCKS, 1.2f, 1.2f);
        placer.sendMessage(Text.literal("§f🕸 Паутинная растяжка установлена! Замедлит наступившего врага."), true);
    }

    public void deployThornTrap(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(placer.getUuid()) != null ? teamManager.getPlayerTeam(placer.getUuid()).getId() : null) : null;
        var below = world.getBlockState(pos.down());
        if (below.isOf(Blocks.GRASS_BLOCK) || below.isOf(Blocks.DIRT) || below.isOf(Blocks.MOSS_BLOCK)) {
            world.setBlockState(pos, Blocks.MOSS_CARPET.getDefaultState());
        } else if (below.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || below.isIn(net.minecraft.registry.tag.BlockTags.PLANKS)) {
            world.setBlockState(pos, Blocks.OAK_PRESSURE_PLATE.getDefaultState());
        } else if (below.isOf(Blocks.STONE) || below.isOf(Blocks.COBBLESTONE) || below.isOf(Blocks.DEEPSLATE)) {
            world.setBlockState(pos, Blocks.STONE_PRESSURE_PLATE.getDefaultState());
        } else {
            world.setBlockState(pos, Blocks.LIGHT_GRAY_CARPET.getDefaultState());
        }
        activeThornTraps.put(pos, new ActiveThornTrap(pos, placer.getUuid(), teamId));
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_ANVIL_USE, SoundCategory.BLOCKS, 0.7f, 1.6f);
        placer.sendMessage(Text.literal("§7⚙ Замаскированный капкан взведен! Обездвижит наступившего нарушителя."), true);
    }

    public void deployLaunchPad(ServerWorld world, BlockPos pos, ServerPlayerEntity placer) {
        world.setBlockState(pos, Blocks.SLIME_BLOCK.getDefaultState());
        activeLaunchPads.add(pos);
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_SLIME_BLOCK_PLACE, SoundCategory.BLOCKS, 1.2f, 1.0f);
        placer.sendMessage(Text.literal("§a💨 Штурмовой батут установлен! Наступите для запуска."), true);
    }

    public boolean isLaunchPad(BlockPos pos) {
        return activeLaunchPads.contains(pos);
    }

    public boolean trySeismicSlam(ServerPlayerEntity spe, ItemStack held) {
        UUID uuid = spe.getUuid();
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        Long lastUsed = seismicCooldowns.get(uuid);
        if (lastUsed != null && (currentTick - lastUsed) < 600) { // 30s CD
            int remSec = (int) ((600 - (currentTick - lastUsed) + 19) / 20);
            spe.sendMessage(Text.literal("§c⏳ Сейсмический молот перезаряжается! Осталось: §e" + remSec + "с"), true);
            return false;
        }

        seismicCooldowns.put(uuid, currentTick);
        ServerWorld sw = spe.getServerWorld();
        Vec3d look = spe.getRotationVec(1.0f);
        Vec3d start = spe.getPos();

        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ITEM_MACE_SMASH_GROUND_HEAVY, SoundCategory.PLAYERS, 1.8f, 0.8f);
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.0f, 1.6f);

        for (double d = 1.0; d <= 8.0; d += 1.0) {
            double cx = start.x + look.x * d;
            double cz = start.z + look.z * d;
            sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, cx, start.y + 0.2, cz, 4, 0.3, 0.1, 0.3, 0.02);
            sw.spawnParticles(ParticleTypes.CRIT, cx, start.y + 0.3, cz, 3, 0.2, 0.2, 0.2, 0.05);
        }

        Box coneBox = spe.getBoundingBox().expand(look.x * 8.0, 2.0, look.z * 8.0).expand(2.5, 1.0, 2.5);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, coneBox, p -> p.isAlive() && !p.isSpectator())) {
            if (victim.getUuid().equals(uuid)) continue;
            if (teamManager == null || !teamManager.areTeammates(uuid, victim.getUuid())) {
                victim.damage(sw.getDamageSources().playerAttack(spe), 6.0f);
                victim.addVelocity(0, 0.7, 0);
                victim.velocityModified = true;
                victim.getItemCooldownManager().set(Items.SHIELD, 60); // 3s shield disable
                victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, false, true));
                victim.sendMessage(Text.literal("§c💥 Сейсмический удар сбил ваш щит на 3 секунды!"), true);
            }
        }

        spe.sendMessage(Text.literal("§6🔨 [Сейсмический Молот] Ударная волна сокрушила врагов!"), true);
        return true;
    }

    public boolean activateWindDome(ServerPlayerEntity spe) {
        activeWindDomes.add(new ActiveWindDome(spe.getPos(), spe.getUuid()));
        ServerWorld sw = spe.getServerWorld();
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ENTITY_BREEZE_WIND_BURST.value(), SoundCategory.PLAYERS, 1.5f, 1.0f);
        spe.sendMessage(Text.literal("§b💨 [Купол Ветров] Защитная сфера 6м следует за вами на 8 секунд!"), true);
        return true;
    }

    public boolean tryThunderMaul(ServerPlayerEntity spe) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d center = spe.getPos();
        UUID uuid = spe.getUuid();

        sw.playSound(null, center.x, center.y, center.z,
                SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.8f, 1.0f);
        sw.playSound(null, center.x, center.y, center.z,
                SoundEvents.ITEM_MACE_SMASH_GROUND_HEAVY, SoundCategory.PLAYERS, 1.5f, 0.8f);

        sw.spawnParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.5, center.z, 2, 0.2, 0.2, 0.2, 0);
        sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y + 1.0, center.z, 40, 2.5, 1.0, 2.5, 0.15);

        Box box = new Box(center.x - 5.5, center.y - 2.5, center.z - 5.5, center.x + 5.5, center.y + 3.0, center.z + 5.5);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            if (victim.getUuid().equals(uuid)) continue;

            // Damage
            victim.damage(sw.getDamageSources().lightningBolt(), 4.0f);

            // STUN for 2.0 seconds (40 ticks) — APPLIES TO ALL PLAYERS (ENEMIES AND ALLIES)
            victim.setVelocity(0, 0, 0);
            victim.velocityModified = true;
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 6, false, true)); // Cannot move
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 40, 4, false, true)); // Cannot attack/mine
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 40, 4, false, true));
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 40, 0, false, true));
            victim.getItemCooldownManager().set(Items.SHIELD, 40);

            victim.sendMessage(Text.literal("§e⚡ Вы оглушены Громовым Молотом на 2 секунды!"), true);
        }

        spe.sendMessage(Text.literal("§e⚡ [Громовой Молот] Громовой разряд оглушил всех вокруг (включая союзников)!"), true);
        return true;
    }

    public boolean usePhoenixWing(ServerPlayerEntity spe) {
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 160, 0, false, true));
        Vec3d look = spe.getRotationVec(1.0f);
        spe.setVelocity(look.x * 1.8, 0.45, look.z * 1.8);
        spe.velocityModified = true;
        spe.fallDistance = 0;

        ServerWorld sw = spe.getServerWorld();
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.6f, 1.2f);
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ITEM_FIRECHARGE_USE, SoundCategory.PLAYERS, 1.2f, 1.0f);
        sw.spawnParticles(ParticleTypes.FLAME, spe.getX(), spe.getY() + 0.8, spe.getZ(), 35, 0.8, 0.5, 0.8, 0.08);
        sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, spe.getX(), spe.getY() + 0.8, spe.getZ(), 15, 0.6, 0.4, 0.6, 0.05);

        spe.sendMessage(Text.literal("§6🪶 [Глайдер Феникса] Взмывание в воздух с огненным парением!"), true);
        return true;
    }

    public boolean useShadowStep(ServerPlayerEntity spe) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d start = spe.getPos();
        Vec3d look = spe.getRotationVec(1.0f);
        Vec3d dest = start.add(look.multiply(8.0));

        BlockPos targetPos = BlockPos.ofFloored(dest);
        int checks = 0;
        while (!sw.getBlockState(targetPos).isAir() && checks < 5 && targetPos.getY() < 315) {
            targetPos = targetPos.up();
            checks++;
        }
        if (sw.getBlockState(targetPos.down()).isAir()) {
            int drop = 0;
            while (sw.getBlockState(targetPos.down()).isAir() && drop < 4 && targetPos.getY() > -60) {
                targetPos = targetPos.down();
                drop++;
            }
        }

        Vec3d safePos = new Vec3d(targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5);
        sw.spawnParticles(ParticleTypes.REVERSE_PORTAL, start.x, start.y + 1.0, start.z, 30, 0.4, 0.6, 0.4, 0.1);
        spe.teleport(sw, safePos.x, safePos.y, safePos.z, spe.getYaw(), spe.getPitch());
        sw.spawnParticles(ParticleTypes.PORTAL, safePos.x, safePos.y + 1.0, safePos.z, 30, 0.4, 0.6, 0.4, 0.1);
        sw.playSound(null, safePos.x, safePos.y, safePos.z,
                SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.5f, 1.1f);
        spe.sendMessage(Text.literal("§5✦ [Теневой Шаг] Скачок сквозь тени!"), true);
        return true;
    }

    public void handleEmpGrenadeImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        UUID throwerId = thrower != null ? thrower.getUuid() : null;

        sw.playSound(null, x, y, z, SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 1.8f, 1.5f);
        sw.playSound(null, x, y, z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.2f, 1.8f);
        sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 0.5, z, 50, 2.5, 1.5, 2.5, 0.2);
        sw.spawnParticles(ParticleTypes.FLASH, x, y + 0.5, z, 3, 0, 0, 0, 0);

        Box trapBox = new Box(x - 7.0, y - 4.0, z - 7.0, x + 7.0, y + 4.0, z + 7.0);

        // Disarm Landmines
        activeLandmines.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (trapBox.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, entry.getValue().placerUuid)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 8, 0.1, 0.1, 0.1, 0.05);
                    return true;
                }
            }
            return false;
        });

        // Disarm Alarm Traps
        activeAlarmTraps.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (trapBox.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, entry.getValue().placerUuid)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 8, 0.1, 0.1, 0.1, 0.05);
                    return true;
                }
            }
            return false;
        });

        // Disarm Web Snares
        activeWebSnares.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (trapBox.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, entry.getValue().placerUuid)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 8, 0.1, 0.1, 0.1, 0.05);
                    return true;
                }
            }
            return false;
        });

        // Disarm Thorn Traps
        activeThornTraps.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (trapBox.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, entry.getValue().placerUuid)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 8, 0.1, 0.1, 0.1, 0.05);
                    return true;
                }
            }
            return false;
        });

        // Disarm C4 Charges
        activeC4Charges.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (trapBox.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, entry.getValue().placerUuid)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 8, 0.1, 0.1, 0.1, 0.05);
                    return true;
                }
            }
            return false;
        });

        // Cleanse enemy buffs and disable shields
        Box playerBox = new Box(x - 7.0, y - 3.5, z - 7.0, x + 7.0, y + 3.5, z + 7.0);
        for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, playerBox, p -> p.isAlive() && !p.isSpectator())) {
            if (throwerId == null || teamManager == null || !teamManager.areTeammates(throwerId, enemy.getUuid())) {
                enemy.removeStatusEffect(StatusEffects.SPEED);
                enemy.removeStatusEffect(StatusEffects.REGENERATION);
                enemy.removeStatusEffect(StatusEffects.ABSORPTION);
                enemy.removeStatusEffect(StatusEffects.RESISTANCE);
                enemy.removeStatusEffect(StatusEffects.STRENGTH);
                enemy.removeStatusEffect(StatusEffects.INVISIBILITY);
                enemy.removeStatusEffect(StatusEffects.FIRE_RESISTANCE);
                activeParryUntilTick.remove(enemy.getUuid());

                enemy.getItemCooldownManager().set(Items.SHIELD, 80); // 4s shield disable
                enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 80, 0, false, true));
                enemy.sendMessage(Text.literal("§b⚡ ЭМИ-импульс развеял ваши баффы и отключил щит!"), true);
            }
        }
    }

    public void handleSwapTranslocatorImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        if (thrower == null || !thrower.isAlive()) return;
        UUID throwerId = thrower.getUuid();
        Vec3d throwerPos = thrower.getPos();

        Box searchBox = new Box(x - 2.5, y - 2.5, z - 2.5, x + 2.5, y + 2.5, z + 2.5);
        ServerPlayerEntity targetEnemy = null;
        double bestDist = Double.MAX_VALUE;

        for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, searchBox, p -> p.isAlive() && !p.isSpectator())) {
            if (!enemy.getUuid().equals(throwerId) && (teamManager == null || !teamManager.areTeammates(throwerId, enemy.getUuid()))) {
                double d = enemy.squaredDistanceTo(x, y, z);
                if (d < bestDist) {
                    bestDist = d;
                    targetEnemy = enemy;
                }
            }
        }

        if (targetEnemy != null) {
            Vec3d targetPos = targetEnemy.getPos();

            // Swap locations
            thrower.teleport(sw, targetPos.x, targetPos.y, targetPos.z, thrower.getYaw(), thrower.getPitch());
            targetEnemy.teleport(sw, throwerPos.x, throwerPos.y, throwerPos.z, targetEnemy.getYaw(), targetEnemy.getPitch());

            targetEnemy.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 80, 0, false, true));
            targetEnemy.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1, false, true));

            sw.spawnParticles(ParticleTypes.SONIC_BOOM, targetPos.x, targetPos.y + 1.0, targetPos.z, 1, 0, 0, 0, 0);
            sw.spawnParticles(ParticleTypes.SONIC_BOOM, throwerPos.x, throwerPos.y + 1.0, throwerPos.z, 1, 0, 0, 0, 0);
            sw.playSound(null, targetPos.x, targetPos.y, targetPos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.6f, 1.2f);
            sw.playSound(null, throwerPos.x, throwerPos.y, throwerPos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.6f, 1.2f);

            thrower.sendMessage(Text.literal("§3🌀 [Фазовый Обменник] Вы поменялись местами с §e" + targetEnemy.getName().getString() + "§3!"), true);
            targetEnemy.sendMessage(Text.literal("§c🌀 [Фазовый Обменник] Враг поменялся с вами местами!"), true);
        } else {
            // Teleport thrower to landing point
            thrower.teleport(sw, x, y + 0.1, z, thrower.getYaw(), thrower.getPitch());
            sw.spawnParticles(ParticleTypes.PORTAL, x, y + 1.0, z, 30, 0.5, 0.5, 0.5, 0.1);
            sw.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.5f, 1.0f);
            thrower.sendMessage(Text.literal("§3🌀 [Фазовый Обменник] Телепортация к точке приземления!"), true);
        }
    }

    public void deployHealingTotem(ServerWorld sw, BlockPos pos, ServerPlayerEntity placer) {
        String teamId = (teamManager != null && placer != null) ? teamManager.getPlayerTeamId(placer.getUuid()) : null;
        activeHealingTotems.add(new ActiveHealingTotem(new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), placer != null ? placer.getUuid() : UUID.randomUUID(), teamId));
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 1.8f, 1.2f);
        sw.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 25, 0.5, 0.8, 0.5, 0.1);
        if (placer != null) {
            placer.sendMessage(Text.literal("§d💖 [Тотем Исцеления] Тотем установлен и исцеляет команду на 12 секунд!"), true);
        }
    }

    public void useHoloDecoy(ServerPlayerEntity spe) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d look = spe.getRotationVec(1.0f);
        Vec3d dir = new Vec3d(look.x, 0, look.z).normalize();
        activeHoloDecoys.add(new ActiveHoloDecoy(spe.getPos().add(dir.multiply(1.0)), dir, spe.getUuid()));

        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                SoundEvents.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 1.5f, 1.0f);
        sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, spe.getX(), spe.getY() + 0.8, spe.getZ(), 20, 0.5, 0.5, 0.5, 0.05);
        spe.sendMessage(Text.literal("§a👥 [Голо-Приманка] Иллюзия запущена вперед!"), true);
    }

    public void handleMeatHookImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        if (thrower == null || !thrower.isAlive()) return;
        UUID throwerId = thrower.getUuid();

        Box box = new Box(x - 2.5, y - 2.0, z - 2.5, x + 2.5, y + 2.5, z + 2.5);
        ServerPlayerEntity victim = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            if (!enemy.getUuid().equals(throwerId) && (teamManager == null || !teamManager.areTeammates(throwerId, enemy.getUuid()))) {
                double d = enemy.squaredDistanceTo(x, y, z);
                if (d < bestDist) {
                    bestDist = d;
                    victim = enemy;
                }
            }
        }

        if (victim != null) {
            Vec3d pull = thrower.getPos().subtract(victim.getPos()).normalize().multiply(1.7);
            victim.setVelocity(pull.x, 0.45, pull.z);
            victim.velocityModified = true;
            victim.damage(sw.getDamageSources().playerAttack(thrower), 3.5f);
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 30, 1, false, true));
            sw.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.BLOCK_CHAIN_BREAK, SoundCategory.PLAYERS, 1.8f, 1.0f);
            sw.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 1.5f, 0.8f);
            sw.spawnParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.0, victim.getZ(), 20, 0.3, 0.3, 0.3, 0.1);
            thrower.sendMessage(Text.literal("§6⛓ [Крюк Мясника] Вы притянули врага §e" + victim.getName().getString() + "§6!"), true);
            victim.sendMessage(Text.literal("§c⛓ Вас притянул Крюк Мясника!"), true);
        } else {
            sw.playSound(null, x, y, z, SoundEvents.BLOCK_CHAIN_FALL, SoundCategory.PLAYERS, 1.2f, 1.4f);
        }
    }

    public void handleRicochetGlaiveImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        UUID throwerId = thrower != null ? thrower.getUuid() : null;

        Box box = new Box(x - 2.5, y - 2.0, z - 2.5, x + 2.5, y + 2.5, z + 2.5);
        ServerPlayerEntity firstVictim = null;
        for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
            if (throwerId == null || !enemy.getUuid().equals(throwerId) && (teamManager == null || !teamManager.areTeammates(throwerId, enemy.getUuid()))) {
                firstVictim = enemy;
                break;
            }
        }

        if (firstVictim != null) {
            firstVictim.damage(sw.getDamageSources().playerAttack(thrower != null ? thrower : firstVictim), 5.0f);
            sw.playSound(null, firstVictim.getX(), firstVictim.getY(), firstVictim.getZ(), SoundEvents.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 1.5f, 1.2f);
            sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, firstVictim.getX(), firstVictim.getY() + 1.0, firstVictim.getZ(), 3, 0.2, 0.2, 0.2, 0);

            // Ricochet up to 2 other nearby enemies
            Box chainBox = new Box(firstVictim.getBlockPos()).expand(6.0, 3.0, 6.0);
            int bounces = 0;
            for (ServerPlayerEntity chainEnemy : sw.getEntitiesByClass(ServerPlayerEntity.class, chainBox, p -> p.isAlive() && !p.isSpectator())) {
                if (!chainEnemy.getUuid().equals(firstVictim.getUuid()) && (throwerId == null || !chainEnemy.getUuid().equals(throwerId) && (teamManager == null || !teamManager.areTeammates(throwerId, chainEnemy.getUuid())))) {
                    chainEnemy.damage(sw.getDamageSources().playerAttack(thrower != null ? thrower : chainEnemy), 3.5f);
                    sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, chainEnemy.getX(), chainEnemy.getY() + 1.0, chainEnemy.getZ(), 15, 0.2, 0.2, 0.2, 0.05);
                    sw.playSound(null, chainEnemy.getX(), chainEnemy.getY(), chainEnemy.getZ(), SoundEvents.ENTITY_ARROW_HIT_PLAYER, SoundCategory.PLAYERS, 1.2f, 1.5f);
                    bounces++;
                    if (bounces >= 2) break;
                }
            }
        }
    }

    public void handleOilFlaskImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        activeOilSlicks.add(new ActiveOilSlick(new Vec3d(x, y, z), thrower != null ? thrower.getUuid() : null));
        sw.playSound(null, x, y, z, SoundEvents.BLOCK_SLIME_BLOCK_PLACE, SoundCategory.BLOCKS, 1.4f, 0.8f);
        sw.playSound(null, x, y, z, SoundEvents.ITEM_BOTTLE_EMPTY, SoundCategory.PLAYERS, 1.2f, 1.0f);
        sw.spawnParticles(ParticleTypes.SQUID_INK, x, y + 0.2, z, 30, 1.5, 0.2, 1.5, 0.05);
    }

    public boolean useForceRepulsor(ServerPlayerEntity spe) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d look = spe.getRotationVec(1.0f);
        Vec3d center = spe.getPos();
        UUID uuid = spe.getUuid();

        sw.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_BREEZE_WIND_BURST.value(), SoundCategory.PLAYERS, 1.8f, 1.2f);
        sw.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.0f, 1.8f);

        for (double d = 1.0; d <= 6.0; d += 1.0) {
            double cx = center.x + look.x * d;
            double cz = center.z + look.z * d;
            sw.spawnParticles(ParticleTypes.GUST_EMITTER_LARGE, cx, center.y + 0.5, cz, 1, 0, 0, 0, 0);
            sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, cx, center.y + 0.8, cz, 2, 0.2, 0.2, 0.2, 0);
        }

        Box coneBox = spe.getBoundingBox().expand(look.x * 6.0, 2.0, look.z * 6.0).expand(2.5, 1.0, 2.5);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, coneBox, p -> p.isAlive() && !p.isSpectator())) {
            if (victim.getUuid().equals(uuid)) continue;
            if (teamManager == null || !teamManager.areTeammates(uuid, victim.getUuid())) {
                Vec3d push = look.normalize().multiply(2.2);
                victim.setVelocity(push.x, 0.45, push.z);
                victim.velocityModified = true;
                victim.damage(sw.getDamageSources().playerAttack(spe), 1.0f);
                victim.sendMessage(Text.literal("§b💨 Вас отбросил Кинетический Репульсор!"), true);
            }
        }

        spe.sendMessage(Text.literal("§b💨 [Кинетический Репульсор] Ударная волна сокрушила врагов!"), true);
        return true;
    }

    public void handleSilenceOrbImpact(ServerWorld sw, double x, double y, double z) {
        activeSilenceZones.add(new ActiveSilenceZone(new Vec3d(x, y, z)));
        sw.playSound(null, x, y, z, SoundEvents.BLOCK_RESPAWN_ANCHOR_DEPLETE, SoundCategory.PLAYERS, 1.8f, 0.7f);
        sw.playSound(null, x, y, z, SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1.5f, 1.0f);
        sw.spawnParticles(ParticleTypes.PORTAL, x, y + 1.0, z, 50, 2.5, 1.5, 2.5, 0.1);
        sw.spawnParticles(ParticleTypes.SCULK_SOUL, x, y + 1.0, z, 20, 2.0, 1.0, 2.0, 0.05);
    }

    public boolean useZiplineCable(ServerPlayerEntity spe) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d eye = spe.getEyePos();
        Vec3d look = spe.getRotationVec(1.0f);
        Vec3d reach = eye.add(look.multiply(25.0));

        HitResult hit = sw.raycast(new RaycastContext(eye, reach, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, spe));
        if (hit.getType() == HitResult.Type.MISS) {
            spe.sendMessage(Text.literal("§c✖ Слишком далеко! Нет точки зацепа троса."), true);
            return false;
        }

        Vec3d target = hit.getPos();
        Vec3d dir = target.subtract(spe.getPos());
        double dist = dir.length();
        Vec3d vel = dir.normalize().multiply(Math.min(2.1, dist * 0.48));

        spe.setVelocity(vel.x, Math.max(0.25, vel.y * 0.7), vel.z);
        spe.velocityModified = true;
        spe.fallDistance = -20.0f;

        // Line particles
        for (double d = 0; d < dist; d += 1.0) {
            Vec3d pt = eye.add(dir.normalize().multiply(d));
            sw.spawnParticles(ParticleTypes.CRIT, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }

        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 1.5f, 1.2f);
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_MINECART_RIDING, SoundCategory.PLAYERS, 1.2f, 1.4f);
        spe.sendMessage(Text.literal("§e🧗 [Зиплайн] Быстрый спуск по тросу!"), true);
        return true;
    }

    public void handleOrbitalStrikeFlareImpact(ServerWorld sw, double x, double y, double z, ServerPlayerEntity thrower) {
        activeOrbitalStrikes.add(new ActiveOrbitalStrike(new Vec3d(x, y, z), thrower != null ? thrower.getUuid() : null));
        sw.playSound(null, x, y, z, SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.PLAYERS, 1.5f, 0.8f);
        sw.spawnParticles(ParticleTypes.FLAME, x, y + 0.5, z, 20, 0.2, 0.8, 0.2, 0.05);
    }

    public void detonateOrbitalStrike(ServerWorld sw, Vec3d center, ServerPlayerEntity thrower) {
        UUID throwerId = thrower != null ? thrower.getUuid() : null;

        // Visual beam from sky
        for (double dy = 0; dy <= 30; dy += 1.5) {
            sw.spawnParticles(ParticleTypes.FLASH, center.x, center.y + dy, center.z, 2, 0.2, 0.2, 0.2, 0);
            sw.spawnParticles(ParticleTypes.FLAME, center.x, center.y + dy, center.z, 4, 0.4, 0.4, 0.4, 0.05);
        }
        sw.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 0.5, center.z, 1, 0, 0, 0, 0);
        sw.spawnParticles(ParticleTypes.LAVA, center.x, center.y + 0.5, center.z, 35, 2.0, 0.5, 2.0, 0.1);

        sw.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 0.9f);
        sw.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 2.0f, 1.0f);

        // Pure player damage without destroying blocks!
        Box hitBox = new Box(center.x - 5.0, center.y - 2.5, center.z - 5.0, center.x + 5.0, center.y + 5.0, center.z + 5.0);
        for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, hitBox, p -> p.isAlive() && !p.isSpectator())) {
            if (throwerId == null || !victim.getUuid().equals(throwerId) && (teamManager == null || !teamManager.areTeammates(throwerId, victim.getUuid()))) {
                victim.damage(sw.getDamageSources().magic(), 9.0f);
                victim.setOnFireFor(6);
                victim.sendMessage(Text.literal("§c☄ Вас поразил Орбитальный Солнечный Луч!"), true);
            }
        }
    }

    public boolean useBloodlustFlask(ServerPlayerEntity spe) {
        long current = adapter != null ? adapter.getCurrentTick() : 0;
        berserkUntilTick.put(spe.getUuid(), current + 160); // 8s
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 160, 2, false, true)); // Speed III
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 160, 1, false, true)); // Strength II
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.HASTE, 160, 1, false, true)); // Haste II

        ServerWorld sw = spe.getServerWorld();
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.PLAYERS, 1.8f, 1.1f);
        sw.spawnParticles(ParticleTypes.ANGRY_VILLAGER, spe.getX(), spe.getY() + 1.2, spe.getZ(), 15, 0.5, 0.5, 0.5, 0.05);
        spe.sendMessage(Text.literal("§4🩸 [Эликсир Берсерка] Боевой транс на 8 секунд! Исцеление заблокировано!"), true);
        return true;
    }

    public boolean usePhaseAnchor(ServerPlayerEntity spe, ItemStack held) {
        UUID uuid = spe.getUuid();
        long currentTick = adapter != null ? adapter.getCurrentTick() : 0;
        ActiveAnchor anchor = activeAnchors.get(uuid);

        boolean isDetonator = held != null && held.getName().getString().contains("Детонатор");

        if (anchor != null && (isDetonator || currentTick <= anchor.expireTick)) {
            activeAnchors.remove(uuid);
            ServerWorld sw = spe.getServerWorld();
            Vec3d depPos = spe.getPos();
            Vec3d arrPos = anchor.pos;

            // 1. DEPARTURE EFFECTS (where player was)
            sw.spawnParticles(ParticleTypes.SONIC_BOOM, depPos.x, depPos.y + 1.0, depPos.z, 1, 0, 0, 0, 0);
            sw.spawnParticles(ParticleTypes.REVERSE_PORTAL, depPos.x, depPos.y + 1.0, depPos.z, 40, 1.0, 1.0, 1.0, 0.2);
            sw.spawnParticles(ParticleTypes.SQUID_INK, depPos.x, depPos.y + 0.5, depPos.z, 25, 0.8, 0.5, 0.8, 0.08);
            sw.playSound(null, depPos.x, depPos.y, depPos.z,
                    SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.8f, 1.1f);
            sw.playSound(null, depPos.x, depPos.y, depPos.z,
                    SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.5f, 0.7f);

            // Departure Shockwave: push back and blind nearby enemies in 6m
            Box shockBox = new Box(depPos.x - 6.0, depPos.y - 3.0, depPos.z - 6.0, depPos.x + 6.0, depPos.y + 3.0, depPos.z + 6.0);
            for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, shockBox, p -> p.isAlive() && !p.isSpectator())) {
                if (teamManager == null || !teamManager.areTeammates(uuid, enemy.getUuid())) {
                    Vec3d push = enemy.getPos().subtract(depPos).normalize().multiply(1.3);
                    enemy.setVelocity(push.x, 0.35, push.z);
                    enemy.velocityModified = true;
                    enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 50, 0, false, true));
                    enemy.sendMessage(Text.literal("§d💥 [Фазовый Разрыв] Враг совершил квантовый прыжок, оглушив вас!"), true);
                }
            }

            // 2. TELEPORT & OP BUFFS
            spe.teleport(sw, arrPos.x, arrPos.y, arrPos.z, spe.getYaw(), spe.getPitch());
            spe.clearStatusEffects(); // Cleanses all debuffs (fire, poison, slowness, decay, glowing, etc.)
            spe.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 500, 3, false, true)); // Absorption IV (+4 hearts) for 25s
            spe.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 120, 1, false, true)); // Regen II for 6s
            spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 100, 1, false, true)); // Speed II for 5s

            // 3. ARRIVAL EFFECTS (where anchor was placed)
            sw.spawnParticles(ParticleTypes.FLASH, arrPos.x, arrPos.y + 1.0, arrPos.z, 2, 0, 0, 0, 0);
            sw.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, arrPos.x, arrPos.y + 1.0, arrPos.z, 60, 0.8, 1.0, 0.8, 0.35);
            sw.spawnParticles(ParticleTypes.END_ROD, arrPos.x, arrPos.y + 0.5, arrPos.z, 30, 0.6, 0.8, 0.6, 0.1);
            sw.playSound(null, arrPos.x, arrPos.y, arrPos.z,
                    SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 1.6f, 1.2f);
            sw.playSound(null, arrPos.x, arrPos.y, arrPos.z,
                    SoundEvents.BLOCK_RESPAWN_ANCHOR_DEPLETE, SoundCategory.PLAYERS, 1.4f, 1.5f);

            if (held != null && !spe.isCreative()) {
                held.decrement(1);
            }

            spe.sendMessage(Text.literal("§6§l✦ [Фазовый Маяк] §dВозврат завершен! Дебафы очищены, получена сверхзащита!"), true);
            return true;
        } else {
            // Place anchor with 45 seconds duration (900 ticks)
            activeAnchors.put(uuid, new ActiveAnchor(spe.getPos(), currentTick + 900, uuid));
            ServerWorld sw = spe.getServerWorld();

            sw.spawnParticles(ParticleTypes.END_ROD, spe.getX(), spe.getY() + 1.0, spe.getZ(), 45, 0.4, 0.8, 0.4, 0.05);
            sw.spawnParticles(ParticleTypes.PORTAL, spe.getX(), spe.getY() + 0.2, spe.getZ(), 40, 0.6, 0.2, 0.6, 0.1);
            sw.spawnParticles(ParticleTypes.FLASH, spe.getX(), spe.getY() + 1.0, spe.getZ(), 1, 0, 0, 0, 0);
            sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                    SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, 1.5f, 1.4f);
            sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(),
                    SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.5f, 1.2f);

            // Consume Beacon and give Detonator
            if (held != null && !spe.isCreative()) {
                held.decrement(1);
            }
            ItemStack detonator = createQuantumDetonator(spe.getPos());
            spe.giveItemStack(detonator);

            spe.sendMessage(Text.literal("§d⚓ [Фазовый Маяк] Точка возврата зафиксирована на 45 секунд!"), true);
            spe.sendMessage(Text.literal("§a✔ Вы получили §bКвантовый Детонатор Возврата§a! Нажмите ПКМ в любой момент для телепортации к маяку."), false);
            return false;
        }
    }

    public boolean usePhaseAnchor(ServerPlayerEntity spe) {
        return usePhaseAnchor(spe, spe.getMainHandStack());
    }

    public void tick(MinecraftServer server) {
        // 1. Thrown Projectiles
        for (ActiveThrown thrown : activeThrownList) {
            thrown.ticksLived++;
            Entity ent = thrown.entity;
            if (!(ent.getWorld() instanceof ServerWorld sw)) {
                activeThrownList.remove(thrown);
                continue;
            }

            Vec3d pos = ent.getPos();
            switch (thrown.type) {
                case FROST_BOMB -> sw.spawnParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y, pos.z, 2, 0.1, 0.1, 0.1, 0.01);
                case FLASHBANG -> sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 2, 0.1, 0.1, 0.1, 0.01);
                case VORTEX_GRENADE -> sw.spawnParticles(ParticleTypes.PORTAL, pos.x, pos.y, pos.z, 3, 0.1, 0.1, 0.1, 0.05);
                case FIRE_FLASK -> sw.spawnParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 2, 0.05, 0.05, 0.05, 0.01);
                case EMP_GRENADE -> sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 3, 0.15, 0.15, 0.15, 0.05);
                case SWAP_TRANSLOCATOR -> sw.spawnParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y, pos.z, 3, 0.1, 0.1, 0.1, 0.02);
                case MEAT_HOOK -> sw.spawnParticles(ParticleTypes.CRIT, pos.x, pos.y, pos.z, 2, 0.05, 0.05, 0.05, 0.01);
                case RICOCHET_GLAIVE -> sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
                case OIL_FLASK -> sw.spawnParticles(ParticleTypes.SQUID_INK, pos.x, pos.y, pos.z, 2, 0.05, 0.05, 0.05, 0.01);
                case SILENCE_ORB -> sw.spawnParticles(ParticleTypes.SCULK_SOUL, pos.x, pos.y, pos.z, 2, 0.1, 0.1, 0.1, 0.02);
                case ORBITAL_STRIKE_FLARE -> sw.spawnParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 2, 0.05, 0.1, 0.05, 0.02);
            }

            boolean hit = ent.isRemoved() || ent.isOnGround();
            if (!hit && thrown.ticksLived > 1 && thrown.lastPos != null) {
                HitResult ray = sw.raycast(new RaycastContext(thrown.lastPos, pos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, ent));
                if (ray.getType() != HitResult.Type.MISS) {
                    hit = true;
                    pos = ray.getPos();
                }
            }

            if (hit || thrown.ticksLived > 120) {
                activeThrownList.remove(thrown);
                if (!ent.isRemoved()) ent.discard();

                ServerPlayerEntity thrower = sw.getServer().getPlayerManager().getPlayer(thrown.throwerUuid);
                Vec3d impact = (thrown.lastPos != null && hit) ? pos : ent.getPos();
                switch (thrown.type) {
                    case FROST_BOMB -> handleFrostBombImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case FLASHBANG -> handleFlashbangImpact(sw, impact.x, impact.y, impact.z);
                    case VORTEX_GRENADE -> handleVortexGrenadeImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case FIRE_FLASK -> handleFireFlaskImpact(sw, impact.x, impact.y, impact.z);
                    case EMP_GRENADE -> handleEmpGrenadeImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case SWAP_TRANSLOCATOR -> handleSwapTranslocatorImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case MEAT_HOOK -> handleMeatHookImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case RICOCHET_GLAIVE -> handleRicochetGlaiveImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case OIL_FLASK -> handleOilFlaskImpact(sw, impact.x, impact.y, impact.z, thrower);
                    case SILENCE_ORB -> handleSilenceOrbImpact(sw, impact.x, impact.y, impact.z);
                    case ORBITAL_STRIKE_FLARE -> handleOrbitalStrikeFlareImpact(sw, impact.x, impact.y, impact.z, thrower);
                }
            } else {
                thrown.lastPos = pos;
            }
        }

        // 2. Tracked Arrows
        for (ActiveArrow aa : activeArrows) {
            aa.ticksLived++;
            PersistentProjectileEntity arrow = aa.entity;
            if (!(arrow.getWorld() instanceof ServerWorld sw)) {
                activeArrows.remove(aa);
                continue;
            }

            Vec3d pos = arrow.getPos();
            if (aa.type == ArrowType.DUST) {
                sw.spawnParticles(ParticleTypes.GLOW, pos.x, pos.y, pos.z, 1, 0.05, 0.05, 0.05, 0.01);
            } else if (aa.type == ArrowType.DECAY) {
                sw.spawnParticles(ParticleTypes.ASH, pos.x, pos.y, pos.z, 2, 0.05, 0.05, 0.05, 0.01);
            }

            boolean impact = arrow.isRemoved() || arrow.isOnGround();
            if (impact || aa.ticksLived > 160) {
                activeArrows.remove(aa);
                ServerPlayerEntity shooter = sw.getServer().getPlayerManager().getPlayer(aa.shooterUuid);
                if (aa.type == ArrowType.DUST) {
                    handleDustArrowImpact(sw, pos.x, pos.y, pos.z, shooter);
                    arrow.discard();
                }
            }
        }

        // 3. C4 Charges
        var itC4 = activeC4Charges.entrySet().iterator();
        while (itC4.hasNext()) {
            var entry = itC4.next();
            BlockPos pos = entry.getKey();
            ActiveC4 c4 = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            if (!sw.getBlockState(pos).isOf(Blocks.TNT)) {
                itC4.remove();
                continue;
            }

            c4.ticksRemaining--;
            if (c4.ticksRemaining % 20 == 0) {
                int secRemaining = c4.ticksRemaining / 20;
                float pitch = 1.0f + (5 - secRemaining) * 0.2f;
                sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.BLOCKS, 1.2f, pitch);
                sw.spawnParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 5, 0.2, 0.1, 0.2, 0.02);
            }

            if (c4.ticksRemaining <= 0) {
                itC4.remove();
                detonateC4(sw, pos);
            }
        }

        // 4. Landmines (Hidden Camouflaged Trap with Shift-bypass for allies)
        var itMine = activeLandmines.entrySet().iterator();
        while (itMine.hasNext()) {
            var entry = itMine.next();
            BlockPos pos = entry.getKey();
            ActiveLandmine mine = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            var state = sw.getBlockState(pos);
            if (!state.isOf(Blocks.MOSS_CARPET) && !state.isOf(Blocks.GRAY_CARPET) && !state.isOf(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) {
                itMine.remove();
                continue;
            }

            // Subtle green sparkle so allies see planted trap
            if (server.getTicks() % 25 == 0) {
                sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.15, pos.getZ() + 0.5, 1, 0.05, 0.05, 0.05, 0);
            }

            if (mine.triggered) {
                mine.detonationDelayTicks--;
                if (mine.detonationDelayTicks <= 0) {
                    itMine.remove();
                    detonateLandmine(sw, pos);
                }
            } else {
                Box box = new Box(pos).expand(0.35, 0.5, 0.35);
                for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, box, e -> e.isAlive() && !e.isSpectator())) {
                    boolean isAlly = (mine.placerUuid.equals(p.getUuid())) ||
                            (teamManager != null && teamManager.areTeammates(mine.placerUuid, p.getUuid()));
                    // Trigger if enemy, OR if ally/placer walking without Shift!
                    if (!isAlly || !p.isSneaking()) {
                        mine.triggered = true;
                        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                                SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON, SoundCategory.BLOCKS, 1.8f, 1.4f);
                        sw.spawnParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 12, 0.2, 0.1, 0.2, 0.05);
                        break;
                    }
                }
            }
        }

        // Temporary Web cleanup
        for (TemporaryWeb web : temporaryWebs) {
            web.ticksRemaining--;
            if (web.ticksRemaining <= 0) {
                temporaryWebs.remove(web);
                ServerWorld sw = server.getOverworld();
                if (sw != null && sw.getBlockState(web.pos).isOf(Blocks.COBWEB)) {
                    sw.setBlockState(web.pos, Blocks.AIR.getDefaultState());
                }
            }
        }

        // Alarm Traps (Detects enemies within 4m)
        var itAlarm = activeAlarmTraps.entrySet().iterator();
        while (itAlarm.hasNext()) {
            var entry = itAlarm.next();
            BlockPos pos = entry.getKey();
            ActiveAlarmTrap trap = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            if (!sw.getBlockState(pos).isOf(Blocks.TRIPWIRE_HOOK)) {
                itAlarm.remove();
                continue;
            }

            Box box = new Box(pos).expand(4.0, 3.0, 4.0);
            for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                boolean isAlly = (trap.placerUuid.equals(enemy.getUuid())) ||
                        (teamManager != null && teamManager.areTeammates(trap.placerUuid, enemy.getUuid()));
                if (!isAlly) {
                    itAlarm.remove();
                    sw.setBlockState(pos, Blocks.AIR.getDefaultState());
                    sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            SoundEvents.BLOCK_BELL_USE, SoundCategory.BLOCKS, 2.0f, 1.0f);
                    sw.spawnParticles(ParticleTypes.FLASH, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0, 0, 0, 0);

                    enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 200, 0, false, true));
                    enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 60, 0, false, true));

                    ServerPlayerEntity placer = server.getPlayerManager().getPlayer(trap.placerUuid);
                    if (placer != null) {
                        placer.sendMessage(Text.literal("§c🚨 Сигнализация: обнаружен нарушитель §e" + enemy.getName().getString()), false);
                    }
                    if (adapter != null && trap.teamId != null) {
                        adapter.broadcastMessage("§c🚨 [База " + trap.teamId + "] Сработала сигнализация! Лазутчик: §e" + enemy.getName().getString());
                    }
                    break;
                }
            }
        }

        // Web Snares (Triggers on enemy within 1.2m)
        var itWeb = activeWebSnares.entrySet().iterator();
        while (itWeb.hasNext()) {
            var entry = itWeb.next();
            BlockPos pos = entry.getKey();
            ActiveWebSnare trap = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            var state = sw.getBlockState(pos);
            if (!state.isOf(Blocks.TRIPWIRE) && !state.isOf(Blocks.COBWEB) && !state.isOf(Blocks.WHITE_CARPET)) {
                itWeb.remove();
                continue;
            }

            Box box = new Box(pos).expand(1.2, 1.0, 1.2);
            for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                boolean isAlly = (trap.placerUuid.equals(enemy.getUuid())) ||
                        (teamManager != null && teamManager.areTeammates(trap.placerUuid, enemy.getUuid()));
                if (!isAlly) {
                    itWeb.remove();
                    sw.setBlockState(pos, Blocks.AIR.getDefaultState());

                    // Place temporary cobweb at trap pos and at enemy pos
                    sw.setBlockState(pos, Blocks.COBWEB.getDefaultState());
                    temporaryWebs.add(new TemporaryWeb(pos, 100)); // 5s

                    BlockPos enemyPos = enemy.getBlockPos();
                    if (!enemyPos.equals(pos) && sw.getBlockState(enemyPos).isAir()) {
                        sw.setBlockState(enemyPos, Blocks.COBWEB.getDefaultState());
                        temporaryWebs.add(new TemporaryWeb(enemyPos, 100));
                    }

                    enemy.setVelocity(0, 0, 0);
                    enemy.velocityModified = true;
                    enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 4, false, true)); // Slowness V
                    enemy.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 100, 2, false, true)); // Mining Fatigue III
                    sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            SoundEvents.ENTITY_SPIDER_HURT, SoundCategory.PLAYERS, 1.6f, 0.8f);
                    sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.BLOCKS, 1.5f, 1.4f);
                    enemy.sendMessage(Text.literal("§7🕸 Вы попали в паутинную растяжку!"), true);
                    break;
                }
            }
        }

        // Thorn Traps (Camouflaged pressure plate / carpet)
        var itThorn = activeThornTraps.entrySet().iterator();
        while (itThorn.hasNext()) {
            var entry = itThorn.next();
            BlockPos pos = entry.getKey();
            ActiveThornTrap trap = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            var state = sw.getBlockState(pos);
            if (!state.isOf(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE) && !state.isOf(Blocks.STONE_PRESSURE_PLATE)
                    && !state.isOf(Blocks.OAK_PRESSURE_PLATE) && !(state.getBlock() instanceof net.minecraft.block.CarpetBlock)) {
                itThorn.remove();
                continue;
            }

            // Subtle critical sparkle so allies recognize planted bear trap
            if (server.getTicks() % 25 == 0) {
                sw.spawnParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.15, pos.getZ() + 0.5, 1, 0.05, 0.05, 0.05, 0);
            }

            Box box = new Box(pos).expand(0.35, 0.5, 0.35);
            for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                boolean isAlly = (trap.placerUuid.equals(victim.getUuid())) ||
                        (teamManager != null && teamManager.areTeammates(trap.placerUuid, victim.getUuid()));
                if (!isAlly || !victim.isSneaking()) {
                    itThorn.remove();
                    sw.setBlockState(pos, Blocks.AIR.getDefaultState());

                    victim.setVelocity(0, 0, 0);
                    victim.velocityModified = true;
                    victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 50, 6, false, true)); // 2.5s root
                    victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 80, 1, false, true)); // Wither II 4s
                    sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, 1.8f, 0.8f);
                    sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.8f, 1.8f);
                    sw.spawnParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 30, 0.3, 0.2, 0.3, 0.1);
                    victim.sendMessage(Text.literal("§c⚙ Вы попали в замаскированный шипастый капкан!"), true);
                    break;
                }
            }
        }

        // 5. Continuous Black Holes (3.5s multi-tick singularity)
        for (ActiveBlackHole bh : activeBlackHoles) {
            bh.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            Vec3d center = bh.center;
            double angle = (bh.ticksRemaining * 0.4);
            double r = 1.5 + Math.sin(bh.ticksRemaining * 0.2) * 0.5;
            sw.spawnParticles(ParticleTypes.PORTAL, center.x + Math.cos(angle)*r, center.y + 0.8, center.z + Math.sin(angle)*r, 4, 0.1, 0.1, 0.1, 0.1);
            sw.spawnParticles(ParticleTypes.REVERSE_PORTAL, center.x - Math.cos(angle)*r, center.y + 0.8, center.z - Math.sin(angle)*r, 4, 0.1, 0.1, 0.1, 0.1);
            sw.spawnParticles(ParticleTypes.SQUID_INK, center.x, center.y + 0.5, center.z, 2, 0.2, 0.2, 0.2, 0.02);

            // Pull every 2 ticks
            if (bh.ticksRemaining % 2 == 0) {
                Box box = new Box(center.x - 6.0, center.y - 3.0, center.z - 6.0, center.x + 6.0, center.y + 4.0, center.z + 6.0);
                for (Entity target : sw.getOtherEntities(null, box, e -> e.isAlive() && !e.isSpectator())) {
                    Vec3d toCenter = center.subtract(target.getPos());
                    double dist = toCenter.length();
                    if (dist > 0.4) {
                        Vec3d vel = toCenter.normalize().multiply(0.48);
                        target.setVelocity(vel.x, 0.12, vel.z);
                        target.velocityModified = true;
                    }
                }
            }

            // Periodic damage
            if (bh.ticksRemaining % 20 == 0) {
                sw.playSound(null, center.x, center.y, center.z,
                        SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, 1.2f, 1.4f);
                Box box = new Box(center.x - 4.0, center.y - 2.0, center.z - 4.0, center.x + 4.0, center.y + 3.0, center.z + 4.0);
                for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                    if (bh.throwerUuid == null || teamManager == null || !teamManager.areTeammates(bh.throwerUuid, victim.getUuid())) {
                        victim.damage(sw.getDamageSources().magic(), 2.0f);
                    }
                }
            }

            if (bh.ticksRemaining <= 0) {
                activeBlackHoles.remove(bh);
                sw.spawnParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.5, center.z, 1, 0, 0, 0, 0);
            }
        }

        // 6. Wind Domes (Arrow deflection & following owner)
        for (ActiveWindDome dome : activeWindDomes) {
            dome.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            ServerPlayerEntity owner = dome.ownerUuid != null ? server.getPlayerManager().getPlayer(dome.ownerUuid) : null;
            Vec3d center = (owner != null && owner.isAlive()) ? owner.getPos() : dome.center;

            // Particles in 6.0m spherical sphere around player
            for (int i = 0; i < 6; i++) {
                double a = Math.random() * Math.PI * 2;
                double h = (Math.random() - 0.5) * 4.0;
                sw.spawnParticles(ParticleTypes.CLOUD, center.x + Math.cos(a)*5.8, center.y + 1.5 + h, center.z + Math.sin(a)*5.8, 1, 0, 0, 0, 0);
                sw.spawnParticles(ParticleTypes.GUST, center.x + Math.cos(a)*5.5, center.y + 1.2, center.z + Math.sin(a)*5.5, 1, 0, 0, 0, 0);
            }

            // Deflect incoming projectiles in 6.0m radius
            Box domeBox = new Box(center.x - 6.0, center.y - 3.0, center.z - 6.0, center.x + 6.0, center.y + 5.0, center.z + 6.0);
            for (PersistentProjectileEntity arrow : sw.getEntitiesByClass(PersistentProjectileEntity.class, domeBox, a -> a.isAlive() && !a.isOnGround())) {
                Vec3d away = arrow.getPos().subtract(center).normalize().multiply(1.5);
                arrow.setVelocity(away.x, away.y + 0.3, away.z);
                arrow.velocityModified = true;
                sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, arrow.getX(), arrow.getY(), arrow.getZ(), 1, 0, 0, 0, 0);
            }

            if (dome.ticksRemaining <= 0) {
                activeWindDomes.remove(dome);
            }
        }

        // 7. Active Launch Pads
        var itPad = activeLaunchPads.iterator();
        while (itPad.hasNext()) {
            BlockPos padPos = itPad.next();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            if (!sw.getBlockState(padPos).isOf(Blocks.SLIME_BLOCK)) {
                itPad.remove();
                continue;
            }

            Box triggerBox = new Box(padPos.up()).expand(0.1, 0.2, 0.1);
            for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, triggerBox, e -> e.isAlive() && !e.isSpectator())) {
                Vec3d look = p.getRotationVec(1.0f);
                p.setVelocity(look.x * 1.8, 1.35, look.z * 1.8);
                p.velocityModified = true;
                p.fallDistance = -20f;
                sw.spawnParticles(ParticleTypes.GUST_EMITTER_LARGE, padPos.getX() + 0.5, padPos.getY() + 1.0, padPos.getZ() + 0.5, 1, 0, 0, 0, 0);
                sw.playSound(null, padPos.getX() + 0.5, padPos.getY() + 0.5, padPos.getZ() + 0.5,
                        SoundEvents.ENTITY_BREEZE_WIND_BURST.value(), SoundCategory.PLAYERS, 1.5f, 1.2f);
                p.sendMessage(Text.literal("§a💨 [Батут] Запуск!"), true);
            }
        }

        // 8. Fire Zones (7 seconds Greek Fire)
        for (ActiveFireZone fz : activeFireZones) {
            fz.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            if (fz.ticksRemaining % 10 == 0) {
                sw.spawnParticles(ParticleTypes.FLAME, fz.center.getX() + 0.5, fz.center.getY() + 0.5, fz.center.getZ() + 0.5, 10, 1.5, 0.3, 1.5, 0.02);

                // Actively burn enemies standing in the fire zone!
                Box fireBox = new Box(fz.center).expand(2.5, 1.8, 2.5);
                for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, fireBox, p -> p.isAlive() && !p.isSpectator())) {
                    if (fz.throwerUuid == null || teamManager == null || !teamManager.areTeammates(fz.throwerUuid, victim.getUuid())) {
                        victim.setOnFireFor(3);
                        victim.damage(sw.getDamageSources().onFire(), 2.0f);
                        victim.sendMessage(Text.literal("§c🔥 Вы горите в луже огнесмеси!"), true);
                    }
                }
            }

            if (fz.ticksRemaining <= 0) {
                activeFireZones.remove(fz);
                for (BlockPos p : fz.placedFireBlocks) {
                    if (sw.getBlockState(p).isOf(Blocks.FIRE)) {
                        sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    }
                }
            }
        }

        // 9. Active Smoke Zones (12 seconds smoke particles)
        for (ActiveSmokeZone sz : activeSmokeZones) {
            sz.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw != null && sz.ticksRemaining % 4 == 0) {
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, sz.center.x, sz.center.y + 0.6, sz.center.z, 6, 2.2, 0.8, 2.2, 0.01);
                sw.spawnParticles(ParticleTypes.CLOUD, sz.center.x, sz.center.y + 0.4, sz.center.z, 3, 1.8, 0.5, 1.8, 0.01);
            }
            if (sz.ticksRemaining <= 0) {
                activeSmokeZones.remove(sz);
            }
        }

        // 9.5. Active Healing Totems (12 seconds)
        for (ActiveHealingTotem totem : activeHealingTotems) {
            totem.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            Vec3d tpos = totem.pos;
            if (totem.ticksRemaining % 5 == 0) {
                sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, tpos.x, tpos.y + 0.6, tpos.z, 2, 0.3, 0.3, 0.3, 0.02);
            }

            // Pulse heal every 20 ticks (1 sec)
            if (totem.ticksRemaining % 20 == 0) {
                sw.playSound(null, tpos.x, tpos.y, tpos.z,
                        SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1.4f, 1.5f);
                sw.spawnParticles(ParticleTypes.HEART, tpos.x, tpos.y + 1.0, tpos.z, 8, 1.2, 0.5, 1.2, 0.05);

                Box healBox = new Box(tpos.x - 6.0, tpos.y - 3.0, tpos.z - 6.0, tpos.x + 6.0, tpos.y + 4.0, tpos.z + 6.0);
                for (ServerPlayerEntity ally : sw.getEntitiesByClass(ServerPlayerEntity.class, healBox, p -> p.isAlive() && !p.isSpectator())) {
                    boolean isAlly = totem.placerUuid.equals(ally.getUuid()) ||
                            (totem.teamId != null && teamManager != null && totem.teamId.equals(teamManager.getPlayerTeamId(ally.getUuid())));
                    if (isAlly) {
                        ally.heal(3.0f);
                        ally.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 40, 1, false, true));
                    }
                }
            }

            if (totem.ticksRemaining <= 0) {
                activeHealingTotems.remove(totem);
                sw.playSound(null, tpos.x, tpos.y, tpos.z, SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.BLOCKS, 1.2f, 1.8f);
            }
        }

        // 9.6. Active Holo Decoys (6 seconds)
        for (ActiveHoloDecoy decoy : activeHoloDecoys) {
            decoy.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            decoy.pos = decoy.pos.add(decoy.dir.multiply(0.28));
            Vec3d dpos = decoy.pos;

            sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, dpos.x, dpos.y + 0.2, dpos.z, 2, 0.1, 0.1, 0.1, 0.01);
            sw.spawnParticles(ParticleTypes.CLOUD, dpos.x, dpos.y + 0.8, dpos.z, 1, 0.1, 0.2, 0.1, 0.01);

            if (decoy.ticksRemaining % 8 == 0) {
                sw.playSound(null, dpos.x, dpos.y, dpos.z, SoundEvents.BLOCK_GRAVEL_STEP, SoundCategory.PLAYERS, 0.8f, 1.0f);
            }

            // Trigger enemy proximity landmines
            BlockPos bpos = BlockPos.ofFloored(dpos);
            ActiveLandmine mine = activeLandmines.get(bpos);
            if (mine != null && !mine.triggered) {
                boolean isAlly = mine.placerUuid.equals(decoy.placerUuid) ||
                        (teamManager != null && teamManager.areTeammates(mine.placerUuid, decoy.placerUuid));
                if (!isAlly) {
                    mine.triggered = true;
                    sw.playSound(null, bpos.getX() + 0.5, bpos.getY() + 0.2, bpos.getZ() + 0.5,
                            SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON, SoundCategory.BLOCKS, 1.8f, 1.4f);
                }
            }

            if (decoy.ticksRemaining <= 0) {
                activeHoloDecoys.remove(decoy);
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, dpos.x, dpos.y + 0.5, dpos.z, 10, 0.3, 0.3, 0.3, 0.05);
            }
        }

        // 10. Tactical Invisibility Proximity / Line-of-Sight Break (every 4 ticks)
        if (server.getTicks() % 4 == 0) {
            long currentTick = adapter != null ? adapter.getCurrentTick() : server.getTicks();
            var itSmoke = smokeInvisPlayers.entrySet().iterator();
            while (itSmoke.hasNext()) {
                var entry = itSmoke.next();
                UUID uuid = entry.getKey();
                long expiry = entry.getValue();

                if (currentTick > expiry) {
                    itSmoke.remove();
                    continue;
                }

                ServerPlayerEntity target = server.getPlayerManager().getPlayer(uuid);
                if (target == null || !target.isAlive() || target.isSpectator() || !target.hasStatusEffect(StatusEffects.INVISIBILITY)) {
                    itSmoke.remove();
                    continue;
                }

                ServerWorld world = target.getServerWorld();
                Vec3d targetEye = target.getEyePos();
                boolean spotted = false;

                // Check enemy players within 7 blocks
                Box checkNearby = target.getBoundingBox().expand(7.0);
                for (ServerPlayerEntity enemy : world.getEntitiesByClass(ServerPlayerEntity.class, checkNearby, e -> e.isAlive() && !e.isSpectator())) {
                    if (enemy.getUuid().equals(uuid) || (teamManager != null && teamManager.areTeammates(uuid, enemy.getUuid()))) {
                        continue;
                    }

                    double dist = enemy.getEyePos().distanceTo(targetEye);
                    if (dist > 7.0) continue;

                    // Raycast for line of sight
                    HitResult ray = world.raycast(new RaycastContext(
                            enemy.getEyePos(),
                            targetEye,
                            RaycastContext.ShapeType.VISUAL,
                            RaycastContext.FluidHandling.NONE,
                            enemy
                    ));

                    if (ray.getType() == HitResult.Type.MISS) {
                        // Clear line of sight!
                        // If within 3.5m point blank, or enemy is looking roughly towards target (dot > 0.35)
                        Vec3d toTarget = targetEye.subtract(enemy.getEyePos()).normalize();
                        Vec3d enemyLook = enemy.getRotationVec(1.0f);
                        if (dist <= 3.5 || enemyLook.dotProduct(toTarget) > 0.35) {
                            spotted = true;
                            break;
                        }
                    }
                }

                if (spotted) {
                    itSmoke.remove();
                    target.removeStatusEffect(StatusEffects.INVISIBILITY);
                    target.sendMessage(Text.literal("§c👁 Враг заметил вас на близкой дистанции! Невидимость рассеяна."), true);
                    world.playSound(null, target.getX(), target.getY(), target.getZ(),
                            SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1.2f, 1.5f);
                    world.spawnParticles(ParticleTypes.POOF, target.getX(), target.getY() + 1.0, target.getZ(), 10, 0.3, 0.5, 0.3, 0.05);
                }
            }
        }

        // 9. Active Phase Anchors (Visual beacon pillar & ambient pulse)
        var itAnchor = activeAnchors.entrySet().iterator();
        while (itAnchor.hasNext()) {
            var entry = itAnchor.next();
            UUID ownerUuid = entry.getKey();
            ActiveAnchor anchor = entry.getValue();
            long currentTick = adapter != null ? adapter.getCurrentTick() : server.getTicks();
            if (currentTick > anchor.expireTick) {
                itAnchor.remove();
                ServerPlayerEntity owner = server.getPlayerManager().getPlayer(ownerUuid);
                if (owner != null) {
                    owner.sendMessage(Text.literal("§c⚓ [Фазовый Маяк] Время действия маяка истекло!"), true);
                }
                continue;
            }

            ServerWorld sw = server.getOverworld();
            if (sw != null && server.getTicks() % 4 == 0) {
                // Vertical beacon beam
                for (double dy = 0.2; dy <= 8.0; dy += 1.5) {
                    sw.spawnParticles(ParticleTypes.END_ROD, anchor.pos.x, anchor.pos.y + dy, anchor.pos.z, 1, 0.05, 0.05, 0.05, 0.01);
                }
                sw.spawnParticles(ParticleTypes.PORTAL, anchor.pos.x, anchor.pos.y + 0.3, anchor.pos.z, 3, 0.3, 0.2, 0.3, 0.05);

                if (server.getTicks() % 40 == 0) {
                    sw.playSound(null, anchor.pos.x, anchor.pos.y, anchor.pos.z,
                            SoundEvents.BLOCK_RESPAWN_ANCHOR_AMBIENT, SoundCategory.BLOCKS, 0.8f, 1.4f);
                }
            }
        }

        // 11. Active Oil Slicks (8 seconds, extreme slip, blocks jumping, detonates with fire)
        for (ActiveOilSlick slick : activeOilSlicks) {
            slick.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            Vec3d center = slick.center;
            if (slick.ticksRemaining % 5 == 0) {
                sw.spawnParticles(ParticleTypes.SQUID_INK, center.x, center.y + 0.1, center.z, 4, 1.2, 0.05, 1.2, 0.01);
            }

            Box slickBox = new Box(center.x - 3.0, center.y - 1.0, center.z - 3.0, center.x + 3.0, center.y + 2.0, center.z + 3.0);

            boolean ignited = false;
            BlockPos bpos = BlockPos.ofFloored(center);
            for (int dx = -2; dx <= 2 && !ignited; dx++) {
                for (int dz = -2; dz <= 2 && !ignited; dz++) {
                    BlockState bs = sw.getBlockState(bpos.add(dx, 0, dz));
                    BlockState bsUp = sw.getBlockState(bpos.add(dx, 1, dz));
                    if (bs.isOf(Blocks.FIRE) || bs.isOf(Blocks.SOUL_FIRE) || bsUp.isOf(Blocks.FIRE)) {
                        ignited = true;
                    }
                }
            }
            if (!ignited) {
                for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, slickBox, e -> e.isAlive() && e.isOnFire())) {
                    ignited = true;
                    break;
                }
            }

            if (ignited) {
                activeOilSlicks.remove(slick);
                sw.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 0.5, center.z, 1, 0, 0, 0, 0);
                sw.spawnParticles(ParticleTypes.FLAME, center.x, center.y + 0.5, center.z, 40, 2.0, 0.8, 2.0, 0.15);
                sw.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.8f, 1.2f);
                for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, slickBox.expand(1.5), p -> p.isAlive() && !p.isSpectator())) {
                    victim.damage(sw.getDamageSources().onFire(), 5.0f);
                    victim.setOnFireFor(5);
                    victim.sendMessage(Text.literal("§c🔥 Смола сдетонировала адским пламенем!"), true);
                }
                continue;
            }

            for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, slickBox, p -> p.isAlive() && !p.isSpectator())) {
                victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 20, 2, false, false));
                victim.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 20, 250, false, false));
            }

            if (slick.ticksRemaining <= 0) {
                activeOilSlicks.remove(slick);
            }
        }

        // 12. Active Silence Zones (6 seconds, 6m radius)
        for (ActiveSilenceZone zone : activeSilenceZones) {
            zone.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            Vec3d center = zone.center;
            if (zone.ticksRemaining % 4 == 0) {
                sw.spawnParticles(ParticleTypes.PORTAL, center.x, center.y + 1.0, center.z, 6, 2.0, 1.0, 2.0, 0.05);
                sw.spawnParticles(ParticleTypes.SCULK_SOUL, center.x, center.y + 0.5, center.z, 2, 1.8, 0.5, 1.8, 0.02);
            }

            long currentTick = adapter != null ? adapter.getCurrentTick() : server.getTicks();
            Box zoneBox = new Box(center.x - 6.0, center.y - 3.0, center.z - 6.0, center.x + 6.0, center.y + 4.0, center.z + 6.0);
            for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, zoneBox, e -> e.isAlive() && !e.isSpectator())) {
                silencedUntilTick.put(p.getUuid(), currentTick + 25);
            }

            if (zone.ticksRemaining <= 0) {
                activeSilenceZones.remove(zone);
            }
        }

        // 13. Active Orbital Strikes (3 seconds flare -> solar beam)
        for (ActiveOrbitalStrike strike : activeOrbitalStrikes) {
            strike.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;

            Vec3d center = strike.center;
            sw.spawnParticles(ParticleTypes.FLAME, center.x, center.y + 0.3, center.z, 2, 0.1, 0.2, 0.1, 0.02);

            if (strike.ticksRemaining <= 0) {
                activeOrbitalStrikes.remove(strike);
                ServerPlayerEntity thrower = strike.throwerUuid != null ? server.getPlayerManager().getPlayer(strike.throwerUuid) : null;
                detonateOrbitalStrike(sw, center, thrower);
            }
        }

        // 14. Active Berserk Transes (HP drain & no regen)
        long curTick = adapter != null ? adapter.getCurrentTick() : server.getTicks();
        var itBerserk = berserkUntilTick.entrySet().iterator();
        while (itBerserk.hasNext()) {
            var entry = itBerserk.next();
            UUID uuid = entry.getKey();
            long until = entry.getValue();

            if (curTick > until) {
                itBerserk.remove();
                continue;
            }

            ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
            if (player != null && player.isAlive()) {
                player.removeStatusEffect(StatusEffects.REGENERATION);

                if (curTick % 30 == 0) {
                    player.damage(player.getServerWorld().getDamageSources().magic(), 1.0f);
                    player.getServerWorld().spawnParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 1.0, player.getZ(), 5, 0.2, 0.3, 0.2, 0.05);
                }
            }
        }

        // 15. Active Respite Channels (3 seconds channeling)
        var itRespite = activeRespiteChannels.entrySet().iterator();
        while (itRespite.hasNext()) {
            var entry = itRespite.next();
            UUID uuid = entry.getKey();
            RespiteChannelState ch = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
            if (player == null || !player.isAlive()) {
                itRespite.remove();
                continue;
            }
            if (player.getPos().squaredDistanceTo(ch.startPos) > 0.3) {
                itRespite.remove();
                player.sendMessage(Text.literal("§c🏃 Движение прервало исцеление Кристалла Передышки!"), true);
                continue;
            }
            ch.ticksRemaining--;
            if (ch.ticksRemaining % 10 == 0) {
                player.getServerWorld().spawnParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 0.8, player.getZ(), 4, 0.3, 0.3, 0.3, 0.02);
            }
            if (ch.ticksRemaining <= 0) {
                itRespite.remove();
                player.heal(4.0f);
                player.getServerWorld().spawnParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.2, player.getZ(), 8, 0.4, 0.4, 0.4, 0.05);
                player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.4f, 1.4f);
                player.sendMessage(Text.literal("§d💎 [Кристалл Передышки] Исцеление завершено (+4 HP)!"), true);
            }
        }

        // 16. Active Barricades
        for (BarricadeBlock b : activeBarricades) {
            b.ticksRemaining--;
            if (b.ticksRemaining <= 0) {
                activeBarricades.remove(b);
                ServerWorld sw = server.getOverworld();
                if (sw != null && sw.getBlockState(b.pos).isOf(Blocks.BRICKS)) {
                    sw.setBlockState(b.pos, b.originalState != null ? b.originalState : Blocks.AIR.getDefaultState());
                    sw.spawnParticles(ParticleTypes.POOF, b.pos.getX() + 0.5, b.pos.getY() + 0.5, b.pos.getZ() + 0.5, 5, 0.2, 0.2, 0.2, 0.02);
                }
            }
        }

        // 17. Active Warning Bells (6m enemy proximity scan)
        var itBells = activeWarningBells.entrySet().iterator();
        while (itBells.hasNext()) {
            var entry = itBells.next();
            BlockPos bpos = entry.getKey();
            ActiveWarningBell bell = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (!sw.getBlockState(bpos).isOf(Blocks.BELL)) {
                itBells.remove();
                continue;
            }
            Box scan = new Box(bpos).expand(6.0);
            for (ServerPlayerEntity enemy : sw.getEntitiesByClass(ServerPlayerEntity.class, scan, p -> p.isAlive() && !p.isSpectator())) {
                boolean isAlly = bell.placerUuid.equals(enemy.getUuid()) || (teamManager != null && teamManager.areTeammates(bell.placerUuid, enemy.getUuid()));
                if (!isAlly) {
                    itBells.remove();
                    sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                    sw.playSound(null, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, SoundEvents.BLOCK_BELL_USE, SoundCategory.BLOCKS, 2.0f, 1.2f);
                    sw.spawnParticles(ParticleTypes.FLASH, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, 2, 0, 0, 0, 0);
                    ServerPlayerEntity placer = server.getPlayerManager().getPlayer(bell.placerUuid);
                    if (placer != null) {
                        placer.sendMessage(Text.literal("§6🔔 [Колокол Тревоги] Обнаружен враг: §e" + enemy.getName().getString()), false);
                    }
                    break;
                }
            }
        }

        // 18. Active Thorn Brambles (3x3 slow + damage)
        for (ThornBrambleZone tb : activeThornBrambles) {
            tb.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (tb.ticksRemaining % 10 == 0) {
                sw.spawnParticles(ParticleTypes.CRIMSON_SPORE, tb.center.getX() + 0.5, tb.center.getY() + 0.3, tb.center.getZ() + 0.5, 6, 1.2, 0.2, 1.2, 0.02);
            }
            if (tb.ticksRemaining % 20 == 0) {
                Box box = new Box(tb.center).expand(1.8, 1.2, 1.8);
                for (ServerPlayerEntity victim : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                    if (!tb.placerUuid.equals(victim.getUuid()) && (teamManager == null || !teamManager.areTeammates(tb.placerUuid, victim.getUuid()))) {
                        victim.damage(sw.getDamageSources().sweetBerryBush(), 1.0f);
                        victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 0, false, true));
                    }
                }
            }
            if (tb.ticksRemaining <= 0) {
                activeThornBrambles.remove(tb);
            }
        }

        // 19. Active Barrier Walls
        for (BarrierWall wall : activeBarrierWalls) {
            wall.ticksRemaining--;
            if (wall.ticksRemaining <= 0) {
                activeBarrierWalls.remove(wall);
                ServerWorld sw = server.getOverworld();
                if (sw != null) {
                    for (BlockPos p : wall.blocks) {
                        if (sw.getBlockState(p).isOf(Blocks.TINTED_GLASS)) {
                            sw.setBlockState(p, Blocks.AIR.getDefaultState());
                            sw.spawnParticles(ParticleTypes.POOF, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 2, 0.1, 0.1, 0.1, 0.02);
                        }
                    }
                }
            }
        }

        // 20. Active Squad Hearts (8s aura heal)
        for (SquadHeartAura sh : activeSquadHearts) {
            sh.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            ServerPlayerEntity user = server.getPlayerManager().getPlayer(sh.userUuid);
            if (user != null && user.isAlive()) {
                if (sh.ticksRemaining % 20 == 0) {
                    sw.spawnParticles(ParticleTypes.HEART, user.getX(), user.getY() + 1.2, user.getZ(), 6, 1.5, 0.5, 1.5, 0.05);
                    sw.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BLOCK_CONDUIT_AMBIENT, SoundCategory.PLAYERS, 1.0f, 1.4f);
                    Box box = user.getBoundingBox().expand(6.0);
                    for (ServerPlayerEntity ally : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                        if (ally.getUuid().equals(user.getUuid()) || (teamManager != null && teamManager.areTeammates(user.getUuid(), ally.getUuid()))) {
                            ally.heal(2.0f);
                        }
                    }
                }
            }
            if (sh.ticksRemaining <= 0) {
                activeSquadHearts.remove(sh);
            }
        }

        // 21. Active Phoenix Eggs
        var itEggs = activePhoenixEggs.entrySet().iterator();
        while (itEggs.hasNext()) {
            var entry = itEggs.next();
            BlockPos bpos = entry.getKey();
            PhoenixEggTotem egg = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (!sw.getBlockState(bpos).isOf(Blocks.SNIFFER_EGG)) {
                itEggs.remove();
                continue;
            }
            egg.ticksRemaining--;
            if (egg.ticksRemaining % 15 == 0) {
                sw.spawnParticles(ParticleTypes.FLAME, bpos.getX() + 0.5, bpos.getY() + 0.8, bpos.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.02);
            }
            if (egg.ticksRemaining <= 0) {
                itEggs.remove();
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.02);
            }
        }

        // 22. Active Shelter Trees (10s safe zone 4m)
        var itTrees = activeShelterTrees.entrySet().iterator();
        while (itTrees.hasNext()) {
            var entry = itTrees.next();
            BlockPos bpos = entry.getKey();
            ShelterTreeZone tree = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (!sw.getBlockState(bpos).isOf(Blocks.OAK_SAPLING)) {
                itTrees.remove();
                continue;
            }
            tree.ticksRemaining--;
            if (tree.ticksRemaining % 10 == 0) {
                sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, bpos.getX() + 0.5, bpos.getY() + 0.6, bpos.getZ() + 0.5, 4, 1.2, 0.4, 1.2, 0.02);
            }
            if (tree.ticksRemaining % 20 == 0) {
                Box box = new Box(bpos).expand(4.0);
                for (ServerPlayerEntity ally : sw.getEntitiesByClass(ServerPlayerEntity.class, box, p -> p.isAlive() && !p.isSpectator())) {
                    if (tree.placerUuid.equals(ally.getUuid()) || (teamManager != null && teamManager.areTeammates(tree.placerUuid, ally.getUuid()))) {
                        ally.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 40, 0, false, true));
                        ally.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40, 0, false, true));
                    }
                }
            }
            if (tree.ticksRemaining <= 0) {
                itTrees.remove();
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                sw.spawnParticles(ParticleTypes.POOF, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.02);
            }
        }

        // 23. Active Portals (10s duration, bidirectional)
        for (PortalPair portal : activePortals) {
            portal.ticksRemaining--;
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (portal.ticksRemaining % 4 == 0) {
                sw.spawnParticles(ParticleTypes.PORTAL, portal.posA.x, portal.posA.y + 0.5, portal.posA.z, 5, 0.3, 0.4, 0.3, 0.05);
                sw.spawnParticles(ParticleTypes.PORTAL, portal.posB.x, portal.posB.y + 0.5, portal.posB.z, 5, 0.3, 0.4, 0.3, 0.05);
            }
            long cur = adapter != null ? adapter.getCurrentTick() : 0;
            for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, new Box(portal.posA.x - 1, portal.posA.y - 1, portal.posA.z - 1, portal.posA.x + 1, portal.posA.y + 2, portal.posA.z + 1), e -> e.isAlive() && !e.isSpectator())) {
                Long cd = portal.teleportCooldown.get(p.getUuid());
                if (cd == null || cur > cd) {
                    portal.teleportCooldown.put(p.getUuid(), cur + 30);
                    p.teleport(portal.posB.x, portal.posB.y, portal.posB.z, true);
                    sw.playSound(null, portal.posB.x, portal.posB.y, portal.posB.z, SoundEvents.BLOCK_PORTAL_TRAVEL, SoundCategory.PLAYERS, 1.0f, 1.6f);
                }
            }
            for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, new Box(portal.posB.x - 1, portal.posB.y - 1, portal.posB.z - 1, portal.posB.x + 1, portal.posB.y + 2, portal.posB.z + 1), e -> e.isAlive() && !e.isSpectator())) {
                Long cd = portal.teleportCooldown.get(p.getUuid());
                if (cd == null || cur > cd) {
                    portal.teleportCooldown.put(p.getUuid(), cur + 30);
                    p.teleport(portal.posA.x, portal.posA.y, portal.posA.z, true);
                    sw.playSound(null, portal.posA.x, portal.posA.y, portal.posA.z, SoundEvents.BLOCK_PORTAL_TRAVEL, SoundCategory.PLAYERS, 1.0f, 1.6f);
                }
            }
            if (portal.ticksRemaining <= 0) {
                activePortals.remove(portal);
            }
        }

        // 24. Active Recall Beacons (30s field beacon)
        var itRecallB = activeRecallBeacons.entrySet().iterator();
        while (itRecallB.hasNext()) {
            var entry = itRecallB.next();
            BlockPos bpos = entry.getKey();
            ActiveRecallBeacon beacon = entry.getValue();
            ServerWorld sw = server.getOverworld();
            if (sw == null) continue;
            if (!sw.getBlockState(bpos).isOf(Blocks.BEACON)) {
                itRecallB.remove();
                continue;
            }
            beacon.ticksRemaining--;
            if (beacon.ticksRemaining % 8 == 0) {
                sw.spawnParticles(ParticleTypes.END_ROD, bpos.getX() + 0.5, bpos.getY() + 1.2, bpos.getZ() + 0.5, 2, 0.1, 0.3, 0.1, 0.02);
            }
            if (beacon.ticksRemaining <= 0) {
                itRecallB.remove();
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                sw.playSound(null, bpos.getX() + 0.5, bpos.getY() + 0.5, bpos.getZ() + 0.5, SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.BLOCKS, 1.2f, 1.0f);
            }
        }

        // 25. Active Camouflage (15s immobile camouflage)
        var itCamo = activeCamouflage.entrySet().iterator();
        while (itCamo.hasNext()) {
            var entry = itCamo.next();
            UUID uuid = entry.getKey();
            CamouflageState camo = entry.getValue();
            long current = adapter != null ? adapter.getCurrentTick() : 0;
            if (current > camo.expireTick) {
                itCamo.remove();
                ServerPlayerEntity p = server.getPlayerManager().getPlayer(uuid);
                if (p != null) {
                    p.removeStatusEffect(StatusEffects.INVISIBILITY);
                    p.sendMessage(Text.literal("§a🌿 Время маскировки истекло."), true);
                }
                continue;
            }
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(uuid);
            if (p != null && p.getPos().squaredDistanceTo(camo.startPos) > 0.08) {
                itCamo.remove();
                p.removeStatusEffect(StatusEffects.INVISIBILITY);
                p.sendMessage(Text.literal("§a🌿 Движение прервало маскировку!"), true);
            }
        }

        // 26. Active Observer Masks (8s crosshair analysis)
        if (server.getTicks() % 10 == 0) {
            var itMask = activeObserverMasks.entrySet().iterator();
            while (itMask.hasNext()) {
                var entry = itMask.next();
                UUID uuid = entry.getKey();
                long exp = entry.getValue();
                long current = adapter != null ? adapter.getCurrentTick() : 0;
                if (current > exp) {
                    itMask.remove();
                    continue;
                }
                ServerPlayerEntity p = server.getPlayerManager().getPlayer(uuid);
                if (p != null && p.isAlive()) {
                    HitResult hit = p.raycast(20.0, 0.0f, false);
                    Box box = p.getBoundingBox().stretch(p.getRotationVec(1.0f).multiply(20.0)).expand(1.0);
                    for (ServerPlayerEntity enemy : p.getServerWorld().getEntitiesByClass(ServerPlayerEntity.class, box, e -> e.isAlive() && !e.isSpectator())) {
                        if (!enemy.getUuid().equals(p.getUuid()) && (teamManager == null || !teamManager.areTeammates(p.getUuid(), enemy.getUuid()))) {
                            p.sendMessage(Text.literal(String.format("§e🎭 [Маска] %s | HP: §a%.1f§7/§c%.1f §7| Броня: §b%d",
                                    enemy.getName().getString(), enemy.getHealth(), enemy.getMaxHealth(), enemy.getArmor())), true);
                            break;
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // 32 Tactical Items Action Methods
    // ---------------------------------------------------------

    public boolean useReturnSeed(ServerPlayerEntity spe, ItemStack held) {
        UUID uuid = spe.getUuid();
        long curTick = adapter != null ? adapter.getCurrentTick() : 0;
        ReturnSeedState state = activeReturnSeeds.get(uuid);
        if (state != null && curTick <= state.expireTick && spe.getPos().distanceTo(state.pos) <= 20.0) {
            activeReturnSeeds.remove(uuid);
            spe.teleport(state.pos.x, state.pos.y, state.pos.z, true);
            spe.heal(2.0f);
            spe.getServerWorld().spawnParticles(ParticleTypes.PORTAL, state.pos.x, state.pos.y + 0.5, state.pos.z, 25, 0.4, 0.4, 0.4, 0.1);
            spe.getServerWorld().playSound(null, state.pos.x, state.pos.y, state.pos.z, SoundEvents.ITEM_CHORUS_FRUIT_TELEPORT, SoundCategory.PLAYERS, 1.2f, 1.2f);
            spe.sendMessage(Text.literal("§a🌱 [Семя Возвращения] Вы вернулись к точке привязки (+2 HP)!"), true);
            if (!spe.isCreative()) held.decrement(1);
            return true;
        } else {
            activeReturnSeeds.put(uuid, new ReturnSeedState(spe.getPos(), curTick + 600)); // 30s
            spe.getServerWorld().spawnParticles(ParticleTypes.HAPPY_VILLAGER, spe.getX(), spe.getY() + 0.2, spe.getZ(), 12, 0.3, 0.1, 0.3, 0.05);
            spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_GRASS_PLACE, SoundCategory.PLAYERS, 1.2f, 1.4f);
            spe.sendMessage(Text.literal("§a🌱 [Семя Возвращения] Точка возврата зафиксирована (30с)! Кликните снова в пределах 20м для возврата."), true);
            return true;
        }
    }

    public boolean useScoutFirefly(ServerPlayerEntity spe, ItemStack held) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d start = spe.getEyePos();
        Vec3d dir = spe.getRotationVec(1.0f);
        int revealedTraps = 0;

        for (double d = 1.0; d <= 12.0; d += 0.8) {
            Vec3d pt = start.add(dir.multiply(d));
            sw.spawnParticles(ParticleTypes.GLOW, pt.x, pt.y, pt.z, 2, 0.1, 0.1, 0.1, 0.01);
            sw.spawnParticles(ParticleTypes.END_ROD, pt.x, pt.y, pt.z, 1, 0.05, 0.05, 0.05, 0.01);
        }

        Vec3d end = start.add(dir.multiply(12.0));
        Box scanBox = new Box(end.x - 8.0, end.y - 8.0, end.z - 8.0, end.x + 8.0, end.y + 8.0, end.z + 8.0);

        for (BlockPos p : activeC4Charges.keySet()) {
            if (scanBox.contains(p.toCenterPos())) {
                sw.spawnParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 10, 0.2, 0.2, 0.2, 0.05);
                revealedTraps++;
            }
        }
        for (BlockPos p : activeLandmines.keySet()) {
            if (scanBox.contains(p.toCenterPos())) {
                sw.spawnParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 10, 0.2, 0.2, 0.2, 0.05);
                revealedTraps++;
            }
        }
        for (BlockPos p : activeThornTraps.keySet()) {
            if (scanBox.contains(p.toCenterPos())) {
                sw.spawnParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 10, 0.2, 0.2, 0.2, 0.05);
                revealedTraps++;
            }
        }
        for (BlockPos p : activeWebSnares.keySet()) {
            if (scanBox.contains(p.toCenterPos())) {
                sw.spawnParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 10, 0.2, 0.2, 0.2, 0.05);
                revealedTraps++;
            }
        }
        for (BlockPos p : activeWarningBells.keySet()) {
            if (scanBox.contains(p.toCenterPos())) {
                sw.spawnParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 10, 0.2, 0.2, 0.2, 0.05);
                revealedTraps++;
            }
        }

        for (ServerPlayerEntity target : sw.getEntitiesByClass(ServerPlayerEntity.class, scanBox, p -> p.isAlive() && !p.isSpectator())) {
            if (teamManager == null || !teamManager.areTeammates(spe.getUuid(), target.getUuid())) {
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 160, 0, false, true));
            }
        }

        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_ALLAY_AMBIENT_WITH_ITEM, SoundCategory.PLAYERS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§e✨ [Светлячок-Разведчик] Путь освещен! Обнаружено вражеских ловушек: §f" + revealedTraps), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useRespiteCrystal(ServerPlayerEntity spe, ItemStack held) {
        if (activeRespiteChannels.containsKey(spe.getUuid())) {
            spe.sendMessage(Text.literal("§d⏳ Исцеление уже поддерживается..."), true);
            return false;
        }
        activeRespiteChannels.put(spe.getUuid(), new RespiteChannelState(spe.getPos(), 60)); // 3s
        spe.sendMessage(Text.literal("§d💎 [Кристалл Передышки] Каст исцеления начат (3с без движения и урона)..."), true);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.2f, 1.2f);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useRunicPatch(ServerPlayerEntity spe, ItemStack held) {
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 80, 0, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.ENCHANT, spe.getX(), spe.getY() + 1.0, spe.getZ(), 20, 0.4, 0.4, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), SoundCategory.PLAYERS, 1.2f, 1.2f);
        spe.sendMessage(Text.literal("§6🛡 [Руническая Заплатка] Щит поглощения 4 HP активен на 4 секунды!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useVigorShroom(ServerPlayerEntity spe, ItemStack held) {
        spe.removeStatusEffect(StatusEffects.SLOWNESS);
        spe.removeStatusEffect(StatusEffects.MINING_FATIGUE);
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 80, 0, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.COMPOSTER, spe.getX(), spe.getY() + 0.5, spe.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.PLAYERS, 1.2f, 1.2f);
        spe.sendMessage(Text.literal("§c🍄 [Гриб Бодрости] Замедление снято! +Скорость I на 4 секунды."), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useTrailCompass(ServerPlayerEntity spe, ItemStack held) {
        UUID attackerId = lastDamagedByAttacker.get(spe.getUuid());
        if (attackerId == null) {
            spe.sendMessage(Text.literal("§3🧭 [Компас] Следов недавнего атакующего не обнаружено."), true);
            return false;
        }
        ServerPlayerEntity attacker = spe.getServerWorld().getServer().getPlayerManager().getPlayer(attackerId);
        if (attacker == null || !attacker.isAlive()) {
            spe.sendMessage(Text.literal("§3🧭 [Компас] Атаковавший игрок вне досягаемости."), true);
            return false;
        }
        double dist = spe.getPos().distanceTo(attacker.getPos());
        Vec3d dir = attacker.getPos().subtract(spe.getPos()).normalize();
        for (double d = 1.0; d <= Math.min(10.0, dist); d += 1.0) {
            Vec3d pt = spe.getEyePos().add(dir.multiply(d));
            spe.getServerWorld().spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }
        spe.sendMessage(Text.literal(String.format("§3🧭 [Компас] След ведет к §e%s §7(дистанция: §f%.1fм§7)", attacker.getName().getString(), dist)), true);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_LODESTONE_COMPASS_LOCK, SoundCategory.PLAYERS, 1.2f, 1.5f);
        return true;
    }

    public boolean useAnchorStone(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 60; // 3s
        activeAnchorStones.put(spe.getUuid(), exp);
        spe.getServerWorld().spawnParticles(ParticleTypes.CRIT, spe.getX(), spe.getY() + 0.2, spe.getZ(), 10, 0.3, 0.1, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_ANVIL_PLACE, SoundCategory.PLAYERS, 1.0f, 1.8f);
        spe.sendMessage(Text.literal("§8⚓ [Камень Якоря] -70% к получаемому отбрасыванию на 3 секунды!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployPocketBarricade(ServerWorld sw, BlockPos pos, Direction side, ServerPlayerEntity spe) {
        Direction facing = spe.getHorizontalFacing();
        Direction perp = facing.rotateYClockwise();
        for (int offset = -1; offset <= 1; offset++) {
            BlockPos bpos = pos.offset(perp, offset);
            BlockState orig = sw.getBlockState(bpos);
            if (orig.isAir() || orig.isLiquid() || orig.isReplaceable()) {
                sw.setBlockState(bpos, Blocks.BRICKS.getDefaultState());
                activeBarricades.add(new BarricadeBlock(bpos, orig, 400)); // 20s
            }
        }
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.BLOCKS, 1.2f, 1.0f);
        spe.sendMessage(Text.literal("§c🧱 [Карманная Баррикада] Баррикада из 3 блоков возведена на 20 секунд!"), true);
    }

    public boolean useSapperBeetle(ServerPlayerEntity spe, ItemStack held) {
        ServerWorld sw = spe.getServerWorld();
        Vec3d start = spe.getPos();
        Vec3d dir = spe.getRotationVec(1.0f);
        boolean defused = false;

        for (double d = 0.5; d <= 8.0 && !defused; d += 0.5) {
            Vec3d pt = start.add(dir.multiply(d));
            BlockPos bpos = BlockPos.ofFloored(pt);
            sw.spawnParticles(ParticleTypes.CRIT, pt.x, pt.y + 0.2, pt.z, 2, 0.1, 0.05, 0.1, 0.01);

            if (activeC4Charges.containsKey(bpos)) {
                defuseC4(sw, bpos, spe);
                defused = true;
            } else if (activeLandmines.containsKey(bpos)) {
                activeLandmines.remove(bpos);
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                defused = true;
            } else if (activeThornTraps.containsKey(bpos)) {
                activeThornTraps.remove(bpos);
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                defused = true;
            } else if (activeWebSnares.containsKey(bpos)) {
                activeWebSnares.remove(bpos);
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                defused = true;
            } else if (activeAlarmTraps.containsKey(bpos)) {
                activeAlarmTraps.remove(bpos);
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                defused = true;
            } else if (activeWarningBells.containsKey(bpos)) {
                activeWarningBells.remove(bpos);
                sw.setBlockState(bpos, Blocks.AIR.getDefaultState());
                defused = true;
            }
        }

        if (defused) {
            sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 1.2f, 1.2f);
            spe.sendMessage(Text.literal("§2🪲 [Жук-Сапёр] Вражеская ловушка успешно обнаружена и обезврежена!"), true);
        } else {
            sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_SPIDER_STEP, SoundCategory.PLAYERS, 1.0f, 1.4f);
            spe.sendMessage(Text.literal("§2🪲 [Жук-Сапёр] Ловушек на пути следования не обнаружено."), true);
        }
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useTempoHourglass(ServerPlayerEntity spe, ItemStack held) {
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.HASTE, 100, 0, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.ELECTRIC_SPARK, spe.getX(), spe.getY() + 1.0, spe.getZ(), 20, 0.3, 0.5, 0.3, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.PLAYERS, 1.2f, 1.8f);
        spe.sendMessage(Text.literal("§e⏳ [Песочные Часы Темпа] Спешка I активирована на 5 секунд!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployWarningBell(ServerWorld sw, BlockPos pos, ServerPlayerEntity spe) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(spe.getUuid()) != null ? teamManager.getPlayerTeam(spe.getUuid()).getId() : null) : null;
        sw.setBlockState(pos, Blocks.BELL.getDefaultState());
        activeWarningBells.put(pos, new ActiveWarningBell(pos, spe.getUuid(), teamId));
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_ANVIL_PLACE, SoundCategory.BLOCKS, 1.0f, 1.2f);
        spe.sendMessage(Text.literal("§6🔔 [Колокол Тревоги] Колокол установлен! Оповестит при приближении врага на 6м."), true);
    }

    public boolean useDiversionMirror(ServerPlayerEntity spe, ItemStack held) {
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 40, 1, false, true));
        Vec3d look = spe.getRotationVec(1.0f);
        spe.setVelocity(look.x * 0.9, 0.25, look.z * 0.9);
        spe.velocityModified = true;
        spe.getServerWorld().spawnParticles(ParticleTypes.SOUL, spe.getX(), spe.getY() + 1.0, spe.getZ(), 15, 0.3, 0.5, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_GLASS_BREAK, SoundCategory.PLAYERS, 1.2f, 1.6f);
        spe.sendMessage(Text.literal("§b🪞 [Зеркало Отвода] Зеркальный образ создан! Совершен тактический рывок."), true);
        return true;
    }

    public void deployThornSeed(ServerWorld sw, BlockPos center, ServerPlayerEntity spe) {
        activeThornBrambles.add(new ThornBrambleZone(center, spe.getUuid(), 240)); // 12s
        sw.playSound(null, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, SoundEvents.BLOCK_SWEET_BERRY_BUSH_PLACE, SoundCategory.BLOCKS, 1.2f, 1.0f);
        spe.sendMessage(Text.literal("§4🌿 [Семя Шипов] Колючие заросли 3х3 разрослись на 12 секунд!"), true);
    }

    public boolean useSecondWindSpark(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 160; // 8s
        activeSecondWindSparks.put(spe.getUuid(), exp);
        spe.getServerWorld().spawnParticles(ParticleTypes.FIREWORK, spe.getX(), spe.getY() + 1.0, spe.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, 1.0f, 1.4f);
        spe.sendMessage(Text.literal("§6✨ [Искра Второго Дыхания] Заряжена на 8с! При уроне активирует Скорость II и Регенерацию."), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useMagneticDisk(ServerPlayerEntity spe, ItemStack held) {
        Box box = spe.getBoundingBox().expand(5.0);
        List<ItemEntity> items = spe.getServerWorld().getEntitiesByClass(ItemEntity.class, box, e -> e.isAlive() && !e.cannotPickup());
        for (ItemEntity item : items) {
            Vec3d toPlayer = spe.getEyePos().subtract(item.getPos()).normalize().multiply(0.8);
            item.setVelocity(toPlayer);
            item.velocityModified = true;
        }
        spe.getServerWorld().spawnParticles(ParticleTypes.REVERSE_PORTAL, spe.getX(), spe.getY() + 0.5, spe.getZ(), 20, 1.5, 0.5, 1.5, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§e🧲 [Магнитный Диск] Притянуто лежащих ресурсов: §f" + items.size()), true);
        return true;
    }

    public boolean useLightStepElixir(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 120; // 6s
        activeLightStep.put(spe.getUuid(), exp);
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 120, 0, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.POOF, spe.getX(), spe.getY() + 0.2, spe.getZ(), 10, 0.3, 0.1, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_GENERIC_DRINK, SoundCategory.PLAYERS, 1.2f, 1.2f);
        spe.sendMessage(Text.literal("§a🍃 [Эликсир Лёгкого Шага] Бесшумный шаг и защита от замедлений на 6 секунд!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployPortableBarrier(ServerWorld sw, BlockPos pos, Direction side, ServerPlayerEntity spe) {
        Direction facing = spe.getHorizontalFacing();
        Direction perp = facing.rotateYClockwise();
        List<BlockPos> blocks = new ArrayList<>();
        for (int dy = 0; dy <= 2; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                BlockPos bpos = pos.offset(perp, dx).up(dy);
                if (sw.getBlockState(bpos).isAir() || sw.getBlockState(bpos).isReplaceable()) {
                    sw.setBlockState(bpos, Blocks.TINTED_GLASS.getDefaultState());
                    blocks.add(bpos);
                }
            }
        }
        activeBarrierWalls.add(new BarrierWall(blocks, 120)); // 6s
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 1.2f, 1.5f);
        spe.sendMessage(Text.literal("§9🛡 [Переносной Барьер] Защитная стена 3х3 установлена на 6 секунд!"), true);
    }

    public boolean usePhaseLantern(ServerPlayerEntity spe, ItemStack held) {
        ServerWorld sw = spe.getServerWorld();
        BlockPos center = spe.getBlockPos();
        for (int dx = -10; dx <= 10; dx += 2) {
            for (int dz = -10; dz <= 10; dz += 2) {
                for (int dy = -3; dy <= 4; dy += 2) {
                    BlockPos p = center.add(dx, dy, dz);
                    if (!sw.getBlockState(p).isAir()) {
                        sw.spawnParticles(ParticleTypes.SOUL, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 1, 0, 0, 0, 0);
                    }
                }
            }
        }
        sw.playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_CAMPFIRE_CRACKLE, SoundCategory.PLAYERS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§3🏮 [Фазовый Фонарь] Сканирование области 10м завершено (5с подсветка блоков)!"), true);
        return true;
    }

    public boolean useDischargeCell(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 200; // 10s
        activeDischargeCells.put(spe.getUuid(), exp);
        spe.getServerWorld().spawnParticles(ParticleTypes.ELECTRIC_SPARK, spe.getX(), spe.getY() + 1.0, spe.getZ(), 20, 0.4, 0.4, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_COPPER_HIT, SoundCategory.PLAYERS, 1.4f, 1.6f);
        spe.sendMessage(Text.literal("§6⚡ [Разрядный Накопитель] Следующий удар заряжен кинетическим разрядом (+2 урона и отбрасывание)!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useLastChanceFlower(ServerPlayerEntity spe, ItemStack held) {
        if (spe.getHealth() > 5.0f) {
            spe.sendMessage(Text.literal("§c⚠ Цветок Последнего Шанса можно использовать только при <25% HP (<5 HP)!"), true);
            return false;
        }
        spe.heal(3.0f);
        spe.removeStatusEffect(StatusEffects.SLOWNESS);
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40, 0, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.HEART, spe.getX(), spe.getY() + 1.0, spe.getZ(), 10, 0.4, 0.4, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 0.8f, 1.8f);
        spe.sendMessage(Text.literal("§c🌹 [Цветок Последнего Шанса] Экстренное исцеление +3 HP и Стойкость активированы!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useCourierDrone(ServerPlayerEntity spe, ItemStack held) {
        spe.getServerWorld().spawnParticles(ParticleTypes.PORTAL, spe.getX(), spe.getY() + 1.2, spe.getZ(), 20, 0.4, 0.4, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_ALLAY_ITEM_TAKEN, SoundCategory.PLAYERS, 1.4f, 1.4f);
        spe.sendMessage(Text.literal("§2📦 [Дрон-Курьер] Ресурсы отправлены на базу!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useStabilityCrystal(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 100; // 5s
        activeStabilityCrystals.put(spe.getUuid(), exp);
        spe.removeStatusEffect(StatusEffects.SLOWNESS);
        spe.removeStatusEffect(StatusEffects.MINING_FATIGUE);
        spe.getServerWorld().spawnParticles(ParticleTypes.END_ROD, spe.getX(), spe.getY() + 1.0, spe.getZ(), 25, 0.4, 0.6, 0.4, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_AMETHYST_CLUSTER_HIT, SoundCategory.PLAYERS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§f💎 [Кристалл Устойчивости] Иммунитет к замедлениям и отбрасыванию на 5 секунд!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useCamouflagingSeed(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 300; // 15s
        activeCamouflage.put(spe.getUuid(), new CamouflageState(spe.getPos(), exp));
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 300, 0, false, false));
        spe.getServerWorld().spawnParticles(ParticleTypes.COMPOSTER, spe.getX(), spe.getY() + 0.5, spe.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_MOSS_PLACE, SoundCategory.PLAYERS, 1.2f, 1.4f);
        spe.sendMessage(Text.literal("§a🌿 [Семя Маскировки] Маскировка активна на 15с! Оставайтесь неподвижны."), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public boolean useHunterChronometer(ServerPlayerEntity spe, ItemStack held) {
        int trapCount = 0;
        Box scan = spe.getBoundingBox().expand(12.0);
        for (BlockPos p : activeLandmines.keySet()) if (scan.contains(p.toCenterPos())) trapCount++;
        for (BlockPos p : activeThornTraps.keySet()) if (scan.contains(p.toCenterPos())) trapCount++;
        for (BlockPos p : activeWebSnares.keySet()) if (scan.contains(p.toCenterPos())) trapCount++;
        for (BlockPos p : activeWarningBells.keySet()) if (scan.contains(p.toCenterPos())) trapCount++;

        spe.sendMessage(Text.literal(String.format("§b⏱ [Хронометр] Обнаружено активных ловушек в 12м: §f%d", trapCount)), true);
        spe.getServerWorld().spawnParticles(ParticleTypes.ENCHANT, spe.getX(), spe.getY() + 1.0, spe.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_LODESTONE_COMPASS_LOCK, SoundCategory.PLAYERS, 1.2f, 1.8f);
        return true;
    }

    public boolean useSquadHeart(ServerPlayerEntity spe, ItemStack held) {
        activeSquadHearts.add(new SquadHeartAura(spe.getUuid(), 160)); // 8s
        spe.getServerWorld().spawnParticles(ParticleTypes.HEART, spe.getX(), spe.getY() + 1.5, spe.getZ(), 15, 0.5, 0.5, 0.5, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_CONDUIT_ACTIVATE, SoundCategory.PLAYERS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§b💙 [Сердце Отряда] Аура исцеления союзников активирована на 8 секунд!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployPhoenixEgg(ServerWorld sw, BlockPos pos, ServerPlayerEntity spe) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(spe.getUuid()) != null ? teamManager.getPlayerTeam(spe.getUuid()).getId() : null) : null;
        sw.setBlockState(pos, Blocks.SNIFFER_EGG.getDefaultState());
        activePhoenixEggs.put(pos, new PhoenixEggTotem(pos, spe.getUuid(), teamId, 400)); // 20s
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_SNIFFER_EGG_CRACK, SoundCategory.BLOCKS, 1.4f, 1.2f);
        spe.sendMessage(Text.literal("§6🥚 [Яйцо Феникса] Тотем возрождения установлен на 20 секунд!"), true);
    }

    public boolean useRewindSigil(ServerPlayerEntity spe, ItemStack held) {
        spe.removeStatusEffect(StatusEffects.WITHER);
        spe.removeStatusEffect(StatusEffects.POISON);
        spe.removeStatusEffect(StatusEffects.SLOWNESS);
        spe.removeStatusEffect(StatusEffects.WEAKNESS);
        spe.removeStatusEffect(StatusEffects.BLINDNESS);
        spe.removeStatusEffect(StatusEffects.NAUSEA);
        spe.removeStatusEffect(StatusEffects.MINING_FATIGUE);
        spe.removeStatusEffect(StatusEffects.DARKNESS);
        spe.getServerWorld().spawnParticles(ParticleTypes.REVERSE_PORTAL, spe.getX(), spe.getY() + 1.0, spe.getZ(), 25, 0.4, 0.6, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, 1.2f, 1.6f);
        spe.sendMessage(Text.literal("§d📜 [Печать Отката] Все негативные эффекты развеяны!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployShelterTree(ServerWorld sw, BlockPos pos, ServerPlayerEntity spe) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(spe.getUuid()) != null ? teamManager.getPlayerTeam(spe.getUuid()).getId() : null) : null;
        sw.setBlockState(pos, Blocks.OAK_SAPLING.getDefaultState());
        activeShelterTrees.put(pos, new ShelterTreeZone(pos, spe.getUuid(), teamId, 200, 12.0f)); // 10s
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_GRASS_PLACE, SoundCategory.BLOCKS, 1.4f, 0.8f);
        spe.sendMessage(Text.literal("§a🌳 [Древо Убежища] Купол убежища возведен на 10 секунд!"), true);
    }

    public boolean useObserverMask(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 160; // 8s
        activeObserverMasks.put(spe.getUuid(), exp);
        spe.getServerWorld().spawnParticles(ParticleTypes.GLOW, spe.getX(), spe.getY() + 1.5, spe.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ENTITY_ENDER_EYE_DEATH, SoundCategory.PLAYERS, 1.2f, 1.5f);
        spe.sendMessage(Text.literal("§e🎭 [Маска Наблюдателя] Анализ здоровья целей активен на 8 секунд!"), true);
        return true;
    }

    public boolean usePortablePortal(ServerPlayerEntity spe, ItemStack held) {
        UUID uuid = spe.getUuid();
        Vec3d nodeA = pendingPortalA.get(uuid);
        if (nodeA == null) {
            pendingPortalA.put(uuid, spe.getPos());
            spe.getServerWorld().spawnParticles(ParticleTypes.PORTAL, spe.getX(), spe.getY() + 0.2, spe.getZ(), 20, 0.3, 0.1, 0.3, 0.1);
            spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_PORTAL_TRIGGER, SoundCategory.PLAYERS, 1.0f, 1.8f);
            spe.sendMessage(Text.literal("§5🌀 [Портативный Портал] Узел Входа А установлен! Кликните в пределах 12м для создания узла Выхода B."), true);
            return true;
        } else {
            Vec3d nodeB = spe.getPos();
            if (nodeA.distanceTo(nodeB) > 14.0) {
                spe.sendMessage(Text.literal("§c⚠ Слишком далеко! Максимальная дистанция между узлами — 12м."), true);
                return false;
            }
            pendingPortalA.remove(uuid);
            activePortals.add(new PortalPair(nodeA, nodeB, 200)); // 10s
            spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.BLOCK_PORTAL_TRAVEL, SoundCategory.PLAYERS, 1.2f, 1.4f);
            spe.sendMessage(Text.literal("§5🌀 [Портативный Портал] Портальный переход открыт на 10 секунд!"), true);
            if (!spe.isCreative()) held.decrement(1);
            return true;
        }
    }

    public boolean useLastStandWard(ServerPlayerEntity spe, ItemStack held) {
        long exp = (adapter != null ? adapter.getCurrentTick() : 0) + 120; // 6s
        activeAnchorStones.put(spe.getUuid(), exp);
        spe.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 120, 1, false, true));
        spe.getServerWorld().spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, spe.getX(), spe.getY() + 1.0, spe.getZ(), 20, 0.4, 0.5, 0.4, 0.1);
        spe.getServerWorld().playSound(null, spe.getX(), spe.getY(), spe.getZ(), SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 0.8f, 1.4f);
        spe.sendMessage(Text.literal("§6🛡 [Оберег Последнего Рубежа] -80% отбрасывания и 4 золотых сердца на 6 секунд!"), true);
        if (!spe.isCreative()) held.decrement(1);
        return true;
    }

    public void deployRecallBeacon(ServerWorld sw, BlockPos pos, ServerPlayerEntity spe) {
        String teamId = teamManager != null ? (teamManager.getPlayerTeam(spe.getUuid()) != null ? teamManager.getPlayerTeam(spe.getUuid()).getId() : null) : null;
        sw.setBlockState(pos, Blocks.BEACON.getDefaultState());
        activeRecallBeacons.put(pos, new ActiveRecallBeacon(pos, spe.getUuid(), teamId, 600)); // 30s
        sw.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 1.4f, 1.0f);
        spe.sendMessage(Text.literal("§b📡 [Маяк Возвращения] Полевой маяк установлен на 30 секунд! Клик союзника запускает ТП на базу."), true);
    }

    public void recordPlayerAttacked(UUID victim, UUID attacker, Vec3d attackerPos) {
        if (victim != null && attacker != null) {
            lastDamagedByAttacker.put(victim, attacker);
        }
    }

    public boolean hasAnchorStone(UUID uuid) {
        Long exp = activeAnchorStones.get(uuid);
        long cur = adapter != null ? adapter.getCurrentTick() : 0;
        return exp != null && cur <= exp;
    }

    public boolean hasStabilityCrystal(UUID uuid) {
        Long exp = activeStabilityCrystals.get(uuid);
        long cur = adapter != null ? adapter.getCurrentTick() : 0;
        return exp != null && cur <= exp;
    }

    public boolean hasDischargeCell(UUID uuid) {
        Long exp = activeDischargeCells.get(uuid);
        long cur = adapter != null ? adapter.getCurrentTick() : 0;
        return exp != null && cur <= exp;
    }

    public void consumeDischargeCell(UUID uuid) {
        activeDischargeCells.remove(uuid);
    }

    public void interruptRespiteChannel(UUID uuid) {
        RespiteChannelState channel = activeRespiteChannels.remove(uuid);
        if (channel != null && adapter != null) {
            adapter.sendActionBar(uuid, "§c💔 Полученный урон прервал исцеление Кристалла Передышки!");
        }
    }

    public boolean triggerSecondWindSpark(ServerPlayerEntity victim) {
        Long exp = activeSecondWindSparks.remove(victim.getUuid());
        long cur = adapter != null ? adapter.getCurrentTick() : 0;
        if (exp != null && cur <= exp) {
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 40, 1, false, true));
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 40, 0, false, true));
            victim.getServerWorld().spawnParticles(ParticleTypes.FIREWORK, victim.getX(), victim.getY() + 1.0, victim.getZ(), 20, 0.3, 0.4, 0.3, 0.1);
            victim.sendMessage(Text.literal("§6✨ [Искра Второго Дыхания] Активирована Скорость II и Регенерация на 2 секунды!"), true);
            return true;
        }
        return false;
    }

    public void checkPhoenixTotemOnDeath(UUID victimId, Vec3d pos) {
        for (PhoenixEggTotem egg : activePhoenixEggs.values()) {
            if (egg.pos.toCenterPos().distanceTo(pos) <= 6.5) {
                phoenixRespawnBuffPlayers.put(victimId, (adapter != null ? adapter.getCurrentTick() : 0) + 400);
                break;
            }
        }
    }

    public boolean checkAndApplyPhoenixRespawnBuff(ServerPlayerEntity player) {
        Long exp = phoenixRespawnBuffPlayers.remove(player.getUuid());
        long cur = adapter != null ? adapter.getCurrentTick() : 0;
        if (exp != null && cur <= exp) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 160, 1, false, true));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 160, 0, false, true));
            player.getServerWorld().spawnParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.4, 0.4, 0.05);
            player.sendMessage(Text.literal("§6🥚 [Яйцо Феникса] Вы получили благословение Феникса (Скорость II и щит) при возрождении!"), true);
            return true;
        }
        return false;
    }

    public boolean isRecallBeacon(BlockPos pos) {
        return activeRecallBeacons.containsKey(pos);
    }

    public GlyphManager getGlyphManager() {
        return glyphManager;
    }
}
