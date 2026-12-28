package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Up a ladder, or vines, to someone above whom it has no other way to: it looks for the nearest within a few steps, walks to
 * its foot, climbs, and steps off at the top. One that swims takes hold of it where it comes to it.
 */
public class ClimbGoal extends Goal {
    /** How far it looks for one, in blocks, and how high above it whoever it is after must be. */
    private static final int ACROSS = 8;
    private static final double HIGHER = 1.5;
    /** Found none, or done, it looks again after this long; and it gives one up after {@link #LONGEST}. In ticks. */
    private static final int AGAIN = 60, LONGEST = 300;
    /** How fast it goes up, in blocks a tick. */
    private static final double RISE = 0.14;
    /** One that swims and comes to what the ladder hangs on from behind goes round it: so far to one side, in blocks, and for so long, in ticks. */
    private static final double ROUND = 1.5;
    private static final int ROUNDS = 15;

    private final Infected mob;
    private @Nullable BlockPos foot;
    /** The height of its top, and which way to step off there. */
    private int top;
    private Vec3 off = Vec3.ZERO;
    private int ticks, round;
    private long next;

    public ClimbGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        long now = mob.level().getGameTime();
        if ((mob.tickCount + mob.getId()) % 10 != 0 || now < next || !(mob.level() instanceof ServerLevel level)) return false;
        // One of the water looks once it has come up, not on its way.
        if (mob instanceof WaterInfected && mob.isEyeInFluid(FluidTags.WATER)) return false;
        Vec3 to = Climbing.towards(mob);
        if (to == null || to.y - mob.getY() < HIGHER || Climbing.hasWay(mob) || !Climbing.mayLook(level)) return false;
        next = now + AGAIN;
        return find(level, to);
    }

    @Override
    public boolean canContinueToUse() {
        return foot != null && ticks < LONGEST && (mob.getTarget() != null || Climbing.towards(mob) != null) && !(mob.onGround() && mob.getY() > top - 0.6);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = round = 0;
        mob.getNavigation().moveTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, 1);
    }

    @Override
    public void tick() {
        if (foot == null) return;
        ticks++;
        double dx = foot.getX() + 0.5 - mob.getX(), dz = foot.getZ() + 0.5 - mob.getZ();
        boolean on = Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5 && mob.getY() >= foot.getY() - 1.1;
        if (!on && mob.getY() < top - 0.3) {
            mob.setClimbing(false);
            if (mob.horizontalCollision && mob instanceof WaterInfected of && of.afloat()) round = ROUNDS;
            if (round > 0) {
                round--;
                Vec3 beside = new Vec3(-off.z, 0, off.x).scale(mob.getId() % 2 == 0 ? ROUND : -ROUND);
                mob.getMoveControl().setWantedPosition(foot.getX() + 0.5 + beside.x, foot.getY(), foot.getZ() + 0.5 + beside.z, 1);
                return;
            }
            // The last step: a path ends in the block before it.
            if (mob.getNavigation().isDone()) mob.getMoveControl().setWantedPosition(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, 1);
            return;
        }
        mob.getNavigation().stop();
        mob.setClimbing(true);
        mob.resetFallDistance();
        mob.setYBodyRot((float) (Mth.atan2(off.z, off.x) * Mth.RAD_TO_DEG) - 90);
        if (mob.getY() < top) mob.setDeltaMovement(dx * 0.2, RISE, dz * 0.2);
        else mob.setDeltaMovement(off.x * 0.22, Math.min(0, mob.getDeltaMovement().y), off.z * 0.22);
    }

    @Override
    public void stop() {
        mob.setClimbing(false);
        foot = null;
        next = mob.level().getGameTime() + AGAIN / 3;
    }

    /** The nearest way up to about where {@code to} is that it can walk to the foot of. */
    private boolean find(ServerLevel level, Vec3 to) {
        BlockPos here = mob.blockPosition();
        boolean swims = mob instanceof WaterInfected of && of.afloat();
        List<BlockPos> feet = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-ACROSS, -1, -ACROSS), here.offset(ACROSS, 1, ACROSS))) {
            if (level.getBlockState(pos).is(BlockTags.CLIMBABLE) && (!level.getBlockState(pos.below()).is(BlockTags.CLIMBABLE) || swims && pos.getY() == here.getY())) feet.add(pos.immutable());
        }
        feet.sort(Comparator.comparingDouble(pos -> pos.distSqr(here)));
        for (BlockPos pos : feet.subList(0, Math.min(3, feet.size()))) {
            BlockPos end = pos;
            while (level.getBlockState(end.above()).is(BlockTags.CLIMBABLE)) end = end.above();
            if (end.getY() + 1 - mob.getY() < HIGHER) continue;
            BlockPos ground = level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty() ? pos.below() : pos;
            Direction way = stepOff(level, end, to);
            if (way == null) continue;
            Path path = swims ? null : mob.getNavigation().createPath(ground, 1);
            if (!swims && (path == null || !path.canReach())) continue;
            foot = pos;
            top = end.getY() + 1;
            off = Vec3.atLowerCornerOf(way.getNormal());
            return true;
        }
        return false;
    }

    /** Which way from the top there is somewhere to stand: behind a ladder, else nearest to {@code to}; null for none. */
    private static @Nullable Direction stepOff(ServerLevel level, BlockPos end, Vec3 to) {
        if (!free(level, end.above())) return null;
        BlockState state = level.getBlockState(end);
        Direction behind = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite() : null;
        return Direction.Plane.HORIZONTAL.stream()
                .filter(d -> !free(level, end.relative(d)) && free(level, end.above().relative(d)) && free(level, end.above(2).relative(d)))
                .min(Comparator.comparingDouble(d -> d == behind ? -1 : end.relative(d).distToCenterSqr(to)))
                .orElse(null);
    }

    private static boolean free(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
}
