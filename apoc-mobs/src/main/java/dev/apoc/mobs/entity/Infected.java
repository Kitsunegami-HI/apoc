package dev.apoc.mobs.entity;

import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.BreachGoal;
import dev.apoc.mobs.ai.BuildGoal;
import dev.apoc.mobs.ai.BreathGoal;
import dev.apoc.mobs.ai.ClimbGoal;
import dev.apoc.mobs.ai.DormantGoal;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.ai.HuntGoal;
import dev.apoc.mobs.ai.InvestigateGoal;
import dev.apoc.mobs.ai.KeepAwayGoal;
import dev.apoc.mobs.ai.PlayerSide;
import dev.apoc.mobs.ai.RepelledGoal;
import dev.apoc.mobs.ai.ScaleGoal;
import dev.apoc.mobs.ai.ScreamGoal;
import dev.apoc.mobs.ai.SmashGoal;
import dev.apoc.mobs.ai.SpitGoal;
import dev.apoc.mobs.ai.SwellGoal;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.ai.boat.DeckNavigation;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.ai.boat.Place;
import dev.apoc.mobs.ai.boat.StepOffGoal;
import dev.apoc.mobs.ai.boat.StepOverGoal;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyEvents;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.anatomy.Hit;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.kind.Blast;
import dev.apoc.mobs.kind.Puddle;
import dev.apoc.mobs.kind.Smash;
import dev.apoc.mobs.kind.Spit;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.AbilityLadder;
import dev.apoc.mobs.threat.FarEnd;
import dev.apoc.mobs.threat.Peril;
import dev.apoc.mobs.threat.Threat;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * An infected: one class for every {@link Archetype}, which it takes from its entity type. It walks, hunts and claws as
 * its archetype says. Death is vanilla health alone; the core and limbs are booked beside it ({@link Anatomies}), and
 * the body follows the limbs: with a leg gone it crawls, low enough to get through a one-block gap; a broken leg
 * limps; a broken or missing arm claws weaker, and with both arms gone it can only bite.
 *
 * <p>It takes the threat level of where it spawns ({@link Threat}) and draws its abilities from the ladder
 * ({@link AbilityLadder}): breaking doors and hearing from T0, breaching and following the herd from T20, leaping from
 * T35. Its health, damage and speed grow with T; its core does not.
 */
public class Infected extends Monster {
    /** Sent to clients when it swipes, to play the attack animation. */
    public static final byte EVENT_ATTACK = 4;
    /** Sent to clients when it bites, to play the bite animation. */
    public static final byte EVENT_BITE = 105;
    /** How far off a sprinter breaks into a run at a target it can see. */
    static final double SPRINT_RANGE = 20;
    /** Vanilla's melee reach: how far past its own box a mob's attack box reaches sideways (private in {@code Mob}). */
    static final double MELEE_REACH = Math.sqrt(2.04F) - 0.6F;
    /** What each arm that is broken or gone takes off a claw. */
    static final float CLAW_LOSS_PER_ARM = 0.25F;
    /** Crawling speed, of walking. */
    static final double CRAWL_SPEED = 0.35;
    /** What each broken leg takes off walking speed. */
    static final double LIMP_PER_LEG = 0.3;
    /** Low and flat: through a one-block gap. */
    static final EntityDimensions CRAWLING = EntityDimensions.scalable(0.6F, 0.65F).withEyeHeight(0.5F);

