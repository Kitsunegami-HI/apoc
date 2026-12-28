package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Through the water to where it heard something, or to whom it feels: along the bed until it is under it, then straight up.
 * Bubbles come up there a second before it does, and are heard. If what it is after is over the water it pulls itself up onto
 * whatever is no higher than its hands reach; where there is a ladder, {@link dev.apoc.mobs.ai.ClimbGoal} has it.
 *
 * <p>In open water the straight way is the way, and costs nothing. Only where it comes to a stop is the game asked for another.
 */
public class RiseGoal extends Goal {
    /** So near below it, across, it goes up; and from so far aside it goes down again to come from below. In blocks. */
    private static final double UNDER = 1.2, ASIDE = 6;
    /** So far from the middle of whom it cannot take hold of it keeps, to a side of its own: many come at one. In blocks. */
    private static final double APART = 1.1;
    /** With less than this between them, up and down, it goes straight for it. */
    private static final double LEVEL = 2.5;
    /** How long before it comes up it is to be seen and heard at the top, in ticks. */
    private static final int NOTICE = 20;
    /** From what lies over the water to where it can come up beside it, across; and how far down the water may be. In blocks. */
    private static final int BESIDE = 6, DOWN = 16;
    /** How high over its feet it can pull itself up, in blocks, and how fast it does, in blocks a tick. */
    private static final double REACHES = 2.6, HAUL = 0.2;
    /** It is asked this often whether it gets any further, in ticks, and gives up when it did not so many times. */
    private static final int ASKED = 20, STOPS = 3;
    /** How long it feels about where it heard something, in ticks. */
    private static final int LINGERS = 30;
    /** How far ahead it reckons where a boat that sails will be, in ticks, and in what steps. */
    private static final int AHEAD = 100, STEP = 2;
    /** The columns round one, the nearest first. */
    private static final List<BlockPos> ROUND = new ArrayList<>();

    static {
        for (int x = -BESIDE; x <= BESIDE; x++) for (int z = -BESIDE; z <= BESIDE; z++) ROUND.add(new BlockPos(x, 0, z));
        ROUND.sort(Comparator.comparingInt(p -> p.getX() * p.getX() + p.getZ() * p.getZ()));
    }

    private final WaterInfected mob;
    /** What it is after, and where it comes up for it: its feet. */
    private Vec3 after = Vec3.ZERO, up = Vec3.ZERO;
    private int ticks, waits, stops, lingers, claws;
    /** The top it pulls itself up onto, while it does, and for how long yet. */
    private double edge;
    private int hauls;
    /** How far it had to go when it was last asked. */
    private double left;
    private boolean told;
    /** The boat it was after a tick ago, if it was one that is walked about on, where she was, and how far she got since. */
    private @Nullable Entity boat;
    private Vec3 was = Vec3.ZERO, sails = Vec3.ZERO;

