package dev.apoc.mobs.entity;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Hit;
import dev.apoc.mobs.anatomy.Limb;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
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
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * An infected: one class for every {@link Archetype}, which it takes from its entity type. It walks, hunts and claws as
 * its archetype says. Death is vanilla health alone; the core and limbs are booked beside it ({@link Anatomies}), and
 * the body follows the limbs: with a leg cut off it crawls, low enough to get through a one-block gap; a broken leg
 * limps; a broken or missing arm claws weaker, and with both arms gone it can only bite.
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

    /** Client side: the swipe, started by {@link #EVENT_ATTACK}. */
    public final AnimationState attackAnimation = new AnimationState();
    /** Client side: the bite, started by {@link #EVENT_BITE}. */
    public final AnimationState biteAnimation = new AnimationState();

    // Set lazily: registerGoals runs inside the super constructor, before field initialisers.
    private Archetype archetype;

    public Infected(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        this.xpReward = 5;
    }

    /** What kind of infected it is, from its entity type. */
    public Archetype archetype() {
        if (archetype == null) {
            Archetype a = InfectedTypes.archetypeOf(getType());
            archetype = a == null ? Archetype.SHAMBLER : a;
        }
        return archetype;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LIMBS, 0);
        builder.define(DATA_CORE, 1.0F);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (archetype().leaps()) {
            goalSelector.addGoal(3, new LeapAtTargetGoal(this, 0.4F) {
                @Override
                public boolean canUse() {
                    return !isLying() && super.canUse();
                }
            });
        }
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, false));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, IronGolem.class, true));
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
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) updatePose();
        super.tick();
    }

    /** Lying down while it lies, standing otherwise. */
    private void updatePose() {
        Pose pose = isLying() ? Pose.SWIMMING : Pose.STANDING;
        if (getPose() != pose && !isDeadOrDying()) setPose(pose);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        // Only on a change: setSprinting swaps the speed modifier, which marks the attributes for syncing every time.
        if (archetype().sprints()) {
            boolean sprint = shouldSprint();
            if (sprint != isSprinting()) setSprinting(sprint);
        }
    }

    /** A sprinter runs at a target it can see within {@link #SPRINT_RANGE}, and walks otherwise. A crawler never runs. */
    private boolean shouldSprint() {
        LivingEntity target = getTarget();
        return target != null && target.isAlive() && !isLying() && distanceToSqr(target) < SPRINT_RANGE * SPRINT_RANGE
                && getSensing().hasLineOfSight(target) && !getNavigation().isDone();
    }

    /** Called when a hit was booked against its core or a limb: the body catches up. */
    public void anatomyChanged(Anatomy anatomy, AnatomyState state, Hit hit) {
        applyBody(anatomy, state);
        updatePose();
    }

    /** Syncs the core and limbs to clients and sets the speed they leave it. */
    private void applyBody(Anatomy anatomy, AnatomyState state) {
        entityData.set(DATA_LIMBS, state.limbBits());
        entityData.set(DATA_CORE, Math.clamp(state.core(anatomy) / anatomy.core().health(), 0F, 1F));
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(CRAWL_MODIFIER);
        speed.removeModifier(LIMP_MODIFIER);
        if (isLying()) {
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

    /** The share of its core left, 0–1, as clients and the server both see it. */
    public float coreLeft() {
        return entityData.get(DATA_CORE);
    }

    /** Down on the ground: a leg is gone, so it crawls. */
    public boolean isLying() {
        return limb(Limb.RIGHT_LEG) == Limb.State.SEVERED || limb(Limb.LEFT_LEG) == Limb.State.SEVERED;
    }

    /** No arms to claw with: it can only bite. */
    public boolean isArmless() {
        return limb(Limb.RIGHT_ARM) == Limb.State.SEVERED && limb(Limb.LEFT_ARM) == Limb.State.SEVERED;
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
        boolean bite = isArmless() || random.nextFloat() < MobsConfig.biteChance();
        float damage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (!bite) damage *= clawShare();
        DamageSource source = bite ? InfectedDamage.bite(this) : InfectedDamage.claw(this);
        if (level() instanceof ServerLevel server) damage = EnchantmentHelper.modifyDamage(server, getWeaponItem(), target, source, damage);
        level().broadcastEntityEvent(this, bite ? EVENT_BITE : EVENT_ATTACK);
        boolean hit = target.hurt(source, damage);
        if (hit) {
            if (level() instanceof ServerLevel server) EnchantmentHelper.doPostAttackEffects(server, target, source);
            setLastHurtMob(target);
            playSound(MobsSounds.INFECTED_ATTACK.get(), 1.0F, getVoicePitch());
        }
        return hit;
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

    /** Lower and hoarser than a zombie. */
    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * 0.85F;
    }
}
