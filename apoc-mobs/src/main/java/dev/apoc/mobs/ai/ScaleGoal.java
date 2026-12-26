package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Over a wall, on each other's backs (design doc, mobs: storming, the human ladder). Those a wall stops crowd against it at one
 * spot; whoever comes there first stands, the next climbs on that one's shoulders, the next on both, until one reaches the
 * top and is over. One alone gets nowhere, and those left at the foot stay there.
 *
 * <p>Nobody plans it: each only asks who of those crowding there is lower than it, or was there first, and goes up as far as
 * that one's shoulders. When one falls or is shot, those on it come down.
 */
public class ScaleGoal extends Goal {
    /** How far off it joins others at a wall, how near one must be to stand on them, and how high their shoulders are. In blocks. */
    private static final double JOINS = 4, UNDER = 0.95, SHOULDERS = 1.45;
    /** How far to one side or the other of the first some stand, in blocks. */
    private static final double ASIDE = 0.35;
    /** How fast it goes up, in blocks a tick, and how high the last heave onto the top is. */
    private static final double RISE = 0.13, HEAVE = 1.2;
    /** It gives a wall up after this long, and tries again after {@link #REST}. In ticks. */
    private static final int LONGEST = 400, REST = 40;

    private final Infected mob;
    private Direction way = Direction.NORTH;
    private int ticks, heaving;
    private long next;

    public ScaleGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if ((mob.tickCount + mob.getId()) % 5 != 0 || mob.level().getGameTime() < next) return false;
        LivingEntity target = Climbing.after(mob);
        if (target == null || Climbing.hasWay(mob)) return false;
        way = towards(target);
        // At a wall it cannot jump, or by others that are at one.
        return wall(0) && wall(1) || leader() != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (ticks >= LONGEST || Climbing.after(mob) == null) return false;
        return !mob.onGround() || wall(0) && wall(1) || leader() != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        heaving = 0;
        mob.getNavigation().stop();
        mob.setScaling(true);
    }

    @Override
    public void tick() {
        LivingEntity target = mob.getTarget();
        if (target == null) return;
        ticks++;
        if (mob.onGround()) way = towards(target);
        mob.setYBodyRot(way.toYRot());
        Vec3 on = Vec3.atLowerCornerOf(way.getNormal());
        Vec3 pressed = mob.getDeltaMovement();
        if (heaving > 0 || !wall(0)) {
            // Its feet are at the top, or about to be: over.
            if (heaving > 0) heaving--;
            mob.setClimbing(!mob.onGround());
            mob.setDeltaMovement(on.x * 0.2, pressed.y, on.z * 0.2);
            mob.resetFallDistance();
            return;
        }
        // To the one who was here first, and against the wall with them; a little to one side, or they would stand like a post.
        Infected leader = leader();
        Direction.Axis across = way.getClockWise().getAxis();
        double side = (Math.floorMod(mob.getId(), 3) - 1) * ASIDE;
        Vec3 along = leader == null ? Vec3.ZERO : leader.position().subtract(mob.position())
                .multiply(across == Direction.Axis.X ? 1 : 0, 0, across == Direction.Axis.Z ? 1 : 0).add(across == Direction.Axis.X ? side : 0, 0, across == Direction.Axis.Z ? side : 0);
        double step = Math.min(0.12, along.length());
        Vec3 aside = along.lengthSqr() < 1e-4 ? Vec3.ZERO : along.normalize().scale(step);
        Infected under = under();
        double up = pressed.y;
        if (under != null) {
            double shoulders = under.getY() + SHOULDERS;
            if (mob.getY() < shoulders - 0.05) up = RISE;
            else if (topWithin(HEAVE)) {
                up = 0.47;
                heaving = 14;
            } else up = 0;
            mob.resetFallDistance();
        }
        mob.setClimbing(under != null);
        mob.setDeltaMovement(on.x * 0.1 + aside.x, up, on.z * 0.1 + aside.z);
    }

    @Override
    public void stop() {
        mob.setScaling(false);
        mob.setClimbing(false);
        next = mob.level().getGameTime() + REST;
    }

    private Direction towards(LivingEntity target) {
        return Direction.getNearest(target.getX() - mob.getX(), 0, target.getZ() - mob.getZ());
    }

    /** Whether there is a wall before it, {@code up} blocks over its feet. */
    private boolean wall(int up) {
        BlockPos before = BlockPos.containing(mob.getX(), mob.getY() + 0.01, mob.getZ()).relative(way).above(up);
        return !mob.level().getBlockState(before).getCollisionShape(mob.level(), before).isEmpty();
    }

    /** Whether the wall ends no more than {@code most} over its feet, with room to stand on it. */
    private boolean topWithin(double most) {
        BlockPos at = BlockPos.containing(mob.getX(), mob.getY() + most, mob.getZ()).relative(way);
        return mob.level().getBlockState(at).getCollisionShape(mob.level(), at).isEmpty()
                && mob.level().getBlockState(at.above()).getCollisionShape(mob.level(), at.above()).isEmpty();
    }

    private List<Infected> others(double within) {
        return mob.level().getEntitiesOfClass(Infected.class, mob.getBoundingBox().inflate(within, 8, within), o -> o != mob && o.isAlive() && o.scaling());
    }

    /** Of those scaling the same wall about it, the one who was there before all others; null if that is itself. */
    private @Nullable Infected leader() {
        Infected first = null;
        for (Infected o : others(JOINS)) {
            if (o.getId() < mob.getId() && (first == null || o.getId() < first.getId())) first = o;
        }
        return first;
    }

    /** The highest it can stand on: beside it, lower than it is, or as low and there before it. */
    private @Nullable Infected under() {
        Infected best = null;
        for (Infected o : others(UNDER)) {
            double higher = mob.getY() - o.getY();
            if (o.position().subtract(mob.position()).horizontalDistance() > UNDER || higher < -0.2 || higher <= 0.2 && o.getId() > mob.getId() || higher > SHOULDERS + 0.3) continue;
            if (best == null || o.getY() > best.getY()) best = o;
        }
        return best;
    }
}