    public RiseGoal(WaterInfected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    private @Nullable Vec3 after() {
        LivingEntity target = mob.getTarget();
        return target != null ? target.position() : mob.lead();
    }

    @Override
    public boolean canUse() {
        return mob.afloat() && mob.repelledFrom() == null && after() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return (mob.afloat() || hauls > 0) && mob.repelledFrom() == null && after() != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = stops = lingers = hauls = claws = 0;
        left = Double.MAX_VALUE;
        boat = null;
        if (!aimsAtBoat(after())) aim(after());
    }

    @Override
    public void stop() {
        mob.setRising(false);
        mob.setClimbing(false);
        mob.getNavigation().stop();
        hauls = 0;
        rest();
    }

    /** No further up: with the way it has on it would shoot out of the water. */
    private void rest() {
        mob.swim(mob.getDeltaMovement().multiply(1, 0, 1));
    }

    /** Works out where to come up for {@code to}. */
    private void aim(Vec3 to) {
        after = to;
        lingers = 0;
        BlockPos at = BlockPos.containing(to);
        up = mob.level().getFluidState(at).is(FluidTags.WATER) ? new Vec3(to.x, Math.min(to.y - 0.5, highest(at)), to.z) : opening(mob.level(), at);
        // Too far from any water: out at the brink of what that is on, or where the ground comes up.
        BlockPos brink = up == null ? OpenWater.brink(mob.level(), to, mob.position()) : null;
        if (up == null) up = brink == null ? to : new Vec3(brink.getX() + 0.5, highest(brink), brink.getZ() + 0.5);
    }

    /**
     * To somebody or something aboard a boat it comes up at her side, where it takes hold of her ({@link
     * dev.apoc.mobs.ai.boat.BoardGoal}). If she sails it goes to meet her; one that is not before her does not get there.
     */
    private boolean aimsAtBoat(Vec3 to) {
        Entity on = Decks.after(mob);
        sails = on == null || on != boat ? Vec3.ZERO : on.position().subtract(was).multiply(1, 0, 1);
        boat = on;
        if (on == null) return false;
        after = to;
        was = on.position();
        Vec3 side = Boats.walkable().side(on, mob.position());
        up = side;
        double rising = Math.max(0, side.y - mob.getY()) / speed();
        for (int in = 0; sails() && in <= AHEAD; in += STEP) {
            Vec3 then = side.add(sails.scale(in));
            if (then.subtract(mob.position()).horizontalDistance() > pace() * (in - rising)) continue;
            up = then;
            break;
        }
        return true;
    }

    private boolean sails() {
        return sails.horizontalDistance() > 0.02;
    }

    /** The highest its feet get in the water there is over {@code at}. */
    private double highest(BlockPos at) {
        BlockPos.MutableBlockPos top = top(at);
        return top.getY() + mob.level().getFluidState(top).getHeight(mob.level(), top) - WaterInfected.UP_TO;
    }

    /** The top block of the water over {@code at}, or as far up as it looks. */
    private BlockPos.MutableBlockPos top(BlockPos at) {
        BlockPos.MutableBlockPos top = at.mutable();
        for (int i = 0; i < DOWN && mob.level().getFluidState(top.above()).is(FluidTags.WATER); i++) top.move(0, 1, 0);
        return top;
    }

    /** Where the water nearest to {@code to} is open to the air, a little below its top; null if there is none beside it. */
    static @Nullable Vec3 opening(Level level, BlockPos to) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (BlockPos off : ROUND) {
            for (int down = -1; down <= DOWN; down++) {
                at.setWithOffset(to, off.getX(), -down, off.getZ());
                BlockState there = level.getBlockState(at);
                if (there.getFluidState().is(FluidTags.WATER)) {
                    return new Vec3(at.getX() + 0.5, at.getY() + there.getFluidState().getHeight(level, at) - WaterInfected.UP_TO, at.getZ() + 0.5);
                }
                if (!there.getCollisionShape(level, at).isEmpty()) break;
            }
        }
        return null;
    }

    @Override
    public void tick() {
        Vec3 now = after();
        if (now == null) return;
        ticks++;
        boolean aboard = boat != null;
        if (!aimsAtBoat(now) && (aboard || now.distanceToSqr(after) > 1 && (mob.getTarget() != null || ticks % 5 == 0))) aim(now);
        LivingEntity target = mob.getTarget();
        if (claws > 0) claws--;
        if (target != null && claws == 0 && mob.canStrike(target)) {
            // One too many to hold on, or with no arm to: it strikes whom it swims beside.
            claws = GripGoal.CLAWS;
            mob.doHurtTarget(target);
        }
        if (hauls > 0) {
            haul();
            return;
        }
        if (waits > 0) {
            waits--;
            mob.swim(Vec3.ZERO);
            tell();
            return;
        }
        if (ticks % ASKED == 0 && !getsOn()) return;
        if (!mob.getNavigation().isDone()) return;
        Vec3 way = up.subtract(mob.position());
        double across = way.horizontalDistance();
        if (mob.rising()) {
            rise(way, across);
        } else if (across < UNDER && way.y > 1) {
            mob.setRising(true);
            told = false;
            // She does not wait for it.
            waits = sails() ? 0 : Math.max(0, NOTICE - ticksToTop());
        } else if (across < UNDER && way.y > -1) {
            arrived();
        } else if (way.y > LEVEL && !mob.horizontalCollision) {
            // Along the bed, close to the ground.
            go(way.multiply(1, 0, 1).normalize().scale(pace()).add(0, -0.08, 0));
        } else if (mob.horizontalCollision && !haulsUp(way)) {
            // Up over what stands in its way, as far as there is water.
            go(way.multiply(1, 0, 1).normalize().scale(pace()).add(0, mob.isEyeInFluid(FluidTags.WATER) ? pace() : 0, 0));
        } else if (hauls == 0) {
            go(way.lengthSqr() < 0.04 ? way : way.normalize().scale(pace()));
        }
    }

    /** How long it takes, at its pace, till its head is out where it comes up, in ticks. */
    private int ticksToTop() {
        return Math.max(0, (int) ((up.y - mob.getY() - (mob.getBbHeight() - WaterInfected.UP_TO)) / speed()));
    }

    private double speed() {
        return MobsConfig.riseSpeed() / 20 * mob.pace();
    }

    private double pace() {
        return WaterMoveControl.PACE * mob.pace();
    }

    private void go(Vec3 by) {
        WaterMoveControl.go(mob, by);
    }