    private static final ResourceLocation CRAWL_MODIFIER = ApocMobs.id("crawl");
    private static final ResourceLocation LIMP_MODIFIER = ApocMobs.id("limp");
    /** The limbs' states, two bits apiece ({@link AnatomyState#limbBits()}). */
    private static final EntityDataAccessor<Integer> DATA_LIMBS = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.INT);
    /** The share of the core left, 0–1. */
    private static final EntityDataAccessor<Float> DATA_CORE = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.FLOAT);
    /** Awake, or how it lies dormant: {@link #AWAKE}, {@link #LEANING}, {@link #LYING}, {@link #STANDING}. */
    /** Whether its core shattered: clients draw the flash and the crumble from it. */
    private static final EntityDataAccessor<Boolean> DATA_SHATTERED = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_DORMANT = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.BYTE);
    public static final byte AWAKE = 0;
    /** Dormant, standing slumped with its back to a wall. */
    public static final byte LEANING = 1;
    /** Dormant, lying face down on the ground, playing dead. */
    public static final byte LYING = 2;
    /** Dormant, standing on the bed under water ({@link WaterInfected}). */
    public static final byte STANDING = 3;
    /** What it is at: winding up to something for so many ticks (above zero), or doing it for so many (below). */
    private static final EntityDataAccessor<Integer> DATA_ACT = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.INT);
    /** Whether it is on its way up something: clients draw it reaching. */
    private static final EntityDataAccessor<Boolean> DATA_CLIMBING = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LANDED = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.BOOLEAN);
    /** The id of its {@link Strain}; empty for the common kind. */
    private static final EntityDataAccessor<String> DATA_STRAIN = SynchedEntityData.defineId(Infected.class, EntityDataSerializers.STRING);
    /** Those not players who wake a dormant one by coming near, as players do: Touhou Little Maid's maids. */
    public static final TagKey<EntityType<?>> WAKERS = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("wakes_the_dormant"));

    /** Client side: the swipe, started by {@link #EVENT_ATTACK}. */
    public final AnimationState attackAnimation = new AnimationState();
    /** Client side: the bite, started by {@link #EVENT_BITE}. */
    public final AnimationState biteAnimation = new AnimationState();

    /** How long a lead (a noise, the herd's heading) stays worth following, in ticks. */
    static final int LEAD_TICKS = 600;
    private static final int RAY_LEAD_TICKS = 400;
    /** How far it looks for others of its herd that are going somewhere. */
    static final double HERD_RANGE = 16;
    /** Leads this close together are the same place. */
    static final double SAME_LEAD = 4;
    private static final ResourceLocation THREAT_HEALTH = ApocMobs.id("threat_health");
    private static final ResourceLocation THREAT_DAMAGE = ApocMobs.id("threat_damage");
    private static final ResourceLocation THREAT_SPEED = ApocMobs.id("threat_speed");
    private static final ResourceLocation STRAIN_HEALTH = ApocMobs.id("strain_health");
    private static final ResourceLocation STRAIN_SPEED = ApocMobs.id("strain_speed");

    // Set lazily: registerGoals runs inside the super constructor, before field initialisers.
    private Archetype archetype;
    private Boolean elite;
    private GeneratorGoal generatorGoal;
    /** How many times it has called for help, and when last (game time). Saved. */
    private int calls;
    private long lastCall;
    /** The threat level it spawned at, and whether its abilities have been drawn. Saved. */
    private float threat;
    private boolean drawn;
    /** How far out it spawned ({@link Peril}). Saved. */
    private float peril;
    // Made lazily, like archetype: goals ask for it during construction.
    private Set<Ability> abilities;
    /** Where it means to go and look, and until when; null when nowhere. Not saved. */
    private @Nullable Place lead;
    private long leadUntil;
    private boolean behindLeader;
    private @Nullable UUID rayPlayer;
    /** What it runs from, until then ({@link #repel}). */
    private @Nullable Vec3 repelledFrom;
    private long repelledUntil;
    /** For how many ticks it has been at what {@link #act()} says. */
    private int actTicks;
    private boolean scaling;
    private @Nullable Vec3 waitingAt;
    private int waitingSince;
    private boolean fallingFromRay;
    private int crouchTicks;
    /** Struck in the head or the core. Not saved. */
    private boolean shaken;
    /** Ticks until it goes off ({@link Blast}), while its fuse burns; 0 while it does not. Not saved. */
    private int fuse;
    /** Going off, it hurts nobody, and it is after players only: one a story sends, which says itself who is hurt by it. Saved ({@code Harmless}), as put there with {@code /summon}. */
    private boolean harmless;
    /** The lead it last dropped, and until when it would have run: not taken up again from the herd before then. */
    private @Nullable Place dropped;
    private long droppedUntil;
    /** The boat it stands on, as it last looked, and the one it hangs at the side of or goes over that ({@link Decks}). Not saved. */
    private @Nullable Entity aboard, overSide;
    /** How it finds its way: about a boat's deck, once it has been on one, and everywhere else. */
    private @Nullable PathNavigation deck;
    private final PathNavigation land;
    /** The pieces of its body while it lies; null before it first has. Their ids are the next after its own. */
    private @Nullable LyingPart[] parts;
    /** The piece being struck now; null for its own box. And what last struck it, when, and on which. */
    private @Nullable LyingPart on, lastOn;
    private int lastBy;
    private long lastAt;

    public Infected(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        land = navigation;
        this.xpReward = isElite() ? MobsConfig.eliteExperience() : 5;
        // As the dragon does: ids kept for the parts, so that they are the same on the client as on the server.
        setId(ENTITY_COUNTER.getAndAdd(LyingPart.pieces(archetype()).size() + 1) + 1);
    }

    /** What kind of infected it is, from its entity type. */
    public Archetype archetype() {
        if (archetype == null) {
            Archetype a = InfectedTypes.archetypeOf(getType());
            archetype = a == null ? Archetype.SHAMBLER : a;
        }
        return archetype;
    }

    /** Whether it is its archetype's elite ({@link Elite}), from its entity type. */
    public boolean isElite() {
        if (elite == null) {
            InfectedTypes.Kind kind = InfectedTypes.kindOf(getType());
            elite = kind != null && kind.elite();
        }
        return elite;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LIMBS, 0);
        builder.define(DATA_CORE, 1.0F);
        builder.define(DATA_DORMANT, AWAKE);
        builder.define(DATA_SHATTERED, false);
        builder.define(DATA_ACT, 0);
        builder.define(DATA_STRAIN, "");
        builder.define(DATA_CLIMBING, false);
        builder.define(LANDED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(0, new RepelledGoal(this, 1.2));
        goalSelector.addGoal(0, new SwellGoal(this));
        goalSelector.addGoal(1, new ClimbGoal(this));
        goalSelector.addGoal(1, new BreachGoal(this));
        goalSelector.addGoal(1, new BuildGoal(this));
        goalSelector.addGoal(1, new StepOverGoal(this));
        goalSelector.addGoal(1, new StepOffGoal(this));
        goalSelector.addGoal(2, generatorGoal = new GeneratorGoal(this, 1.0));
        goalSelector.addGoal(2, new ScreamGoal(this));
        goalSelector.addGoal(2, new SmashGoal(this));
        goalSelector.addGoal(2, new SpitGoal(this));
        goalSelector.addGoal(2, new BreathGoal(this));
        goalSelector.addGoal(3, new LeapAtTargetGoal(this, 0.4F) {
            @Override
            public boolean canUse() {
                // Not over the water to somebody on a boat, nor off one.
                return canLeap() && Decks.after(Infected.this) == aboard && super.canUse();
            }
        });
        goalSelector.addGoal(3, new ScaleGoal(this));
        goalSelector.addGoal(3, new KeepAwayGoal(this, 1.15));
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.0, false) {
            @Override
            public boolean canUse() {
                return !KeepAwayGoal.holdsOff(Infected.this) && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return !KeepAwayGoal.holdsOff(Infected.this) && super.canContinueToUse();
            }

            /** Vanilla's second between blows, less of it the further out. */
            @Override
            protected boolean isTimeToAttack() {
                return getTicksUntilNextAttack() <= adjustedTickDelay(20) - adjustedTickDelay(MobsConfig.blowTicks(peril));
            }
        });
        goalSelector.addGoal(6, new InvestigateGoal(this, 0.9));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new HuntGoal(this));
        // Above everything: while dormant no other goal is even asked.
        goalSelector.addGoal(-1, new DormantGoal(this, false));
        targetSelector.addGoal(-1, new DormantGoal(this, true));
    }

    /**
     * Joining the level (spawned, or loaded with its chunk): the saved booking is back, but not the synced copy, the
     * speed modifiers or the pose. Done here rather than on the first tick, because an entity in a chunk that is in view
     * but outside the simulation distance never ticks, and a crawler there would be drawn standing on both legs.
     */
    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide()) return;
        Anatomy anatomy = Anatomies.of(getType());
        if (anatomy != null && hasData(Anatomies.STATE)) applyBody(anatomy, Anatomies.state(this));
        updatePose();
        findParts();
    }

    // --- the body, lying

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    /** Only while it lies ({@link LyingPart}). */
    @Override
    public boolean isMultipartEntity() {
        return inPieces();
    }

    private boolean inPieces() {
        return parts != null && getPose() == Pose.SWIMMING;
    }

    @Override
    public @Nullable PartEntity<?>[] getParts() {
        return parts;
    }

    /** Down on the ground, or up again: the pieces of its body are there to be struck, or not any more. Either side. */
    private void findParts() {
        boolean lies = getPose() == Pose.SWIMMING;
        if (lies && parts == null) {
            parts = LyingPart.pieces(archetype()).stream().map(piece -> new LyingPart(this, piece)).toArray(LyingPart[]::new);
            setId(getId());
        }
        if (parts == null) return;
        if (lies) for (LyingPart part : parts) part.follow();
        // Before it has joined the level, that asks for itself.
        if (isAddedToLevel()) LyingPart.find(level(), parts, lies);
    }

    /**
     * The piece of its body, lying, that the line from {@code from} to {@code to} of what strikes it now meets first; null for
     * its own box. By the boxes as they are: the game lets arrows reach a little past one, so that what it says is struck may
     * be the leg beside. Where it meets none of them, what the game says.
     */
    public @Nullable LyingPart met(Vec3 from, Vec3 to) {
        if (!inPieces()) return on;
        double own = met(getBoundingBox(), from, to), first = Double.MAX_VALUE, off = 0;
        LyingPart met = null;
        for (LyingPart part : parts) {
            double at = part.isPickable() ? met(part.getBoundingBox(), from, to) : Double.MAX_VALUE;
            if (at == Double.MAX_VALUE) continue;
            // Side by side they overlap a little: then the one whose middle is nearer.
            Vec3 there = from.add(to.subtract(from).normalize().scale(at));
            double aside = there.vectorTo(part.position()).horizontalDistanceSqr();
            if (at < first - 1e-3 || at < first + 1e-3 && aside < off) {
                met = part;
                first = at;
                off = aside;
            }
        }
        return met == null && own == Double.MAX_VALUE ? on : first < own ? met : null;
    }

    /** How far along it is that the line meets {@code box}; the most there is if it does not. */
    private static double met(AABB box, Vec3 from, Vec3 to) {
        return box.contains(from) ? 0 : box.clip(from, to).map(from::distanceTo).orElse(Double.MAX_VALUE);
    }

    /** {@code source} strikes it on {@code part}. Not a blast, nor what comes from nowhere in particular: those find the whole of it. */
    boolean struckOn(LyingPart part, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.getDirectEntity() == null) return false;
        on = part;
        try {
            return hurt(source, amount);
        } finally {
            on = null;
        }
    }

    /**
     * Whether {@code source} has just struck it in another place: a round that goes on through it, or a sweep, meets several
     * of its boxes, and counts once. Not the blast of a round that struck it: that is another blow.
     */
    private boolean struckElsewhere(DamageSource source) {
        if (parts == null || source.getDirectEntity() == null || source.is(DamageTypeTags.IS_EXPLOSION) || level().isClientSide()) return false;
        int by = source.getDirectEntity().getId();
        long now = level().getGameTime();
        if (by == lastBy && now == lastAt) return on != lastOn;
        lastBy = by;
        lastAt = now;
        lastOn = on;
        return false;
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            // Added without spawning rules (a structure, a test, a mod's addFreshEntity): draw now, at the threat here. On
            // the first tick rather than on joining, which may be while its chunk is still loading. Untouched, it fills
            // up to its new health (vanilla 1.21.1's leaders kept their old health: design decision 40).
            if (!drawn && level() instanceof ServerLevel server) draw(Threat.forSpawn(server, blockPosition()), getHealth() >= getMaxHealth());
            updatePose();
            if (crouchTicks > 0 && --crouchTicks == 0) entityData.set(LANDED, false);
            if (fallingFromRay && (onGround() || isInWater() || isPassenger())) {
                fallingFromRay = false;
                if (onGround()) crouchOnLanding();
            }
            if (fuse > 0) burnFuse();
        }
        if (act() != 0) actTicks++;
        if (level().isClientSide() && act() != 0) showAct();
        super.tick();
        if (inPieces()) for (LyingPart part : parts) part.follow();
    }

    /** The passenger still ticks and takes damage, but all goals wait until it has landed and stood up. */
    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || getVehicle() instanceof Ray || fallingFromRay || crouchTicks > 0;
    }

    void crouchOnLanding() {
        if (rayPlayer != null) leadUntil = level().getGameTime() + RAY_LEAD_TICKS;
        entityData.set(LANDED, true);
        crouchTicks = 10;
    }

    /** Its first lead belongs to the ray, even while the player is hidden under a roof. */
    void followFromRay(Player after) {
        if (getTarget() != null && getTarget() != after) setTarget(null);
        if (getTarget() == after) return;
        rayPlayer = null;
        follow(after.position(), level().getGameTime() + RAY_LEAD_TICKS);
        rayPlayer = after.getUUID();
    }

    public @Nullable Player rayPlayer() {
        if (rayPlayer == null) return null;
        Player player = level().getPlayerByUUID(rayPlayer);
        if (level().getGameTime() < leadUntil && player != null && player.isAlive() && !player.isSpectator()) return player;
        dropLead();
        return null;
    }

    void droppedByRay(@Nullable Player after) {
        waitingAt = null;
        if (after != null) followFromRay(after);
        setOnGround(false);
        setDeltaMovement(Vec3.ZERO);
        fallingFromRay = true;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        // At the far end they come off the roofs as they please.
        return !fallingFromRay && super.causeFallDamage(distance, multiplier * (1 - peril), source);
    }

    public boolean justLanded() {
        return entityData.get(LANDED);
    }

    /** A failed path, or five seconds trying to go somewhere without getting a block further. */
    boolean blocked() {
        var path = getNavigation().getPath();
        return path != null && !path.canReach() || waitingAt != null && tickCount - waitingSince >= 100;
    }

    /** Lying down while it lies, standing otherwise. */
    private void updatePose() {
        Pose pose = isLying() ? Pose.SWIMMING : Pose.STANDING;
        if (getPose() != pose && !isDeadOrDying()) setPose(pose);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        boolean everyHalfSecond = (tickCount + getId()) % 10 == 0;
        if (isDormant()) {
            if (everyHalfSecond && wakerNear()) wake();
            return;
        }
        // Only on a change: setSprinting swaps the speed modifier, which marks the attributes for syncing every time.
        if (archetype().sprints() || has(Ability.RUN)) {
            boolean sprint = shouldSprint();
            if (sprint != isSprinting()) setSprinting(sprint);
        }
        if (lead != null && (getTarget() != null || level().getGameTime() > leadUntil)) dropLead();
        if ((tickCount + getId()) % 20 == 0 && has(Ability.HERD) && getTarget() == null && lead == null) followHerd();
        if (getTarget() == null && lead == null) waitingAt = null;
        else if (waitingAt == null || distanceToSqr(waitingAt) >= 1) {
            waitingAt = position();
            waitingSince = tickCount;
        }
        if (everyHalfSecond) generatorGoal.look();
        // A downed target is left for anyone else in reach (design doc: the squad gets its window to rescue).
        LivingEntity target = getTarget();
        if (everyHalfSecond && target != null && !has(Ability.MERCILESS) && Targets.downed(target)) {
            LivingEntity other = prey();
            if (other != null && other != target && !Targets.downed(other)) setTarget(other);
        }
    }

    /** Whom it would hunt now, the best of them; null for nobody. */
    public @Nullable LivingEntity prey() {
        return Targets.best(this);
    }

    // --- what it is at

    /**
     * What it is at, as clients and the server both see it: winding up to something, for so many ticks in all (above zero);
     * doing it, for so many (below zero); or neither.
     */
    public int act() {
        return entityData.get(DATA_ACT);
    }

    /** Sets what it is {@link #act() at}, from now. */
    public void setAct(int act) {
        // A second shot can restart recoil before the first has finished on the client.
        entityData.set(DATA_ACT, act, this instanceof Gunner && act < 0);
        actTicks = 0;
    }

    /** How far through that it is, 0–1; 0 when it is at nothing. */
    public float actProgress(float partialTick) {
        int ticks = Math.abs(act());
        return ticks == 0 ? 0 : Math.clamp((actTicks + partialTick) / ticks, 0F, 1F);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_ACT.equals(key)) actTicks = 0;
        if (DATA_POSE.equals(key)) findParts();
    }

    /** Clients: what comes off it while it is at it. */
    private void showAct() {
        if (act() > 0) {
            if (archetype().goesOff() && random.nextFloat() < 0.3F + actProgress(0)) {
                // Light leaks out of it, more and more: a dead one hides its sacs as it lies.
                level().addParticle(Blast.GLOW, getRandomX(0.8), getY(0.3 + random.nextDouble() * 0.7), getRandomZ(0.8), 0, 0.1, 0);
            }
        } else if ((archetype() == Archetype.SCREAMER || archetype() == Archetype.RESONATOR) && actTicks % 5 == 1) {
            // Rings of it, going out from the mouth.
            level().addParticle(ParticleTypes.SCULK_SOUL, getX(), getEyeY(), getZ(), 0, 0.05, 0);
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                level().addParticle(ParticleTypes.CLOUD, getX(), getEyeY(), getZ(), Math.cos(a) * 0.5, 0.02, Math.sin(a) * 0.5);
            }
        } else if (archetype() == Archetype.SCORCHER) {
            Vec3 way = Vec3.directionFromRotation(getXRot(), yBodyRot), mouth = getEyePosition().add(0, -0.2, 0).add(way.scale(0.5));
            for (int i = 0; i < 7; i++) {
                Vec3 out = way.add(random.triangle(0, 0.3), random.triangle(0, 0.2), random.triangle(0, 0.3)).scale(0.2 + random.nextDouble() * 0.2);
                level().addParticle(i == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, out.x, out.y, out.z);
            }
        }
    }

    // --- boats one walks about on

    /** Whether it comes aboard one: all those of the land do, and of those of the water the common ones, who hold her too. */
    public boolean boards() {
        return !archetype().ofTheWater() || archetype() == Archetype.SUNKEN;
    }

    /** The boat it stands on; null if on none. On the server. */
    public @Nullable Entity aboard() {
        return aboard;
    }

    /** The boat at whose side it hangs, or over whose side it is on its way; null if none. On the server. */
    public @Nullable Entity overSide() {
        return overSide;
    }

    public void overSide(@Nullable Entity boat) {
        overSide = boat;
    }

    @Override
    public void updateSwimming() {
        super.updateSwimming();
        findWay();
    }

    /** Looks what it is on, and by that how it finds its way: once a tick. */
    protected void findWay() {
        if (level().isClientSide()) return;
        // In the water at her ladder it is not aboard yet.
        aboard = isInWater() ? null : Decks.under(this);
        if (aboard != null && deck == null) deck = new DeckNavigation(this, level());
        PathNavigation now = aboard != null ? deck : wayAbout();
        if (now != navigation) {
            navigation.stop();
            navigation = now;
        }
        mindWater();
    }

    /** After somebody on a boat one of the land goes as far as the water, and not into that. */
    private void mindWater() {
        if (archetype().ofTheWater()) return;
        float water = aboard == null && !isInWater() && Decks.after(this) != null ? -1 : PathType.WATER.getMalus();
        if (getPathfindingMalus(PathType.WATER) == water) return;
        setPathfindingMalus(PathType.WATER, water);
        // The way it is on may lead through some.
        if (water < 0) navigation.stop();
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        super.setTarget(target);
        if (!level().isClientSide()) mindWater();
    }

    /** Up a boat's ladder it does not get if there are as many aboard as there can be. */
    @Override
    public boolean onClimbable() {
        return super.onClimbable() && !Decks.barred(this);
    }

    /** How it finds its way where there is no boat under it. */
    protected PathNavigation wayAbout() {
        return land;
    }

    @Override
    public boolean isWithinMeleeAttackRange(LivingEntity target) {
        return super.isWithinMeleeAttackRange(target) && Decks.reaches(this, target);
    }

    // --- climbing

    /** On its way up a ladder or the others' backs, or held there. */
    public boolean isClimbing() {
        return entityData.get(DATA_CLIMBING);
    }

    public void setClimbing(boolean climbing) {
        entityData.set(DATA_CLIMBING, climbing);
    }

    /** Whether it crowds at a wall with the others to get over it ({@link ScaleGoal}): then they do not shove each other off. */
    public boolean scaling() {
        return scaling;
    }

    public void setScaling(boolean scaling) {
        this.scaling = scaling;
    }

    @Override
    public boolean isPushable() {
        return !scaling && overSide == null && super.isPushable();
    }

    @Override
    protected void doPush(Entity other) {
        if (!scaling && overSide == null) super.doPush(other);
    }

    // --- going off

    private @Nullable Blast blast() {
        return Blast.ALL.of(getType());
    }

    private boolean lights(Blast.Trigger on) {
        Blast blast = blast();
        return blast != null && blast.trigger() == on;
    }

    /** Goes off on whoever it reaches, or what stands in between: it never claws. */
    public boolean goesOffOnTouch() {
        return lights(Blast.Trigger.TOUCH);
    }

    /** Lights its fuse, if it has one, it does not burn yet and its core is whole: what goes off is in the core's hold. */
    public void light() {
        Blast blast = blast();
        if (blast == null || fuse > 0 || Anatomies.state(this).coreGone()) return;
        fuse = blast.fuse();
        setAct(fuse);
        playSound(fuseSound(), 1.6F, 20F / (10 + fuse));
    }

    /** What its fuse sounds like as it burns. */
    protected SoundEvent fuseSound() {
        return MobsSounds.FUSE.get();
    }

    /** Whether it is about to go off, dead or alive. */
    public boolean fuseBurns() {
        return fuse > 0 && !Anatomies.state(this).coreGone();
    }

    /** Whether nobody is hurt when it goes off, and it is after players only: a story's. */
    public boolean harmless() {
        return harmless;
    }

    private void burnFuse() {
        if (!(level() instanceof ServerLevel server)) return;
        if (!fuseBurns()) {
            // Its core is gone: nothing sets it off any more.
            fuse = 0;
            setAct(0);
            if (isDeadOrDying() && !Ash.crumbling(this)) Ash.crumble(server, this);
            return;
        }
        if (--fuse > 0) return;
        Blast blast = blast();
        setAct(0);
        if (blast == null) return; // the data packs no longer say so
        // As vanilla's creeper: no death of its own, so it leaves nothing; one that was dead has left it already.
        Vec3 middle = getBoundingBox().getCenter();
        AnatomyEvents.burst(this);
        blast.goOff(server, this, middle);
        remove(RemovalReason.KILLED);
    }

    @Override
    public void die(DamageSource source) {
        if (lights(Blast.Trigger.DEATH) || lights(Blast.Trigger.DISTURBED)) light();
        boolean alreadyDead = dead;
        super.die(source);
        // Only a death accepted by the server spills acid. Losing the head is distinct from shattering the core.
        if (!alreadyDead && dead && level() instanceof ServerLevel server) {
            Spit spit = Spit.ALL.of(getType());
            if (spit != null && !Anatomies.state(this).shattered()) Puddle.spill(server, spit.puddle(), position(), this);
        }
    }

    /** While its fuse burns a dead one lies where it fell. */
    @Override
    protected void tickDeath() {
        if (fuse == 0 || deathTime < 19) super.tickDeath();
    }

    // --- dormancy

    /**
     * Falls dormant (design doc: every infected outside a horde is born so, but elites, design decision 40): against a
     * wall if one is beside it, its back to it; otherwise lying on the ground playing dead.
     */
    public void fallDormant() {
        fallDormant(level());
    }

    /** As {@link #fallDormant()}, reading the walls from {@code blocks}. An elite never falls dormant. */
    public void fallDormant(BlockGetter blocks) {
        if (isElite()) return;
        for (Direction d : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
            BlockPos wall = blockPosition().relative(d);
            if (blocks.getBlockState(wall).isFaceSturdy(blocks, wall, d.getOpposite())
                    && blocks.getBlockState(wall.above()).isFaceSturdy(blocks, wall.above(), d.getOpposite())) {
                float yaw = d.getOpposite().toYRot();
                setYRot(yaw);
                setYBodyRot(yaw);
                setYHeadRot(yaw);
                entityData.set(DATA_DORMANT, LEANING);
                return;
            }
        }
        entityData.set(DATA_DORMANT, LYING);
    }

    /** Wakes, if dormant, with a groan. */
    public void wake() {
        if (!isDormant()) return;
        entityData.set(DATA_DORMANT, AWAKE);
        playAmbientSound();
    }

    public boolean isDormant() {
        return dormancy() != AWAKE;
    }

    /** {@link #AWAKE}, {@link #LEANING}, {@link #LYING} or {@link #STANDING}, as clients and the server both see it. */
    public byte dormancy() {
        return entityData.get(DATA_DORMANT);
    }

    protected void setDormancy(byte dormancy) {
        entityData.set(DATA_DORMANT, dormancy);
    }

    /** One near enough to wake it, a player (not in creative or spectating) or one of {@link #WAKERS}. */
    protected boolean wakerNear() {
        double furthest = Math.max(MobsConfig.wakeRange(), MobsConfig.creepingWakeRange());
        return level().getNearestPlayer(getX(), getY(), getZ(), furthest, e -> e instanceof Player p && !p.isSpectator() && !p.isCreative() && wakes(p)) != null
                || !level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(furthest), e -> e.getType().is(WAKERS) && e.isAlive() && wakes(e)).isEmpty();
    }

    /** Whether {@code e} is near enough to wake it: nearer if they creep ({@link MobsConfig}). */
    private boolean wakes(Entity e) {
        double range = e.isShiftKeyDown() ? MobsConfig.creepingWakeRange() : MobsConfig.wakeRange();
        return distanceToSqr(e) <= range * range;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (struckElsewhere(source)) return false;
        if (isDeadOrDying()) AnatomyEvents.struckDead(this, source, amount);
        boolean hurt = super.hurt(source, amount);
        // Not a killing blow: one playing dead stays down, and a shattered one does not spring up before it crumbles.
        if (hurt && level() instanceof ServerLevel server && !isDeadOrDying()) {
            wake();
            if (lights(Blast.Trigger.HALF_HEALTH) && getHealth() <= getMaxHealth() / 2) light();
            // Only the players' side sets it off (the rule its hearing uses), not a skeleton's stray arrow, a golem or a
            // machine: each call spends one of its few, and the director's budget.
            if (isElite() && source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof Enemy)
                    && PlayerSide.is(attacker) && mayCall(server) && random.nextDouble() < MobsConfig.callChance()) {
                callForHelp(server, attacker);
            }
        }
        return hurt;
    }

    // --- elites

    /** Why a call asks for help, for the director's data and logs. */
    public static final ResourceLocation ELITE_CALL = ApocMobs.id("elite_call");

    /** Whether it may call for help now: calls left in its life, and the last one long enough ago. */
    private boolean mayCall(ServerLevel server) {
        return calls < MobsConfig.callsPerLife() && (calls == 0 || server.getGameTime() - lastCall >= MobsConfig.callCooldownTicks());
    }

    /**
     * Calls for help, as vanilla's zombie leaders do (design decision 40), but only calls, never conjures: a roar that wakes
     * the infected within the config's {@code callRadius} and brings them to {@code attacker} (or to it), and a request to
     * the director ({@link ReinforcementEvent}) for a small visit within its own budget and caps.
     *
     * @return how many the director granted (0 without one)
     */
    public int callForHelp(ServerLevel server, @Nullable LivingEntity attacker) {
        calls++;
        lastCall = server.getGameTime();
        playSound(MobsSounds.ELITE_CALL.get(), 3.0F, getVoicePitch());
        return rouse(server, attacker, MobsConfig.callRadius(), MobsConfig.callSize(), ELITE_CALL);
    }

    /**
     * Wakes the infected within {@code r} and brings them to {@code target} (or to it), and asks the director for as many as
     * {@code size} more, for the reason {@code why}. A target in another dimension (the ark's gunner) is nobody to go to.
     *
     * @return how many the director granted (0 without one)
     */
    public int rouse(ServerLevel server, @Nullable LivingEntity target, double r, int size, ResourceLocation why) {
        if (target != null && target.level() != server) target = null;
        ReinforcementEvent call = new ReinforcementEvent(server, blockPosition(), size, this, target, why);
        if (size > 0) NeoForge.EVENT_BUS.post(call);
        // After the director has answered, so what it sent within reach is woken and led too.
        Vec3 where = target != null ? target.position() : position();
        for (Infected other : server.getEntitiesOfClass(Infected.class, getBoundingBox().inflate(r),
                o -> o != this && o.isAlive() && o.distanceToSqr(this) <= r * r)) {
            other.wake();
            other.follow(where);
        }
        return call.granted();
    }

    /** How many times it has called for help. */
    public int calls() {
        return calls;
    }

    // --- threat and abilities

    /**
     * Draws its abilities at {@code threat} (design doc: fixed when it spawns; an elite's raised, {@link #abilityThreat()})
     * and scales its numbers by it: health, damage and speed grow, the core does not. {@code heal} fills the health up to
     * the new maximum.
     */
    public void draw(float threat, boolean heal) {
        this.threat = threat;
        this.drawn = true;
        peril = level() instanceof ServerLevel server ? Peril.at(server, blockPosition()) : 0;
        abilities().clear();
        abilities().addAll(AbilityLadder.draw(getType(), abilityThreat(), peril, random));
        scale(Attributes.MAX_HEALTH, THREAT_HEALTH, MobsConfig.healthPerLevel());
        scale(Attributes.ATTACK_DAMAGE, THREAT_DAMAGE, MobsConfig.damagePerLevel());
        scale(Attributes.MOVEMENT_SPEED, THREAT_SPEED, MobsConfig.speedPerLevel());
        FarEnd.strengthen(this, peril);
        if (isElite()) Elite.strengthen(this);
        // One told what it is before it spawns (a command's or a spawn pool's data) stays that, wherever it is.
        takeAfter(strainId() != null ? strainId() : Strain.draw(getType(), level().getBiome(blockPosition()), random));
        if (heal) setHealth(getMaxHealth());
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(has(Ability.BREAK_DOORS));
    }

    /** What the land made of it ({@link Strain}); null for one of the common kind. Of clients it knows the id alone. */
    public @Nullable Strain strain() {
        return strainId() == null ? null : Strain.ALL.entries().get(strainId());
    }

    public @Nullable ResourceLocation strainId() {
        String id = entityData.get(DATA_STRAIN);
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    /** Makes it one of the strain {@code id}, its health and speed too; null: of the common kind. */
    public void takeAfter(@Nullable ResourceLocation id) {
        entityData.set(DATA_STRAIN, id == null ? "" : id.toString());
        Strain strain = strain();
        times(Attributes.MAX_HEALTH, STRAIN_HEALTH, strain == null ? 1 : strain.health());
        times(Attributes.MOVEMENT_SPEED, STRAIN_SPEED, strain == null ? 1 : strain.speed());
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    private void times(Holder<Attribute> attribute, ResourceLocation id, double times) {
        AttributeInstance a = getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(id);
        if (times != 1) a.addPermanentModifier(new AttributeModifier(id, times - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    @Override
    public boolean fireImmune() {
        Strain strain = entityData == null ? null : strain();
        return super.fireImmune() || strain != null && strain.fireProof() || has(Ability.FIREPROOF);
    }

    private void scale(Holder<Attribute> attribute, ResourceLocation id, double perLevel) {
        AttributeInstance a = getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(id);
        if (threat > 0 && perLevel > 0) {
            a.addPermanentModifier(new AttributeModifier(id, threat * perLevel, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    /** How far out it spawned, 0 to 1 ({@link Peril}). */
    public float peril() {
        return peril;
    }

    /** The threat level it spawned at. */
    public float threat() {
        return threat;
    }

    /** The threat level it draws its abilities at: where it spawned, raised for an elite (no further than 100). */
    public float abilityThreat() {
        return isElite() ? Math.min(100, threat + MobsConfig.eliteThreatBonus()) : threat;
    }

    public boolean has(Ability ability) {
        return abilities().contains(ability);
    }

    /** Its abilities; for tests and commands to set. */
    public Set<Ability> abilities() {
        if (abilities == null) abilities = EnumSet.noneOf(Ability.class);
        return abilities;
    }

    /** Leaps at a target a few blocks off: runners always, others from T35 by the ladder; never on its belly. */
    public boolean canLeap() {
        return !isLying() && (archetype().leaps() || has(Ability.LEAP));
    }

    /** Goes up ladders and up others' backs: the common ones do, on their feet and with an arm left. */
    public boolean canClimb() {
        return archetype().climbs() && !isLying() && !isArmless();
    }

    /** Breaks what is in its way, if it has the ability: not with both arms gone (design doc). */
    public boolean canBreak() {
        // On a boat nothing that is in its way is a block.
        return !isArmless() && aboard == null && (has(Ability.BREAK_DOORS) || has(Ability.BREACH) || has(Ability.DIG));
    }

    /** Where it means to go and look, if anywhere (a stale lead is none, even before its AI next runs). */
    public @Nullable Vec3 lead() {
        return lead != null && level().getGameTime() <= leadUntil ? lead.now() : null;
    }

    /** The boat on which that is; null if on none. */
    public @Nullable Entity leadOn() {
        return lead() == null || lead.on() == null || lead.on().isRemoved() ? null : lead.on();
    }

    public void followLeader(Vec3 where) {
        if (rayPlayer() != null) return;
        heard(where);
        behindLeader = true;
    }

    public boolean behindLeader() {
        return behindLeader;
    }

    /** Sets out to look at {@code where} (unless it has a target), for {@link #LEAD_TICKS}: a fresh lead. */
    public void follow(Vec3 where) {
        follow(where, level().getGameTime() + LEAD_TICKS);
    }

    /** Sets out to look at {@code where} until game time {@code until}, unless it has a target. */
    public void follow(Vec3 where, long until) {
        if (getTarget() != null || until <= level().getGameTime() || rayPlayer() != null) return;
        behindLeader = false;
        lead = Place.of(level(), where);
        leadUntil = until;
        mindWater();
    }

    /** Done with its lead (arrived, gave up, or it went stale): it will not take the same one up again from the herd. */
    public void dropLead() {
        rayPlayer = null;
        if (lead == null) return;
        dropped = lead;
        droppedUntil = leadUntil;
        lead = null;
    }

    /**
     * Driven off by something at {@code from} for {@code ticks} ({@link RepelledGoal}); it has forgotten what it was going to
     * look at by then. Not an elite, nor a boss, nor one asleep.
     */
    public void repel(Vec3 from, int ticks) {
        if (isElite() || getType().is(ApocTags.Entities.BOSS) || isDormant()) return;
        repelledFrom = from;
        repelledUntil = level().getGameTime() + ticks;
        dropLead();
    }

    /** It has done with whoever it was after, and goes away from {@code from}, whatever it is and whatever is done to it: good for a second. */
    public void leave(Vec3 from) {
        wake();
        repelledFrom = from;
        repelledUntil = level().getGameTime() + 20;
        dropLead();
        setTarget(null);
    }

    /** It does not go after all. */
    public void stay() {
        repelledUntil = 0;
    }

    /** Whether nothing of it is missing or broken, and it stands. */
    public boolean whole() {
        return !isLying() && entityData.get(DATA_LIMBS) == 0 && !isShattered();
    }

    /** What it is running from, if anything. */
    public @Nullable Vec3 repelledFrom() {
        return repelledFrom != null && level().getGameTime() < repelledUntil ? repelledFrom : null;
    }

    /** It heard something at {@code where} ({@link Ability#HEAR}). */
    public void heard(Vec3 where) {
        wake();
        follow(where);
    }

    /**
     * The herd ({@link Ability#HERD}): goes where the nearest of its kind that is going somewhere is going. A lead
     * passed along keeps its own end time, so a herd lets a lead go together; one it has just dropped it does not take
     * back, so they do not hand it round for ever.
     */
    private void followHerd() {
        Infected leader = null;
        double best = HERD_RANGE * HERD_RANGE;
        for (Infected other : level().getEntitiesOfClass(Infected.class, getBoundingBox().inflate(HERD_RANGE),
                o -> o != this && o.isAlive() && goesWith(o) && (o.getTarget() != null || o.lead() != null))) {
            double d = distanceToSqr(other);
            if (d < best) {
                best = d;
                leader = other;
            }
        }
        if (leader == null) return;
        LivingEntity target = leader.getTarget();
        Vec3 where = target != null ? target.position() : leader.lead();
        long until = target != null ? level().getGameTime() + LEAD_TICKS : leader.leadUntil;
        if (dropped != null && level().getGameTime() < droppedUntil && where.distanceToSqr(dropped.now()) < SAME_LEAD * SAME_LEAD) return;
        follow(where, until);
    }

    /** Whether it would follow {@code other} wherever that is going. */
    protected boolean goesWith(Infected other) {
        return true;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
                                        @Nullable SpawnGroupData groupData) {
        groupData = super.finalizeSpawn(level, difficulty, spawnType, groupData);
        // Structure pieces finalize their mobs while the world generates, off the main thread: reading the level from
        // there waits on the main thread for a chunk still being made, and never returns. Those draw on their first tick.
        if (level instanceof ServerLevel) draw(Threat.forSpawn(level.getLevel(), blockPosition()), true);
        // Hordes (M4a) will spawn as events, and reinforcements a leader called for as such (the lib's ReinforcementEvent),
        // both awake; every other infected is born dormant. Its walls are read from the level it is being added to (while
        // the world generates, the region being made), never the server level.
        if (spawnType != MobSpawnType.EVENT && spawnType != MobSpawnType.REINFORCEMENT && !has(Ability.SLEEPLESS)) fallDormant(level);
        return groupData;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (strainId() != null) tag.putString("Strain", strainId().toString());
        if (isDormant()) tag.putByte("Dormant", dormancy());
        if (harmless) tag.putBoolean("Harmless", true);
        if (fallingFromRay) tag.putBoolean("FallingFromRay", true);
        if (rayPlayer != null) {
            tag.putUUID("RayPlayer", rayPlayer);
            tag.putLong("RayUntil", leadUntil);
        }
        if (crouchTicks > 0) tag.putInt("CrouchTicks", crouchTicks);
        if (calls > 0) {
            tag.putInt("Calls", calls);
            tag.putLong("LastCall", lastCall);
        }
        if (!drawn) return;
        tag.putFloat("Threat", threat);
        if (peril > 0) tag.putFloat("Peril", peril);
        ListTag list = new ListTag();
        for (Ability a : abilities()) list.add(StringTag.valueOf(a.getSerializedName()));
        tag.put("Abilities", list);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Its health and speed are saved with its attributes.
        entityData.set(DATA_STRAIN, tag.getString("Strain"));
        byte dormant = tag.getByte("Dormant");
        // An elite never sleeps, whatever its data says (a /summon, a structure's copy).
        entityData.set(DATA_DORMANT, !isElite() && dormant >= LEANING && dormant <= STANDING ? dormant : AWAKE);
        harmless = tag.getBoolean("Harmless");
        fallingFromRay = tag.getBoolean("FallingFromRay");
        if (tag.hasUUID("RayPlayer")) {
            rayPlayer = tag.getUUID("RayPlayer");
            leadUntil = tag.getLong("RayUntil");
            Player after = rayPlayer();
            if (after != null) lead = Place.of(level(), after.position());
        }
        crouchTicks = tag.getInt("CrouchTicks");
        entityData.set(LANDED, crouchTicks > 0);
        calls = tag.getInt("Calls");
        lastCall = tag.getLong("LastCall");
        if (!tag.contains("Abilities", Tag.TAG_LIST)) return;
        drawn = true;
        threat = tag.getFloat("Threat");
        peril = tag.getFloat("Peril");
        abilities().clear();
        for (Tag t : tag.getList("Abilities", Tag.TAG_STRING)) {
            for (Ability a : Ability.values()) if (a.getSerializedName().equals(t.getAsString())) abilities().add(a);
        }
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(has(Ability.BREAK_DOORS));
    }

    /** A sprinter runs at a target it can see within {@link #SPRINT_RANGE}, and walks otherwise. A crawler never runs. */
    private boolean shouldSprint() {
        LivingEntity target = getTarget();
        double range = SPRINT_RANGE * (1 + peril);
        return target != null && target.isAlive() && !isLying() && distanceToSqr(target) < range * range
                && (has(Ability.RELENTLESS) || dev.apoc.mobs.npc.Smoke.sees(this, target)) && !getNavigation().isDone();
    }

    /**
     * Called when a hit was booked against its core or a limb: the body catches up. A leg lost lets it down only as it
     * next ticks, so the other pellets of the shot still meet it standing.
     */
    public void anatomyChanged(Anatomy anatomy, AnatomyState state, @Nullable Hit hit) {
        if (hit != null && (hit.where() == Hit.Where.CORE || hit.limb() == Limb.HEAD)) shaken = true;
        applyBody(anatomy, state);
    }

    /** Whether it was struck in the head or the core since it last {@linkplain #steady() steadied} itself. */
    public boolean shaken() {
        return shaken;
    }

    public void steady() {
        shaken = false;
    }

    /** Whether it still has the arm it smashes and takes down walls with ({@link Smash}). */
    public boolean hasSmashingArm() {
        return Smash.ALL.of(getType()) != null && !limb(Limb.RIGHT_ARM).gone();
    }

    /** Syncs the core and limbs to clients and sets the speed they leave it. */
    private void applyBody(Anatomy anatomy, AnatomyState state) {
        entityData.set(DATA_LIMBS, state.limbBits());
        entityData.set(DATA_CORE, Math.clamp(state.core(anatomy) / anatomy.core().health(), 0F, 1F));
        entityData.set(DATA_SHATTERED, state.shattered());
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(CRAWL_MODIFIER);
        speed.removeModifier(LIMP_MODIFIER);
        if (isCrawling()) {
            speed.addTransientModifier(new AttributeModifier(CRAWL_MODIFIER, CRAWL_SPEED - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            int broken = count(Limb.State.CRIPPLED, Limb.RIGHT_LEG, Limb.LEFT_LEG);
            if (broken > 0) {
                double kept = Math.pow(1 - LIMP_PER_LEG, broken);
                speed.addTransientModifier(new AttributeModifier(LIMP_MODIFIER, kept - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    /** A limb's state, as clients and the server both see it. */
    public Limb.State limb(Limb limb) {
        return AnatomyState.limbFromBits(entityData.get(DATA_LIMBS), limb);
    }

    /** Its core shattered (it is dying, upright, crumbling to ash). */
    public boolean isShattered() {
        return entityData.get(DATA_SHATTERED);
    }

    /** Its body burst: nothing of it is left to be seen, though it is still dying. */
    public boolean isBurst() {
        return AnatomyState.burstFromBits(entityData.get(DATA_LIMBS));
    }

    /** The share of its core left, 0–1, as clients and the server both see it. */
    public float coreLeft() {
        return entityData.get(DATA_CORE);
    }

    /** How high over its feet its neck is while it lies, in blocks: what is drawn and what is struck go by it. */
    public double lies() {
        return HitLocator.LYING_NECK.y;
    }

    /** How far down its face looks, in degrees: 90 is straight down. */
    public float nod() {
        return getXRot();
    }

    /** Where {@code piece} of its body is while it lies, seen from the neck, along the body: to its right, up from its feet, ahead. */
    Vec3 lays(LyingPart.Piece piece) {
        return piece.still() != null && dormancy() == LYING ? piece.still() : new Vec3(piece.right(), 0, piece.ahead());
    }

    /** Down on the ground: crawling, or lying dormant playing dead. The body is laid flat and the core is low. */
    public boolean isLying() {
        return !(getVehicle() instanceof Ray) && (dormancy() == LYING || isCrawling());
    }

    /** How far its body leans down (up below zero) as it lies, in degrees, round the neck: of one that swims so. */
    public float bodyPitch() {
        return 0;
    }

    /** A leg is gone, so it crawls. */
    public boolean isCrawling() {
        return limb(Limb.RIGHT_LEG).gone() || limb(Limb.LEFT_LEG).gone();
    }

    /** No arms to claw with: it can only bite. */
    public boolean isArmless() {
        return limb(Limb.RIGHT_ARM).gone() && limb(Limb.LEFT_ARM).gone();
    }

    private int count(Limb.State state, Limb... limbs) {
        int n = 0;
        for (Limb l : limbs) if (limb(l) == state) n++;
        return n;
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return pose == Pose.SWIMMING ? CRAWLING : super.getDefaultDimensions(pose);
    }

    /**
     * A claw swipe, or a bite: vanilla's melee hit with damage types of its own, and the animation on clients. Each arm
     * broken or gone weakens the claws; with no arms left it bites, and now and then it bites anyway.
     */
    @Override
    public boolean doHurtTarget(Entity target) {
        if (goesOffOnTouch()) {
            light();
            return true;
        }
        boolean club = this instanceof Gunner && !getMainHandItem().isEmpty();
        boolean bite = archetype().onlyBites() || isArmless() || !club && random.nextFloat() < MobsConfig.biteChance();
        float damage = blow(bite);
        Strain strain = strain();
        DamageSource source = bite ? InfectedDamage.bite(this) : InfectedDamage.claw(this, strain == null ? InfectedDamage.CLAW : strain.claw().damage());
        if (level() instanceof ServerLevel server) damage = EnchantmentHelper.modifyDamage(server, getWeaponItem(), target, source, damage);
        level().broadcastEntityEvent(this, bite ? EVENT_BITE : EVENT_ATTACK);
        boolean hit = target.hurt(source, damage);
        if (hit) {
            if (level() instanceof ServerLevel server) EnchantmentHelper.doPostAttackEffects(server, target, source);
            setLastHurtMob(target);
            // Vanilla lets nothing hurt whoever was just hurt for half a second, so ten of them would do no more than one.
            if (peril > 0 && target instanceof LivingEntity living) living.invulnerableTime = Math.min(living.invulnerableTime, 10 + MobsConfig.breather(peril));
            if (!bite && strain != null && target instanceof LivingEntity living) strain.claw().after(living, this);
            playSound(MobsSounds.INFECTED_ATTACK.get(), 1.0F, getVoicePitch());
        }
        return hit;
    }

    /** What its claw or its bite deals, before what it lands on has its say: a claw loses a share with each arm. */
    public float blow(boolean bite) {
        float damage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        return bite ? damage : damage * clawShare();
    }

    /**
     * Whether it can strike {@code target} now: in reach and in sight. Distance alone will not do: a player pressed to
     * the other side of a door or a pane is close, but out of reach of a claw until the door is down.
     */
    public boolean canStrike(LivingEntity target) {
        return isWithinMeleeAttackRange(target) && getSensing().hasLineOfSight(target);
    }

    /** Whether it can strike the block at {@code pos} now: in reach (or standing on it), with nothing in between. */
    public boolean canStrike(BlockPos pos) {
        if (!getAttackBoundingBox().inflate(0.01).intersects(new AABB(pos))) return false;
        BlockHitResult hit = level().clip(new ClipContext(getEyePosition(), Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        return hit.getBlockPos().equals(pos);
    }

    /** The safehouse generator it is going for, if any ({@link GeneratorGoal}). */
    public @Nullable BlockPos generator() {
        return generatorGoal.generator();
    }

    /**
     * With no arms left it can only bite, from much closer (design decision 31): the attack box keeps only
     * {@code armlessReach} of vanilla's reach past its own box.
     */
    @Override
    protected AABB getAttackBoundingBox() {
        AABB box = super.getAttackBoundingBox();
        if (!isArmless()) return box;
        double cut = MELEE_REACH * (1 - MobsConfig.armlessReach());
        return box.inflate(-cut, 0, -cut);
    }

    /** What a claw keeps of its damage: a quarter off for each arm broken or gone. */
    float clawShare() {
        int lost = 2 - count(Limb.State.INTACT, Limb.RIGHT_ARM, Limb.LEFT_ARM);
        return 1 - CLAW_LOSS_PER_ARM * lost;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_ATTACK) {
            attackAnimation.start(tickCount);
        } else if (id == EVENT_BITE) {
            biteAnimation.start(tickCount);
        } else if (id == EntityEvent.POOF) {
            // No puff of smoke when it is taken away: it has crumbled to ash by then.
        } else {
            super.handleEntityEvent(id);
        }
    }

    /** The infected are on one side: whatever is in {@code #apoc:infected} is an ally, from any mod. */
    @Override
    public boolean isAlliedTo(Entity other) {
        return super.isAlliedTo(other) || other.getType().is(ApocTags.Entities.INFECTED) && getType().is(ApocTags.Entities.INFECTED);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return MobsSounds.INFECTED_AMBIENT.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return MobsSounds.INFECTED_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.INFECTED_DEATH.get();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(MobsSounds.INFECTED_STEP.get(), 0.15F, isLying() ? 0.6F : 1.0F);
    }

    /** Lower and hoarser than a zombie; an elite lower still. */
    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * (isElite() ? 0.7F : 0.85F);
    }
}
