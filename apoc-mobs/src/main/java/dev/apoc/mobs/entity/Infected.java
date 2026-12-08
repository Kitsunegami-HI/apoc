package dev.apoc.mobs.entity;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.MobsSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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

/**
 * An infected: one class for every {@link Archetype}, which it takes from its entity type. It walks, hunts and claws as
 * its archetype says. Death is vanilla health alone; the core and limbs are booked beside it.
 */
public class Infected extends Monster {
    /** Sent to clients when it swipes, to play the attack animation. */
    public static final byte EVENT_ATTACK = 4;
    /** How far off a sprinter breaks into a run at a target it can see. */
    static final double SPRINT_RANGE = 20;

    /** Client side: the swipe, started by {@link #EVENT_ATTACK}. */
    public final AnimationState attackAnimation = new AnimationState();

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
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (archetype().leaps()) goalSelector.addGoal(3, new LeapAtTargetGoal(this, 0.4F));
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, false));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, IronGolem.class, true));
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

    /** A sprinter runs at a target it can see within {@link #SPRINT_RANGE}, and walks otherwise. */
    private boolean shouldSprint() {
        LivingEntity target = getTarget();
        return target != null && target.isAlive() && distanceToSqr(target) < SPRINT_RANGE * SPRINT_RANGE
                && getSensing().hasLineOfSight(target) && !getNavigation().isDone();
    }

    /** A claw swipe: vanilla's melee hit, with its own damage type and the attack animation on clients. */
    @Override
    public boolean doHurtTarget(Entity target) {
        float damage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        DamageSource source = InfectedDamage.claw(this);
        if (level() instanceof ServerLevel server) damage = EnchantmentHelper.modifyDamage(server, getWeaponItem(), target, source, damage);
        level().broadcastEntityEvent(this, EVENT_ATTACK);
        boolean hit = target.hurt(source, damage);
        if (hit) {
            if (level() instanceof ServerLevel server) EnchantmentHelper.doPostAttackEffects(server, target, source);
            setLastHurtMob(target);
            playSound(MobsSounds.INFECTED_ATTACK.get(), 1.0F, getVoicePitch());
        }
        return hit;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_ATTACK) {
            attackAnimation.start(tickCount);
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
        playSound(MobsSounds.INFECTED_STEP.get(), 0.15F, 1.0F);
    }

    /** Lower and hoarser than a zombie. */
    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * 0.85F;
    }
}