    private void rise(Vec3 way, double across) {
        tell();
        if (across > ASIDE || way.y < 0.15) {
            mob.setRising(false);
            rest();
            return;
        }
        if (mob.getFluidHeight(FluidTags.WATER) < WaterInfected.UP_TO) {
            // What it is after is over the water, and here is the top of that.
            up = new Vec3(up.x, mob.getY(), up.z);
            rest();
            return;
        }
        Vec3 aside = way.multiply(0.2, 0, 0.2);
        if (aside.length() > 0.12) aside = aside.normalize().scale(0.12);
        go(aside.add(0, Math.min(speed(), way.y), 0));
    }

    /** At the top, over where it will come up, once, a second before. */
    private void tell() {
        if (told || !mob.rising() || waits + ticksToTop() > NOTICE + 2) return;
        told = true;
        mob.level().playSound(null, up.x, top(BlockPos.containing(up)).getY() + 1, up.z, MobsSounds.WATER_RISE.get(), SoundSource.HOSTILE, 1.5F, 0.9F + mob.getRandom().nextFloat() * 0.2F);
    }

    /** It is where it heard it. If that is over the water, beside it, it tries to get out; else it feels about, and gives it up. */
    private void arrived() {
        Vec3 on = after.subtract(mob.position()).multiply(1, 0, 1);
        if (after.y > up.y + 1 && on.length() > 0.8) {
            if (mob.horizontalCollision && haulsUp(on)) return;
            go(on.normalize().scale(pace() / 2).add(0, Math.clamp(up.y - mob.getY(), -0.1, 0.1), 0));
        } else if (mob.getTarget() != null) {
            double side = mob.getId() * 2.4;
            Vec3 way = on.add(Math.cos(side) * APART, 0, Math.sin(side) * APART);
            go(way.scale(Math.min(1, pace() / 2 / Math.max(way.length(), 0.01))).add(0, Math.clamp(up.y - mob.getY(), -0.1, 0.1), 0));
            mob.face(mob.getTarget());
        } else {
            go(new Vec3(0, Math.clamp(up.y - mob.getY(), -0.1, 0.1), 0));
        }
        if (++lingers >= LINGERS && mob.getTarget() == null) mob.dropLead();
    }

    /** Whether what it swims against, going {@code on}, ends no higher than it reaches, with room to stand on it: then it pulls itself up. */
    private boolean haulsUp(Vec3 on) {
        if (mob.isEyeInFluid(FluidTags.WATER) || mob.isArmless()) return false;
        Vec3 before = mob.position().add(on.multiply(1, 0, 1).normalize().scale(0.8));
        BlockPos.MutableBlockPos at = BlockPos.containing(before).mutable();
        for (int y = (int) Math.floor(mob.getY() + REACHES); y >= Math.floor(mob.getY()); y--) {
            VoxelShape shape = mob.level().getBlockState(at.setY(y)).getCollisionShape(mob.level(), at);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(Direction.Axis.Y);
            if (top > mob.getY() + REACHES) return false;
            AABB there = mob.getBoundingBox().move(before.x - mob.getX(), top + 0.01 - mob.getY(), before.z - mob.getZ());
            if (!mob.level().noCollision(mob, there)) return false;
            edge = top;
            hauls = 40;
            mob.setClimbing(true);
            return true;
        }
        return false;
    }

    private void haul() {
        hauls--;
        Vec3 on = after.subtract(mob.position()).multiply(1, 0, 1).normalize();
        boolean over = mob.getY() >= edge;
        if (over && mob.onGround()) hauls = 0;
        mob.swim(over ? on.scale(0.15).add(0, -0.05, 0) : on.scale(0.05).add(0, Math.min(HAUL, edge + 0.02 - mob.getY()), 0));
        mob.resetFallDistance();
        if (hauls == 0) mob.setClimbing(false);
    }

    /**
     * Whether it gets any nearer. If it does not, the game is asked for a way, once; and if that does not help either, it gives
     * up what it was after.
     */
    private boolean getsOn() {
        double now = up.distanceTo(mob.position());
        boolean on = now < left - 0.5 || now < UNDER;
        left = now;
        if (on) {
            stops = 0;
            return true;
        }
        if (++stops >= STOPS) {
            mob.dropLead();
            mob.setTarget(null);
            return false;
        }
        mob.setRising(false);
        Path path = mob.getNavigation().createPath(BlockPos.containing(up), 1);
        if (path != null && path.getEndNode() != null && Math.sqrt(path.getEndNode().distanceToSqr(BlockPos.containing(up))) < now - 1) mob.getNavigation().moveTo(path, 1);
        return true;
    }
}
