package dev.apoc.mobs.entity;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Hit;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.kind.Blast;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The floater (design doc, mobs: those of the water). It hangs at the top, face down, only its back out of the water: from afar
 * an empty life jacket. It drifts, and slowly to where it is loud. Whoever comes up against it, or whatever boat, sets it off
 * ({@link Blast}), and so does any blow but one to its core; with that gone it only sinks. On land it lies where it was left,
 * and goes off under whoever steps on it.
 */
public class Floater extends WaterLurker {
    /** How far under the top its feet are, and how high over them its neck lies, in blocks: half its jacket is out of the water. */
    public static final double UNDER = 0.36;
    private static final double LIES = 0.4;
    /** How far down its face looks: straight down on land; in the water its head hangs. */
    private static final float ON_LAND = 90, HANGING = 138;
    /** How fast it drifts with nowhere to go, in blocks a tick, and how near it goes to where it heard something. */
    private static final double DRIFTS = 0.1 / 20, NEAR = 1.5;
    /** For how long a dead one goes down before it crumbles, in ticks. */
    public static final int SINKS = 14;
    /** So near something is up against it, in blocks. */
    private static final double TOUCHES = 0.15;

    /** Where it drifts, a tick. */
    private Vec3 drift = Vec3.ZERO;
    /** Whether the blow that strikes it now strikes its core. */
    private boolean inTheCore;

    public Floater(EntityType<? extends Infected> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // It does nothing but drift.
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);
    }

    @Override
    protected void customServerAiStep() {
        // Nothing of what the others do: it neither herds nor hunts, nor sleeps.
        if (fuseBurns()) return;
        int turn = tickCount + getId();
        if (turn % 2 == 0 && touched()) {
            light();
            return;
        }
        if (turn % 20 != 0 || !isInWater()) return;
        Vec3 to = lead();
        Vec3 way = to == null ? Vec3.ZERO : to.subtract(position()).multiply(1, 0, 1);
        if (to != null && way.lengthSqr() < NEAR * NEAR) dropLead();
        drift = lead() == null ? adrift(DRIFTS, 1) : way.normalize().scale(MobsConfig.floaterDrift() / 20);
    }

    /** Whether somebody, or a boat, is up against it. */
    private boolean touched() {
        Vec3 back = position().add(HitLocator.alongBody(yBodyRot, new Vec3(0, 0.45, -0.45)));
        AABB body = getBoundingBox().minmax(AABB.ofSize(back, 0.7, 0.5, 0.7)).inflate(TOUCHES);
        return !level().getEntities(this, body, e -> Boats.is(e) || e instanceof LivingEntity one && Targets.fair(this, one)).isEmpty()
                || level() instanceof ServerLevel server && Boats.near(server, position(), TOUCHES + 0.4) != null;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        inTheCore = false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && amount > 0 && !inTheCore && !level().isClientSide() && isAlive()) light();
        return hurt;
    }

    @Override
    public void anatomyChanged(Anatomy anatomy, AnatomyState state, @Nullable Hit hit) {
        if (hit != null && hit.where() == Hit.Where.CORE) inTheCore = true;
        super.anatomyChanged(anatomy, state, hit);
    }

    /** It hangs at the top, dead too, as long as it is about to go off; else a dead one goes down. */
    @Override
    public void travel(Vec3 input) {
        if (isEffectiveAi() && isInWater() && (isAlive() || fuseBurns())) swim((fuseBurns() ? Vec3.ZERO : drift).add(0, upTo(UNDER), 0));
        super.travel(input);
    }

    @Override
    public boolean afloat() {
        return isInWater();
    }

    /** Put down by nature it is at the top at once; it never sleeps. */
    @Override
    public void fallDormant(BlockGetter blocks) {
        surface(blocks, UNDER);
    }

    // --- how it lies

    @Override
    public boolean isLying() {
        return true;
    }

    /** Dead it lies as it did: the game would stand it up. */
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return super.getDefaultDimensions(Pose.SWIMMING);
    }

    @Override
    public double lies() {
        return LIES;
    }

    @Override
    public float nod() {
        return isInWater() ? HANGING : ON_LAND;
    }

    /** In the water its arms and legs hang down. */
    @Override
    Vec3 lays(LyingPart.Piece piece) {
        if (piece.limb() == null) return new Vec3(0, 0.2, piece.ahead());
        if (!isInWater()) return super.lays(piece);
        if (piece.limb().isArm()) return new Vec3(piece.right(), -0.25, -0.1);
        return piece.ahead() > -1 ? new Vec3(piece.right(), 0.03, -0.9) : new Vec3(piece.right(), -0.2, -1.1);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity other) {}

    // --- sounds

    /** Rubber filling, not a hiss. */
    @Override
    protected SoundEvent fuseSound() {
        return MobsSounds.JACKET_FILLS.get();
    }

    /** Nothing gives it away. */
    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return null;
    }
}
