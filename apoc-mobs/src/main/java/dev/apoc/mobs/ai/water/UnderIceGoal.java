package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Of a strain at home under ice ({@link dev.apoc.mobs.kind.Strain#underIce}): it follows the steps of whoever walks or runs
 * over it, close under the ice, and where that is thin it breaks it before their feet, from below, and strikes. The ice
 * cracks first, stage by stage, as it does under one's weight. Who stands still, or creeps, it does not hear.
 */
public class UnderIceGoal extends Goal {
    /** Ice that breaks under one's weight: apoc-facility's. */
    public static final TagKey<Block> THIN = TagKey.create(Registries.BLOCK, ApocMobs.id("thin_ice"));
    /** How far aside it hears them once it is awake, and how far under them, in blocks. */
    private static final double ASIDE = 14, UNDER = 32;
    /** Its pace under the ice, in blocks a tick: quicker than one walks; who runs from it gets away. */
    private static final double PACE = 0.3;
    /** How long it stays under where it last heard a step, in ticks. */
    private static final int LINGERS = 60;
    /** From the first crack to the hole, in ticks; one more stage every so many. */
    private static final int BREAKS = 12, STAGE = 4;
    /** So near to where their next steps take them it breaks the ice, across; and so near to it they have to be yet for the blow. In blocks. */
    private static final double NEAR = 1.3, REACH = 1.6;

    private final WaterInfected mob;
    private @Nullable LivingEntity walker;
    /** Where it goes: under the ice where they will be. And when it last heard them. */
    private Vec3 step = Vec3.ZERO;
    private int heard, ticks, breaks;
    /** The ice it is breaking, the middle of it. */
    private @Nullable BlockPos hole;

    public UnderIceGoal(WaterInfected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** Whether {@code e} walks or runs over ice. */
    public static boolean treadsIce(LivingEntity e) {
        return e.onGround() && WaterInfected.treads(e) && ice(e) != null;
    }

    /** The ice {@code e} is on, under what snow lies on it; null if it is on something else. */
    private static @Nullable BlockPos ice(LivingEntity e) {
        BlockPos on = e.getOnPos();
        if (e.level().getBlockState(on).is(Blocks.SNOW)) on = on.below();
        BlockState state = e.level().getBlockState(on);
        return state.is(THIN) || state.is(BlockTags.ICE) ? on : null;
    }

    @Override
    public boolean canUse() {
        if (!mob.underIce() || !mob.afloat() || mob.repelledFrom() != null || (mob.tickCount + mob.getId()) % 5 != 0) return false;
        // One in the water already is nearer.
        if (mob.getTarget() != null && mob.getTarget().isInWater()) return false;
        walker = listen();
        return walker != null;
    }

    /** The nearest to it, across, whose steps it hears. */
    private @Nullable LivingEntity listen() {
        AABB over = new AABB(mob.position(), mob.position()).inflate(ASIDE, 0, ASIDE).expandTowards(0, UNDER, 0);
        LivingEntity best = null;
        double nearest = Double.MAX_VALUE;
        for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, over, e -> Targets.fair(mob, e) && treadsIce(e))) {
            double d = e.position().subtract(mob.position()).horizontalDistanceSqr();
            if (d < nearest) {
                nearest = d;
                best = e;
            }
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        if (hole != null) return mob.afloat();
        return mob.afloat() && mob.repelledFrom() == null && ticks - heard < LINGERS && walker != null && walker.isAlive() && !walker.isInWater();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        ticks = heard = 0;
        hole = null;
        hear(walker);
    }

    @Override
    public void stop() {
        mob.setRising(false);
        mob.dropLead();
        hole = null;
        walker = null;
    }

    /** Where {@code e} will be when the ice is through, if they go on. */
    private void hear(LivingEntity e) {
        heard = ticks;
        step = e.position().add(WaterInfected.goes(e).multiply(1, 0, 1).scale(BREAKS));
        mob.stir();
    }

    @Override
    public void tick() {
        ticks++;
        if (hole != null) {
            crack();
            return;
        }
        if (ticks % 20 == 0) {
            LivingEntity nearer = listen();
            if (nearer != null) walker = nearer;
        }
        if (treadsIce(walker)) hear(walker);
        Vec3 way = new Vec3(step.x, under(step), step.z).subtract(mob.position());
        double pace = PACE * mob.pace();
        boolean close = way.horizontalDistance() < NEAR && Math.abs(way.y) < 0.6;
        mob.setRising(way.horizontalDistance() < 4 && way.y > 1);
        Vec3 by = way.lengthSqr() < pace * pace ? way : way.normalize().scale(pace);
        // Down under what hangs from the ice.
        if (mob.horizontalCollision && !close) by = new Vec3(by.x, -pace, by.z);
        WaterMoveControl.go(mob, by);
        if (!close || heard != ticks) return;
        BlockPos at = BlockPos.containing(step.x, step.y - 0.1, step.z);
        if (!mob.level().getBlockState(at).is(THIN)) return;
        hole = at;
        breaks = 0;
        mob.setRising(true);
        mob.level().playSound(null, at, MobsSounds.WATER_RISE.get(), SoundSource.HOSTILE, 1.5F, 0.7F);
    }

    /** The highest its feet get under the ice at {@code at}. */
    private double under(Vec3 at) {
        BlockPos.MutableBlockPos ice = BlockPos.containing(at.x, at.y - 0.1, at.z).mutable();
        for (int i = 0; i < 6 && !open(ice); i++) ice.move(0, -1, 0);
        return ice.getY() + 1 - mob.getBbHeight() - 0.05;
    }

    private boolean open(BlockPos at) {
        BlockState state = mob.level().getBlockState(at);
        return state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(mob.level(), at).isEmpty();
    }

    /** The ice gives stage by stage, in its own way; then there is a hole three blocks across, and whoever is over it is struck and falls in. */
    private void crack() {
        breaks++;
        Vec3 way = new Vec3(hole.getX() + 0.5, under(hole.getCenter()), hole.getZ() + 0.5).subtract(mob.position());
        mob.swim(way.lengthSqr() > 0.01 ? way.normalize().scale(Math.min(0.1, way.length())) : Vec3.ZERO);
        if (breaks % STAGE != 0 || !(mob.level() instanceof ServerLevel level)) return;
        boolean through = breaks >= BREAKS;
        for (BlockPos at : BlockPos.betweenClosed(hole.offset(-1, 0, -1), hole.offset(1, 0, 1))) {
            BlockState state = level.getBlockState(at);
            if (!state.is(THIN)) continue;
            if (through) level.destroyBlock(at, false, mob);
            else state.tick(level, at.immutable(), mob.getRandom());
        }
        if (!through) return;
        LivingEntity whom = walker;
        if (whom != null && Targets.fair(mob, whom) && whom.position().subtract(hole.getCenter()).horizontalDistance() < REACH && Math.abs(whom.getY() - hole.getY()) < 2) mob.doHurtTarget(whom);
        hole = null;
        heard = ticks - LINGERS;
    }
}
