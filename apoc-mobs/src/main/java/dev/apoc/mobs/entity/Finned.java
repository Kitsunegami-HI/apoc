package dev.apoc.mobs.entity;

import dev.apoc.mobs.ai.BreachGoal;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.ai.InvestigateGoal;
import dev.apoc.mobs.ai.boat.BoardGoal;
import dev.apoc.mobs.ai.boat.StepOverGoal;
import dev.apoc.mobs.ai.water.GripGoal;
import dev.apoc.mobs.ai.water.PassGoal;
import dev.apoc.mobs.ai.water.RiseGoal;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The finned (design doc, mobs): the runner of the water, the only one of it that does not stand on the bed. It lies flat
 * in the water, always, and swims ({@link #glide}); asleep it hangs just over the bed. What it does to whoever it hears is
 * {@link PassGoal}'s; it takes hold of nobody. Out of the water it crawls, back into it.
 *
 * <p>Its box is a crawler's, round the neck, and so are the pieces of its body ({@link LyingPart}); going up or down it
 * leans about the neck by its pitch, drawn and struck alike ({@link #bodyPitch}).
 */
public class Finned extends WaterInfected {
    /** How far over the bed it hangs, in blocks. */
    private static final double HANGS = 0.4;
    /** Flat as it is, it swims in water no deeper than this over it. */
    private static final double DEEP = 0.5;
    /** The steepest it swims, in degrees; and how it holds its head asleep: its core shows from over it. */
    private static final float STEEP = 50, HEAD_UP = -30;

    /** The id of whom it is about to come at, or comes at, and one more; 0 for nobody. */
    private static final EntityDataAccessor<Integer> DATA_AFTER = SynchedEntityData.defineId(Finned.class, EntityDataSerializers.INT);

    /** Whether it hangs over the bed, as far down as it goes; and whether it has been swimming this tick. */
    private boolean hangs, glides;

    public Finned(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        // The game would have it look straight ahead again each tick.
        lookControl = new LookControl(this) {
            @Override
            protected boolean resetXRotOnTick() {
                return !isInWater();
            }
        };
    }

    @Override
    protected PathNavigation waysInWater(Level level) {
        return new AmphibiousPathNavigation(this, level) {
            @Override
            public boolean canCutCorner(PathType type) {
                // Half round a corner it would press against that for good.
                return false;
            }
        };
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_AFTER, 0);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // It holds nobody and no boat, comes up under nobody, and on land goes nowhere but back.
        goalSelector.removeAllGoals(g -> g instanceof GripGoal || g instanceof BoardGoal || g instanceof StepOverGoal || g instanceof RiseGoal || g instanceof BreachGoal || g instanceof GeneratorGoal || g instanceof InvestigateGoal);
        goalSelector.addGoal(2, new PassGoal(this));
    }

    // --- flat

    @Override
    public boolean isLying() {
        return true;
    }

    /** It crawls whether it has its legs or not: one gone costs it nothing. */
    @Override
    public boolean isCrawling() {
        return false;
    }

    @Override
    public float bodyPitch() {
        return isInWater() && !isDormant() ? getXRot() : 0;
    }

    @Override
    public boolean afloat() {
        return getFluidHeight(FluidTags.WATER) > DEEP;
    }

    @Override
    public boolean doneAshore() {
        return true;
    }

    @Override
    protected double sinks(double before) {
        hangs = !level().noCollision(this, getBoundingBox().expandTowards(0, -HANGS, 0));
        return hangs ? 0 : super.sinks(before);
    }

    @Override
    public boolean atRest() {
        return hangs;
    }

    @Override
    protected double overBed() {
        return HANGS;
    }

    @Override
    protected void setDormancy(byte dormancy) {
        super.setDormancy(dormancy);
        if (dormancy == STANDING) setXRot(HEAD_UP);
    }

    // --- swimming

    /**
     * Swims this tick, {@code pace} blocks far, the way it faces, which it turns towards {@code way} by no more than
     * {@code turn} degrees: it does not stop to turn.
     */
    public void glide(Vec3 way, double pace, float turn) {
        // A blow has just thrown it back.
        if (hurtTime > 5) return;
        float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90, pitch = (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
        setYRot(Mth.approachDegrees(getYRot(), yaw, turn));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        setXRot(Mth.approachDegrees(getXRot(), Mth.clamp(pitch, -STEEP, STEEP), turn / 2));
        swim(calculateViewVector(getXRot(), getYRot()).scale(pace * pace()));
        glides = true;
    }

    /** Whom it is about to come at, or comes at; null for nobody. Either side knows. */
    public @Nullable Entity after() {
        int id = entityData.get(DATA_AFTER);
        return id == 0 ? null : level().getEntity(id - 1);
    }

    public void setAfter(@Nullable LivingEntity e) {
        entityData.set(DATA_AFTER, e == null ? 0 : e.getId() + 1);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (act() != 0) showWay();
        } else if (!isDormant()) {
            if (!glides && isInWater()) setXRot(Mth.approachDegrees(getXRot(), 0, 3));
            glides = false;
        }
    }

    /** Clients: a line of bubbles runs out from it to whom it is about to come at, for as long as it winds up to it; then it comes along that, bubbles before it. */
    private void showWay() {
        Entity after = after();
        if (after == null) return;
        Vec3 from = getEyePosition(), way = after.getBoundingBox().getCenter().subtract(from);
        if (way.y > 0) way = new Vec3(way.x, Math.min(way.y, 0.3), way.z);
        double upTo = act() > 0 ? actProgress(0) : 0.35;
        for (int i = 0; i < 7; i++) {
            // Most of them where the line has got to.
            double at = i < 4 ? upTo - random.nextDouble() * 0.06 : random.nextDouble() * upTo;
            Vec3 there = from.add(way.scale(Math.max(at, 0)));
            bubble(there.x + random.triangle(0, 0.25), there.y + random.triangle(0, 0.2), there.z + random.triangle(0, 0.25));
        }
    }

    /** One bubble there, and where the water's top is near over it, what one sees of that from over it. */
    private void bubble(double x, double y, double z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        if (!level().getFluidState(at).is(FluidTags.WATER)) return;
        level().addParticle(ParticleTypes.BUBBLE, x, y, z, 0, 0.05, 0);
        for (int up = 0; up < 3; up++) {
            if (level().getFluidState(at.move(0, 1, 0)).is(FluidTags.WATER)) continue;
            at.move(0, -1, 0);
            double top = at.getY() + level().getFluidState(at).getHeight(level(), at) + 0.05;
            level().addParticle(random.nextBoolean() ? ParticleTypes.BUBBLE_POP : ParticleTypes.SPLASH, x, top, z, 0, 0.05, 0);
            return;
        }
    }

    // --- passing by

    /** On its way past somebody it neither shoves them nor is shoved off it. */
    @Override
    public boolean isPushable() {
        return entityData.get(DATA_AFTER) == 0 && super.isPushable();
    }

    @Override
    protected void doPush(Entity other) {
        if (entityData.get(DATA_AFTER) == 0) super.doPush(other);
    }

    /** It is longer than its box, by far. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(2, 1, 2);
    }
}
