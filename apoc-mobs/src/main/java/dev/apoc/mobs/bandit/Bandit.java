package dev.apoc.mobs.bandit;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.GunWear;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.ai.AdvanceGoal;
import dev.apoc.mobs.bandit.ai.CoverGoal;
import dev.apoc.mobs.bandit.ai.FlankGoal;
import dev.apoc.mobs.bandit.ai.FoeGoal;
import dev.apoc.mobs.bandit.ai.FollowGoal;
import dev.apoc.mobs.bandit.ai.HomeGoal;
import dev.apoc.mobs.bandit.ai.PatrolGoal;
import dev.apoc.mobs.bandit.ai.RailMoveGoal;
import dev.apoc.mobs.bandit.ai.RetreatGoal;
import dev.apoc.mobs.bandit.ai.SearchGoal;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A bandit: someone with a gun, at odds with players and the infected alike. What tier it is of decides how good it is and
 * what it has ({@link BanditTier}, {@link BanditArms}): the {@code tier} it is spawned with, or {@link BanditTier#THUG}.
 *
 * <p>Whom it fights, {@link #isFoe} says; whom of them it knows of, its {@link Awareness}, by its tier's senses: spotting
 * one, it calls out, and the bandits near take it in a moment later. What its hands do, {@link Gunhand}; what it is about,
 * its {@link Brain}; where its legs take it, the goals of {@code dev.apoc.mobs.bandit.ai}, which know nothing of each
 * other. Those that came into the world with it are its {@link Squad}; what it carries to throw, its {@link #pouch}.
 *
 * <p>A boss is one too, of its own tier and its own type ({@code apoc_mobs:boss}, in {@code #apoc:boss}): its tier says it
 * keeps to itself ({@link BanditTier#solo}), where it keeps to ({@link BanditTier#home}), how it looks and what it is
 * called.
 */
public class Bandit extends Monster {
    /** What bandits go for besides players. */
    public static final TagKey<EntityType<?>> FOES = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("bandit_foes"));
    /** How many looks they come in: {@code textures/entity/bandit/<n>.png}, from 0. */
    public static final int SKINS = 3;
    /** How far from where it was put it wanders, in blocks. */
    private static final int HOME = 16;
    /** How far above and below it looks, in blocks: they hold towers. */
    private static final double HEIGHT = 24;
    /** How far its call carries to other bandits, in blocks; how long they take to take it in, in ticks (and as much again at most); how long between calls. */
    private static final double CALL = 32;
    private static final int HEARD = 10, CALL_EVERY = 200;
    /** What wears guns. */
    private static Supplier<GunWear> wear = GunWear::get;

    /** Biome tags queried for automatic camouflage pattern selection. */
    private static final TagKey<Biome> IS_SNOWY = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_snowy"));
    private static final TagKey<Biome> IS_ICY = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_icy"));
    private static final TagKey<Biome> IS_DESERT = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_desert"));
    private static final TagKey<Biome> IS_SANDY = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_sandy"));
    private static final TagKey<Biome> IS_BADLANDS = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_badlands"));
    private static final TagKey<Biome> IS_SAVANNA = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_savanna"));
    private static final ResourceLocation GUNS_PATTERN = ResourceLocation.fromNamespaceAndPath("apoc_guns", "pattern");

    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.BOOLEAN);
    /** Its own skin's texture, if its tier gives it one; and what it is called, if its tier says: "" for none. */
    private static final EntityDataAccessor<String> LOOK = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.STRING);
    /** Red sniper aiming laser sight state and world target point. */
    private static final EntityDataAccessor<Boolean> LASER_ON = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Vector3f> LASER_TO = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.VECTOR3);
    /** Overhead ceiling-rail hook height delta above entity feet (>0 when hooked) and power state. */
    private static final EntityDataAccessor<Float> RAIL_ATTACH_DY = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> RAIL_POWERED = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.BOOLEAN);

    private final Gunhand hands = new Gunhand(this);
    private final Gunnery gunnery = new Gunnery(this);
    private final Awareness awareness = new Awareness(this);
    private final Brain brain = new Brain(this);
    /** Where it goes about, if it leads a crew: made with its goals, as the mob is (before this class's fields are). */
    private PatrolGoal patrol;
    /** Reloads it has left (magazines, or a crossbow's bolts); -1 until it has been given its tier's. */
    private int loads = -1;
    /**
     * Its other weapon, put away (its second; or its first, while the second is in hand), and the reloads left for it; empty
     * for none. Whether the second is the one in hand; whether the first has run dry; the second's special round, if any.
     */
    private ItemStack stowed = ItemStack.EMPTY;
    private int stowedLoads = -1;
    private boolean sideOut, firstDry, sideDry;
    private Optional<ResourceLocation> sideRounds = Optional.empty();
    /** Third-stage close-quarters weapon: swaps cleanly with primary while sidearm stays stowed. */
    private ItemStack melee = ItemStack.EMPTY;
    private boolean meleeOut;
    /** How much further off than it took up its second or melee weapon whom it fights must be for it to put it away (blocks). */
    private static final double PUT_AWAY = 4;
    private static final double MELEE_PUT_AWAY = 2.5;
    /** Per-target sniper shot count for escalating hit probabilities. */
    private final Map<UUID, Integer> sniperShots = new HashMap<>();
    /** Companion hound state for bosses with {@link BanditTier#hound}. */
    private @Nullable UUID houndId;
    private @Nullable Wolf houndRef;
    private long nextHoundAt = LONG_AGO;
    private boolean houndStopped;
    /** Where it looks, having heard something it does not go to see; until when (game time). */
    private @Nullable net.minecraft.world.phys.Vec3 glance;
    private long glanceUntil;
    /** When it last called out (game time); long ago at first. */
    private long called = LONG_AGO;
    /** Those it fights, though not its foes, for having hurt it or one of its mates: until the game time noted. */
    private final java.util.Map<LivingEntity, Long> grudges = new java.util.IdentityHashMap<>();
    /** How long a grudge lasts, in ticks. */
    private static final int GRUDGE = 1200;
    /** A game time long before any: what has never happened happened then (so that now less it does not overflow). */
    private static final long LONG_AGO = Long.MIN_VALUE / 2;
    private ResourceLocation tier = BanditTier.THUG;
    /** Whether it has been given what its tier has. */
    private boolean geared;
    /** Its squad, and when it joined (game time): others join it only just after. */
    private @Nullable UUID squad;
    private long squadSince = LONG_AGO;
    /** Its lead's order: what, against whom, until when (game time). */
    private Squad.Order order = Squad.Order.NONE;
    private @Nullable LivingEntity orderTarget;
    private long orderUntil;
    /** What it carries to throw; when it last threw. */
    private final List<ItemStack> pouch = new ArrayList<>();
    private long lastThrow = LONG_AGO;
    /** Server-side overhead ceiling-rail tracking and periodic/cover-flush sidearm volley state. */
    private @Nullable CeilingRails.Node railNode;
    private boolean wasRailPowered = true;
    private int volleyLeft;
    private long volleyStartedAt = LONG_AGO;
    private long lastVolleyAt = LONG_AGO;
    private int targetHiddenTicks;

    public Bandit(EntityType<? extends Bandit> type, Level level) {
        super(type, level);
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
        awareness.onNotice(this::spotted);
    }

    static AttributeSupplier.Builder createAttributes() {
        return createMonsterAttributes().add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.ATTACK_DAMAGE, 2);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(1, new RailMoveGoal(this));
        goalSelector.addGoal(2, new CoverGoal(this));
        goalSelector.addGoal(2, new RetreatGoal(this));
        goalSelector.addGoal(3, new AdvanceGoal(this));
        goalSelector.addGoal(3, new FlankGoal(this));
        goalSelector.addGoal(3, new SearchGoal(this));
        goalSelector.addGoal(3, new dev.apoc.mobs.bandit.ai.ManGoal(this));
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.1, false) {
            @Override
            public boolean canUse() {
                return brain.intent() == Brain.Intent.MELEE && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return brain.intent() == Brain.Intent.MELEE && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(5, new HomeGoal(this));
        goalSelector.addGoal(5, patrol = new PatrolGoal(this));
        goalSelector.addGoal(5, new FollowGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override
            public boolean canUse() {
                return brain.intent() == Brain.Intent.IDLE && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return brain.intent() == Brain.Intent.IDLE && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(7, new RandomLookAroundGoal(this) {
            @Override
            public boolean canUse() {
                return brain.intent() == Brain.Intent.IDLE && awareness.suspected(0.5F) == null && level().getGameTime() >= glanceUntil && super.canUse();
            }
        });
        targetSelector.addGoal(1, new FoeGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0).define(AIMING, false).define(LOOK, "").define(NAME, "")
                .define(LASER_ON, false).define(LASER_TO, new Vector3f())
                .define(RAIL_ATTACH_DY, 0F).define(RAIL_POWERED, true);
    }

    /** Which of the {@link #SKINS} it looks like. */
    public int skin() {
        return entityData.get(SKIN);
    }

    /** Its own skin's texture, if its tier gives it one, as clients and the server both see it. */
    public @Nullable ResourceLocation ownSkin() {
        String look = entityData.get(LOOK);
        return look.isEmpty() ? null : ResourceLocation.tryParse(look);
    }

    /** What its tier calls it; its type's name if nothing. */
    @Override
    protected Component getTypeName() {
        String name = entityData.get(NAME);
        return name.isEmpty() ? super.getTypeName() : Component.translatable(name);
    }

    /** A boss picked in creative is its own egg, of its tier; a vanilla egg would leave the tier out. */
    @Override
    public ItemStack getPickResult() {
        return getType() == Bandits.BOSS.get() && tier.getNamespace().equals(ApocMobs.MODID) ? Bandits.bossEgg(tier.getPath()) : super.getPickResult();
    }

    /** Where it is going about to, if it leads a crew and is on its way; for tests. */
    public @Nullable net.minecraft.world.phys.Vec3 patrolPlace() {
        return patrol.place();
    }

    /** Whether its gun is up, as clients and the server both see it. */
    public boolean isAiming() {
        return entityData.get(AIMING);
    }

    public void setAiming(boolean aiming) {
        entityData.set(AIMING, aiming);
    }

    public Gunhand hands() {
        return hands;
    }

    /** It on fixed weapons. */
    public Gunnery gunnery() {
        return gunnery;
    }

    /** Whom it knows of, and how it came to. */
    public Awareness awareness() {
        return awareness;
    }

    /** What it is about. */
    public Brain brain() {
        return brain;
    }

    /** Whether it has a reload's worth left for {@code gun} (given its tier's, the first time it looks; its second weapon's for that). */
    boolean hasLoad(Firearm gun) {
        if (loads < 0) {
            Marksmanship.Range magazines = sideOut ? tier().sidearm().map(BanditTier.Sidearm::magazines).orElse(tier().magazines()) : tier().magazines();
            loads = (int) Math.min(Integer.MAX_VALUE, (long) magazines.sample(random) * gun.loadsPerMagazine());
        }
        return loads > 0;
    }

    /** The special round its gun in hand is loaded with, if any: its tier's for the first, the second's own for that. */
    public Optional<ResourceLocation> roundsInHand() {
        return sideOut ? sideRounds : tier().rounds();
    }

    /** Whether the weapon in its hand is its second. */
    public boolean sidearmOut() {
        return sideOut;
    }

    /** How it shoots with the weapon in its hand: its second weapon's own if out and given, else its tier's. */
    public Marksmanship shooting() {
        return sideOut ? tier().sidearm().flatMap(BanditTier.Sidearm::marksmanship).map(Marksmanship::of).orElseGet(() -> tier().shooting())
                : tier().shooting();
    }

    /** Its other weapon, put away; empty for none. */
    public ItemStack stowed() {
        return stowed;
    }

    /** Sets or clears the red sniper aiming laser sight endpoint visible to nearby players. */
    public void setLaser(@Nullable Vec3 to) {
        if (to == null) {
            if (entityData.get(LASER_ON)) entityData.set(LASER_ON, false);
            return;
        }
        Vector3f cur = entityData.get(LASER_TO);
        if (cur.distanceSquared((float) to.x, (float) to.y, (float) to.z) > 1e-4F) {
            entityData.set(LASER_TO, new Vector3f((float) to.x, (float) to.y, (float) to.z));
        }
        if (!entityData.get(LASER_ON)) entityData.set(LASER_ON, true);
    }

    /** The world-space endpoint of the aiming laser sight, or null when off. */
    public @Nullable Vec3 laserTo() {
        return entityData.get(LASER_ON) ? new Vec3(entityData.get(LASER_TO)) : null;
    }

    /** Vertical offset from entity feet to the overhead ceiling rail underside (>0 when hooked). */
    public float railAttachDy() {
        return entityData.get(RAIL_ATTACH_DY);
    }

    /** Whether its overhead ceiling rail is powered (always true for non-rail tiers). */
    public boolean isRailPowered() {
        return entityData.get(RAIL_POWERED);
    }

    /** Whether this rail-bound boss is currently immobilized due to power loss or rail severance. */
    public boolean isRailParalyzed() {
        return tier().rail().isPresent() && !isRailPowered();
    }

    /** Current overhead ceiling-rail node on the server, or null when off-rail or on a non-rail tier. */
    public @Nullable CeilingRails.Node currentRailNode() {
        return railNode;
    }

    /** Maximum horizontal look turn rate per tick in degrees (crippled when an overhead-rail boss loses power). */
    public float maxTurnSpeed() {
        return isRailParalyzed() ? tier().rail().get().unpoweredTurnDeg() : 30F;
    }

    /** Refreshes server-side overhead ceiling rail lock and synced client hook height/power state. */
    public void updateRailState() {
        if (tier().rail().isEmpty()) {
            railNode = null;
            if (entityData.get(RAIL_ATTACH_DY) != 0F) entityData.set(RAIL_ATTACH_DY, 0F);
            if (!entityData.get(RAIL_POWERED)) entityData.set(RAIL_POWERED, true);
            wasRailPowered = true;
            return;
        }
        railNode = CeilingRails.findForBandit(this);
        float attachDy = railNode == null ? 0F : Math.max(0F, railNode.attachY() - (float) getY());
        if (Math.abs(entityData.get(RAIL_ATTACH_DY) - attachDy) > 0.01F) entityData.set(RAIL_ATTACH_DY, attachDy);
        boolean powered = railNode != null && railNode.powered();
        if (entityData.get(RAIL_POWERED) != powered) entityData.set(RAIL_POWERED, powered);
        if (wasRailPowered && !powered && tickCount > 1) {
            playSound(SoundEvents.IRON_DOOR_CLOSE, 0.8F, 0.5F);
        }
        wasRailPowered = powered;
    }

    @Override
    public boolean isPushable() {
        return tier().rail().isEmpty() && super.isPushable();
    }

    @Override
    public void tick() {
        boolean railServer = !level().isClientSide() && tier().rail().isPresent();
        float prevYRot = getYRot();
        float prevHead = getYHeadRot();
        float prevBody = yBodyRot;
        super.tick();
        if (railServer && isRailParalyzed()) {
            Vec3 v = getDeltaMovement();
            if (v.x != 0 || v.z != 0) setDeltaMovement(0, v.y, 0);
            float cap = tier().rail().get().unpoweredTurnDeg();
            float clampedHead = prevHead + Mth.clamp(Mth.wrapDegrees(getYHeadRot() - prevHead), -cap, cap);
            float clampedYRot = prevYRot + Mth.clamp(Mth.wrapDegrees(getYRot() - prevYRot), -cap, cap);
            float clampedBody = prevBody + Mth.clamp(Mth.wrapDegrees(yBodyRot - prevBody), -cap, cap);
            setYHeadRot(clampedHead);
            setYRot(clampedYRot);
            setYBodyRot(clampedBody);
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        if (entityData.get(LASER_ON)) return distance < 160 * 160;
        return super.shouldRenderAtSqrDistance(distance);
    }

    /** Number of instant sniper shots fired against {@code foe} so far. */
    public int sniperShotsOn(LivingEntity foe) {
        return sniperShots.getOrDefault(foe.getUUID(), 0);
    }

    /** Records one sniper shot fired at {@code foe}. */
    public void noteSniperShot(LivingEntity foe) {
        sniperShots.merge(foe.getUUID(), 1, Integer::sum);
    }

    /** Whether its third-stage melee weapon is currently in hand. */
    public boolean meleeOut() {
        return meleeOut;
    }

    /** Its stowed melee weapon (or primary while {@link #meleeOut()} is true); empty for none. */
    public ItemStack meleeStowed() {
        return melee;
    }

    /** Whether companion hound respawning has permanently stopped. */
    public boolean houndStopped() {
        return houndStopped;
    }

    void stopHounds() {
        houndStopped = true;
    }

    void attachHound(Wolf wolf) {
        houndId = wolf.getUUID();
        houndRef = wolf;
        nextHoundAt = level().getGameTime();
    }

    /** The hound it counts as its own, if any. */
    @Nullable UUID houndId() {
        return houndId;
    }

    /** Whether it has had a hound yet: the first comes with it, however near a foe is. */
    boolean hadHound() {
        return nextHoundAt != LONG_AGO;
    }

    boolean houndDue(long now) {
        return nextHoundAt == LONG_AGO || now >= nextHoundAt;
    }

    /**
     * Its hound, alive and in the level. One dead, or not in the level (gone with its chunk, or for good), it gives up for
     * gone: another comes {@code respawnTicks} later, unless that one is back first and taken up again ({@link Hounds#watch}).
     */
    @Nullable Wolf resolveHound(ServerLevel level, int respawnTicks) {
        if (houndId == null) return null;
        if (houndRef == null || houndRef.isRemoved()) houndRef = level.getEntity(houndId) instanceof Wolf w ? w : null;
        if (houndRef != null && houndRef.isAlive()) return houndRef;
        houndId = null;
        houndRef = null;
        nextHoundAt = level.getGameTime() + respawnTicks;
        return null;
    }

    /** Currently loaded companion hound for tests and inspection, if alive. */
    public @Nullable Wolf hound(ServerLevel level) {
        if (houndRef != null && houndRef.isAlive() && !houndRef.isRemoved()) return houndRef;
        if (houndId != null && level.getEntity(houndId) instanceof Wolf w && w.isAlive()) {
            houndRef = w;
            return w;
        }
        return null;
    }

    /** Chooses {@code "snow"}, {@code "desert"}, or {@code null} (woodland) for {@code biome} at {@code pos}. */
    public static @Nullable String camoFor(Holder<Biome> biome, BlockPos pos) {
        if (biome.is(IS_SNOWY) || biome.is(IS_ICY) || biome.value().coldEnoughToSnow(pos)) return "snow";
        if (biome.is(IS_DESERT) || biome.is(IS_SANDY) || biome.is(IS_BADLANDS) || biome.is(IS_SAVANNA)
                || (!biome.value().hasPrecipitation() && biome.value().getBaseTemperature() >= 1.0F)) return "desert";
        return null;
    }

    /** Sets or removes {@code apoc_guns:pattern} on every worn armour piece if {@code apoc_guns} registered it. */
    public void applyCamo(@Nullable String pattern) {
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = getItemBySlot(slot);
            if (!stack.isEmpty()) setComponent(stack, GUNS_PATTERN, pattern);
        }
    }

    /**
     * Sets {@code stack}'s component {@code id}, another mod's known only by its id, to {@code value} as that component's own
     * codec reads it (as apoc-raid sets apoc-guns' magazines' rounds), or removes it for null. Nothing if there is no such
     * component, or it reads no such value: a value of another type put in it would break the stack when it is saved or sent.
     */
    public static void setComponent(ItemStack stack, ResourceLocation id, @Nullable String value) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(id);
        if (type == null) return;
        if (value == null) stack.remove(type);
        else read(stack, type, value);
    }

    private static <T> void read(ItemStack stack, DataComponentType<T> type, String value) {
        com.mojang.serialization.Codec<T> codec = type.codec();
        if (codec != null) codec.parse(com.mojang.serialization.JsonOps.INSTANCE, new com.google.gson.JsonPrimitive(value)).result().ifPresent(v -> stack.set(type, v));
    }

    /**
     * Switches across up to three range bands: melee within {@code melee.within} (or when all guns are dry), sidearm
     * within {@code sidearm.within} (or when the primary is dry), and primary at longer range.
     */
    private void arms() {
        if (hands.reloading()) return;
        if (!meleeOut && hands.outOfAmmo()) {
            if (sideOut) sideDry = true;
            else firstDry = true;
        }
        LivingEntity target = getTarget();
        Awareness.Sighting seen = target == null ? null : awareness.of(target);
        double dist = seen == null ? Double.POSITIVE_INFINITY : position().distanceTo(seen.at());
        boolean gunsDry = firstDry && (stowed.isEmpty() || sideDry);
        if (!melee.isEmpty() || meleeOut) {
            float baseWithin = tier().melee().map(BanditTier.Melee::within).orElse(0F);
            double within = baseWithin > 0 ? baseWithin + (meleeOut ? MELEE_PUT_AWAY : 0) : 0;
            boolean wantMelee = gunsDry || (seen != null && within > 0 && dist < within);
            if (wantMelee && !meleeOut) {
                if (sideOut) swap();
                swapMelee();
                return;
            }
            if (!wantMelee && meleeOut) swapMelee();
            if (meleeOut) return;
        }
        if (stowed.isEmpty() || gunsDry) return;
        BanditTier.Sidearm side = tier().sidearm().orElse(null);
        if (side == null) return;
        double within = side.within() + (sideOut ? PUT_AWAY : 0);
        boolean near = seen != null && side.within() > 0 && dist < within;
        if (side.volley().isPresent()) {
            BanditTier.Sidearm.Volley v = side.volley().get();
            long now = level().getGameTime();
            if (volleyLeft > 0 && (seen == null || dist < v.minRange() || dist > v.maxRange() + PUT_AWAY || now - volleyStartedAt > 70)) {
                volleyLeft = 0;
                lastVolleyAt = now - v.cooldownTicks() / 2L;
            }
            if (!sideDry && volleyLeft == 0 && seen != null && dist >= v.minRange() && dist <= v.maxRange()
                    && now - lastVolleyAt >= v.cooldownTicks()) {
                boolean hiddenTrigger = v.hiddenTicks() > 0 && targetHiddenTicks >= v.hiddenTicks();
                boolean periodicTrigger = now - lastVolleyAt >= (long) v.cooldownTicks() * 2L;
                if (hiddenTrigger || periodicTrigger) {
                    Vec3 eye = getEyePosition();
                    Vec3 dir = seen.at().add(0, 1.0, 0).subtract(eye).normalize();
                    double check = Math.min(dist * 0.5, 4.0);
                    if (level().clip(new ClipContext(eye, eye.add(dir.scale(check)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                            .getType() == HitResult.Type.MISS) {
                        volleyLeft = v.shots();
                        volleyStartedAt = now;
                    }
                }
            }
            boolean fallbackPrimaryDry = firstDry && seen != null && dist >= v.minRange();
            boolean want = !sideDry && (near || volleyLeft > 0 || fallbackPrimaryDry);
            if (want != sideOut) swap();
            return;
        }
        boolean want = !sideDry && (near || firstDry);
        if (want != sideOut) swap();
    }

    /** Records one shot fired from the sidearm so a periodic/cover-flush volley stows back after its shots are spent. */
    void noteSidearmShot() {
        if (sideOut && volleyLeft > 0 && --volleyLeft <= 0) {
            lastVolleyAt = level().getGameTime();
        }
    }

    /** Swaps the main-hand primary weapon and {@link #melee}. */
    private void swapMelee() {
        ItemStack held = getMainHandItem();
        setItemSlot(EquipmentSlot.MAINHAND, melee);
        melee = held;
        meleeOut = !meleeOut;
    }

    /** The other weapon in hand, this one put away, each with what it has left. */
    private void swap() {
        ItemStack held = getMainHandItem();
        setItemSlot(EquipmentSlot.MAINHAND, stowed);
        stowed = held;
        int left = loads;
        loads = stowedLoads;
        stowedLoads = left;
        sideOut = !sideOut;
    }

    /** Takes a reload's worth out of what it carries for {@code gun}, as the reload is done, if it has any left. */
    boolean takeLoad(Firearm gun) {
        if (!hasLoad(gun)) return false;
        loads--;
        return true;
    }

    /** Reloads it has left; for tests. */
    public int loads() {
        return loads;
    }

    /** For tests: how many reloads it has left. */
    public void setLoads(int loads) {
        this.loads = loads;
    }

    /** Its squad; null for none (only before it comes into the world). */
    public @Nullable UUID squad() {
        return squad;
    }

    long squadSince() {
        return squadSince;
    }

    /** For tests: puts it in {@code squad}, as if it came into the world with them. */
    public void setSquad(UUID squad) {
        // Noted at once, whether or not the level has yet told it it is in: a squad not noted shares nothing (who goes
        // to which gun, whom they keep to); coming in later, it is noted again, which changes nothing.
        boolean server = !level().isClientSide();
        if (server && this.squad != null) Squad.leave(this, this.squad);
        this.squad = squad;
        this.squadSince = level().getGameTime();
        if (server) Squad.enter(this);
    }

    /** Its lead's order, if it stands. */
    public Squad.Order order() {
        return order;
    }

    @Nullable LivingEntity orderTarget() {
        return orderTarget;
    }

    long orderUntil() {
        return orderUntil;
    }

    /** Its lead's order (or a test's): {@code order} against {@code against}, until {@code until} (game time). */
    public void order(Squad.Order order, @Nullable LivingEntity against, long until) {
        this.order = order;
        this.orderTarget = against;
        this.orderUntil = until;
    }

    /** It has gone round to the side, or given up: its order is done. */
    public void flanked() {
        if (order == Squad.Order.FLANK) order(Squad.Order.NONE, null, 0);
    }

    /** What it carries to throw; tests may fill it. */
    public List<ItemStack> pouch() {
        return pouch;
    }

    long lastThrow() {
        return lastThrow;
    }

    /** It threw something at {@code when} (game time); tests set it back. */
    public void threw(long when) {
        lastThrow = when;
    }

    /** It heard something at {@code at} it does not go to see: it looks that way a while. */
    public void glance(net.minecraft.world.phys.Vec3 at) {
        glance = at;
        glanceUntil = level().getGameTime() + 40;
    }

    /**
     * It has spotted {@code foe}: it calls out (not every time), and the bandits near take it in, grudges and all. One that
     * keeps to itself does neither, and is not told. One of a crew tells its crew alone, however far off (a radio), and is
     * told by them alone.
     */
    private void spotted(LivingEntity foe) {
        if (tier().solo()) return;
        long now = level().getGameTime();
        if (now - called >= CALL_EVERY) {
            called = now;
            playSound(MobsSounds.BANDIT_SPOT.get(), 2, 0.95F + random.nextFloat() * 0.1F);
        }
        Long grudge = grudges.get(foe);
        boolean crew = !tier().crewName().isEmpty();
        List<Bandit> told = crew ? Squad.all(this) : level().getEntitiesOfClass(Bandit.class, getBoundingBox().inflate(CALL),
                b -> b.isAlive() && !b.tier().solo() && b.tier().crewName().isEmpty() && distanceToSqr(b) <= CALL * CALL);
        for (Bandit other : told) {
            if (other == this) continue;
            if (grudge != null) other.grudges.merge(foe, grudge, Math::max);
            other.awareness.tell(foe, foe.position(), HEARD + random.nextInt(HEARD + 1));
        }
    }

    /** Told to go for {@code target} (by a command, a test, another mod), it knows of them, where they are now. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        super.setTarget(target);
        if (target != null && !level().isClientSide() && awareness.of(target) == null) awareness.tell(target, target.position(), 0);
    }

    public BanditTier tier() {
        return BanditTier.of(tier);
    }

    // --- gear

    /**
     * However it was spawned, it has what its tier has as it comes into the world, and stays about there. One of a chunk that
     * was discarded as it was to join (its time is over) is told of here too, and is in no squad.
     */
    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide() || isRemoved()) return;
        BanditTier data = tier();
        if (squad == null) {
            // One that keeps to itself is a squad of one.
            squad = data.solo() ? UUID.randomUUID() : Squad.join(this);
            squadSince = level().getGameTime();
        }
        Squad.enter(this);
        entityData.set(LOOK, data.skin().map(ResourceLocation::toString).orElse(""));
        entityData.set(NAME, data.name().orElse(""));
        data.speed().ifPresent(speed -> getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed));
        if (data.rail().isPresent()) {
            getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
            getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.1);
            updateRailState();
        }
        if (geared) return;
        geared = true;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(data.health());
        setHealth(getMaxHealth());
        entityData.set(SKIN, random.nextInt(SKINS));
        setLeftHanded(false); // guns are made for the right
        ItemStack weapon = BanditArms.pick(tier, random);
        wear.get().wearTo(weapon, data.gun().sample(random));
        give(EquipmentSlot.MAINHAND, weapon);
        hands.load();
        // A second weapon, if it has one: loaded as the first, a moment in hand, then put away.
        data.sidearm().flatMap(s -> s.pick(random)).ifPresent(arm -> {
            ItemStack second = arm.chosen().copy();
            wear.get().wearTo(second, data.gun().sample(random));
            sideRounds = arm.rounds();
            stowed = second;
            swap();
            hands.load();
            swap();
        });
        data.melee().flatMap(m -> m.pick(random)).ifPresent(blade -> melee = blade);
        pouch.addAll(data.pouch(random));
        // What it wears in apoc-gear's slots, if apoc-gear is there to say so.
        for (BanditTier.Worn worn : data.gear()) {
            ItemStack piece = worn.pick(random);
            if (!piece.isEmpty()) GearQuery.get().putOn(this, worn.slot(), piece);
        }
        data.outfit(random).forEach((slot, armor) -> {
            ItemStack piece = armor.copy();
            wear.get().wearTo(piece, data.gun().sample(random)); // armour that wears as guns do (apoc-guns'), as worn as its gun
            give(slot, piece);
        });
        if (data.biomeCamo()) applyCamo(camoFor(level().getBiome(blockPosition()), blockPosition()));
        restrictTo(blockPosition(), data.home().map(BanditTier.Home::reach).orElse(HOME));
        setYBodyRot(getYRot()); // it stands and looks the way it was put facing
        setYHeadRot(getYRot());
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide() && squad != null) Squad.leave(this, squad);
        if (!level().isClientSide()) Gunnery.release(this);
    }

    /** For tests: what wears guns, in place of its provider; null puts the provider back. */
    public static void setWearForTests(@Nullable GunWear other) {
        wear = other == null ? GunWear::get : () -> other;
    }

    /** It drops all it has, as it has it. */
    private void give(EquipmentSlot slot, ItemStack item) {
        setItemSlot(slot, item);
        setDropChance(slot, 2);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("tier", tier.toString());
        tag.putInt("skin", skin());
        tag.putBoolean("geared", geared);
        tag.putInt("loads", loads);
        if (!stowed.isEmpty()) {
            tag.put("stowed", stowed.save(registryAccess()));
            tag.putInt("stowed_loads", stowedLoads);
        }
        tag.putBoolean("side_out", sideOut);
        tag.putBoolean("first_dry", firstDry);
        tag.putBoolean("side_dry", sideDry);
        sideRounds.ifPresent(r -> tag.putString("side_rounds", r.toString()));
        if (squad != null) tag.putUUID("squad", squad);
        if (lastThrow != LONG_AGO) tag.putLong("threw", lastThrow);
        ListTag carried = new ListTag();
        for (ItemStack s : pouch) if (!s.isEmpty()) carried.add(s.save(registryAccess()));
        if (!carried.isEmpty()) tag.put("pouch", carried);
        if (hasRestriction()) tag.put("home", NbtUtils.writeBlockPos(getRestrictCenter()));
        if (!melee.isEmpty()) tag.put("melee", melee.save(registryAccess()));
        tag.putBoolean("melee_out", meleeOut);
        if (!sniperShots.isEmpty()) {
            ListTag shots = new ListTag();
            sniperShots.forEach((who, count) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("who", who);
                entry.putInt("shots", count);
                shots.add(entry);
            });
            tag.put("sniper_shots", shots);
        }
        if (houndId != null) tag.putUUID("hound", houndId);
        if (nextHoundAt != LONG_AGO) tag.putLong("next_hound", nextHoundAt);
        if (houndStopped) tag.putBoolean("hound_stopped", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ResourceLocation id = tag.contains("tier") ? ResourceLocation.tryParse(tag.getString("tier")) : null;
        if (id != null) tier = id;
        entityData.set(SKIN, Math.floorMod(tag.getInt("skin"), SKINS));
        geared = tag.getBoolean("geared");
        loads = tag.contains("loads") ? tag.getInt("loads") : -1;
        stowed = tag.contains("stowed") ? ItemStack.parse(registryAccess(), tag.get("stowed")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        stowedLoads = tag.contains("stowed_loads") ? tag.getInt("stowed_loads") : -1;
        sideOut = tag.getBoolean("side_out");
        firstDry = tag.getBoolean("first_dry");
        sideDry = tag.getBoolean("side_dry");
        sideRounds = tag.contains("side_rounds") ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("side_rounds"))) : Optional.empty();
        melee = tag.contains("melee") ? ItemStack.parse(registryAccess(), tag.get("melee")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        meleeOut = tag.getBoolean("melee_out");
        sniperShots.clear();
        for (Tag t : tag.getList("sniper_shots", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) t;
            if (entry.hasUUID("who")) sniperShots.put(entry.getUUID("who"), entry.getInt("shots"));
        }
        houndId = tag.hasUUID("hound") ? tag.getUUID("hound") : null;
        houndRef = null;
        nextHoundAt = tag.contains("next_hound") ? tag.getLong("next_hound") : LONG_AGO;
        houndStopped = tag.getBoolean("hound_stopped");
        if (tag.hasUUID("squad")) squad = tag.getUUID("squad"); // squadSince stays: none join it now
        lastThrow = tag.contains("threw") ? tag.getLong("threw") : LONG_AGO;
        pouch.clear();
        for (Tag t : tag.getList("pouch", Tag.TAG_COMPOUND)) ItemStack.parse(registryAccess(), t).ifPresent(pouch::add);
        NbtUtils.readBlockPos(tag, "home").ifPresent(home -> restrictTo(home, tier().home().map(BanditTier.Home::reach).orElse(HOME)));
    }

    /** Within its tier's home, if it says one: so far round, so far up and down; else as far each way as it keeps to. */
    @Override
    public boolean isWithinRestriction(BlockPos pos) {
        if (!hasRestriction()) return true;
        Optional<BanditTier.Home> home = tier().home();
        return home.isPresent() ? home.get().holds(getRestrictCenter(), pos) : super.isWithinRestriction(pos);
    }

    // --- friend and foe

    /**
     * Those it goes for when it sees them: players, companions someone has taken on (they are on the players' side; one
     * still keeping shop is nobody's and stays out of it), and those in {@link #FOES}, unless they are lying dormant; and
     * whoever has hurt it or one of its mates lately.
     */
    public boolean isFoe(LivingEntity e) {
        if (e == this || !e.isAlive() || !e.canBeSeenAsEnemy() || isAlliedTo(e)) return false;
        Long grudge = grudges.get(e);
        if (grudge != null && grudge >= level().getGameTime()) return true;
        if (e instanceof Player player) return !player.isCreative() && !player.isSpectator();
        if (CompanionQuery.get().ownerOf(e) != null) return true;
        return e.getType().is(FOES) && !(e instanceof Infected infected && infected.isDormant());
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return other instanceof Bandit || other.getTags().contains(Hounds.TAG) || super.isAlliedTo(other);
    }

    /** They do not hurt each other, however much they get in each other's way. Hit by a foe, it knows of them. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Bandit other && other != this) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide() && isAlive() && source.getEntity() instanceof LivingEntity by && by != this && !isAlliedTo(by)
                && !(by instanceof Player player && (player.isCreative() || player.isSpectator()))) {
            grudges.put(by, level().getGameTime() + GRUDGE);
            awareness.hitBy(tier().sensing(), by, source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE));
        }
        return hurt;
    }

    @Override
    protected void customServerAiStep() {
        updateRailState();
        super.customServerAiStep();
        if ((tickCount + getId()) % Awareness.UPDATE == 0) {
            awareness.update(tier().sensing(), this::isFoe, HEIGHT);
            long now = level().getGameTime();
            grudges.entrySet().removeIf(g -> g.getValue() < now || !g.getKey().isAlive());
        }
        LivingEntity current = getTarget();
        if (current != null && (!current.isAlive() || current.isRemoved())) setTarget(null);
        if (getTarget() == null) {
            targetHiddenTicks = 0;
            volleyLeft = 0;
        } else {
            Awareness.Sighting seen = awareness.of(getTarget());
            if (seen != null && !seen.inSight()) targetHiddenTicks++;
            else targetHiddenTicks = 0;
        }
        awareness.suppress(this::isFoe);
        if ((tickCount + getId()) % Brain.EVERY == 0) brain.think();
        gunnery.tick();
        LivingEntity suspect = getTarget() == null ? awareness.suspected(0.5F) : null;
        float turn = maxTurnSpeed();
        if (suspect != null) getLookControl().setLookAt(suspect, turn, 30);
        else if (getTarget() == null && glance != null && level().getGameTime() < glanceUntil) getLookControl().setLookAt(glance.x, glance.y + 1.5, glance.z, turn, 30);
        arms();
        hands.tick();
        Hounds.tick(this);
        // As the infected do: a downed target is left for anyone else in reach.
        LivingEntity target = getTarget();
        if ((tickCount + getId()) % 10 == 0 && target != null && Targets.downed(target)) {
            LivingEntity other = FoeGoal.best(this);
            if (other != null && !Targets.downed(other)) setTarget(other);
        }
    }

    /** Besides what it has, a set number of rounds for its gun, however many it fired. */
    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        setLaser(null);
        if (meleeOut) swapMelee();
        if (sideOut) swap(); // its first weapon in hand, to leave as it would, and rounds for it
        // Rounds for it, made while it is in hand: vanilla's drop (super's) takes it out of the hand.
        List<ItemStack> ammo = ammo(tier().ammoDrop().sample(random));
        super.dropCustomDeathLoot(level, source, recentlyHit);
        Optional<ResourceLocation> round = tier().rounds();
        for (ItemStack rounds : ammo) {
            round.ifPresent(r -> GunRounds.get().mark(rounds, r)); // of the rounds it was loaded with
            spawnAtLocation(rounds);
        }
        if (!stowed.isEmpty()) spawnAtLocation(stowed); // and the weapon it had put away
        stowed = ItemStack.EMPTY;
        if (!melee.isEmpty()) spawnAtLocation(melee);
        melee = ItemStack.EMPTY;
        pouch.forEach(this::spawnAtLocation); // and what it had left to throw
        pouch.clear();
        for (ItemStack worn : GearQuery.get().takeOff(this)) if (!worn.isEmpty()) spawnAtLocation(worn); // and in apoc-gear's slots
        for (BanditTier.Drop drop : tier().drops()) { // and what else it has
            if (random.nextFloat() >= drop.chance()) continue;
            ItemStack item = drop.pick(random);
            if (item.isEmpty()) continue;
            for (int n = drop.count().sample(random), most = Math.max(1, item.getMaxStackSize()); n > 0; n -= most) {
                spawnAtLocation(item.copyWithCount(Math.min(n, most)));
            }
        }
    }

    /** {@code rounds} for the gun in its hand, as items; none if it has none, or a gun of a mod's version it cannot work. */
    private List<ItemStack> ammo(int rounds) {
        try {
            Firearm gun = dev.apoc.mobs.bandit.gun.Firearms.of(getMainHandItem());
            return gun == null || rounds <= 0 ? List.of() : gun.ammo(this, rounds);
        } catch (LinkageError e) {
            dev.apoc.mobs.bandit.gun.Firearms.unlinked(e);
            return List.of();
        }
    }

    // --- sounds

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return MobsSounds.BANDIT_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.BANDIT_DEATH.get();
    }
}
