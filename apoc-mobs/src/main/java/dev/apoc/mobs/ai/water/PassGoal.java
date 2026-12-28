package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.Craft;
import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Round what it heard, or whom it felt, a way off; and every few seconds in at whoever is there, from behind if it can: a
 * line of bubbles runs out at them, a second later it comes along that, claws them once in passing, and is off to the other
 * side. Whoever is in the water, or in a boat on it, near where the noise was, is who it goes for: it hears no better who
 * made it. When it has heard and touched nothing for a while it gives up.
 */
public class PassGoal extends Goal {
    /** How far off it goes round, in blocks: at {@link #RING} if there is water, else as it can. Further than {@link #FAR} it is still on its way. */
    private static final double RING = 9.5, FAR = 12;
    /** Its pace as it goes there and round, and as it comes in, in blocks a tick; and as it gathers itself for that. */
    private static final double ROUND = 0.2, IN = 0.35, GATHERS = 0.08;
    /** How sharply it turns, in degrees a tick: round, and coming in. Whoever gets out of its way at the last moment it misses. */
    private static final float TURNS = 12, TURNS_IN = 2;
    /** From one time to the next: so long at least, and so much longer at most; how much longer yet it waits to get behind them; and how long the bubbles run before it, all in ticks. */
    private static final int EVERY = 60, MORE = 40, WAITS = 80, NOTICE = 20;
    /** How near to where the noise was somebody has to be, in blocks; and from how far off, at most, it comes in. */
    private static final double THERE = 5, COMES_FROM = 16;
    /** How far past them it aims, to one side; how far its claws reach from its box, across and up; and how far off it is before it goes round again. In blocks. */
    private static final double BESIDE = 0.5, REACH = 0.4, REACH_UP = 0.8, AWAY = 8;
    /** The longest it comes in, and is off, for, in ticks; how long without getting nearer before it looks for another way there; and how long that may take it. */
    private static final int LONGEST = 60, STUCK = 60, WAY = 400;
    /** How far under the water's top it keeps its feet: all of it is covered. */
    private static final double COVERED = 0.85;

    private enum Doing { ROUND, GATHERS, COMES, LEAVES }

    private final Finned mob;
    private Doing doing = Doing.ROUND;
    /** Round what, and the top of the water there. */
    private Vec3 middle = Vec3.ZERO;
    private double top;
    /** Which way round, 1 or -1. */
    private int sense = 1;
    /** For how long it has been at what it does; how long until it comes in again, below zero for how long that has been due. */
    private int ticks, due;
    private boolean there, struck;
    /** It has asked the game for a way there; it is on that; and there is none. */
    private boolean asked, goes, lost;
    /** How near it has got on its way there, and when. */
    private double nearest;
    private int since;
    private @Nullable LivingEntity prey;

    public PassGoal(Finned mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private @Nullable Vec3 heard() {
        LivingEntity target = mob.getTarget();
        return target != null ? target.position() : mob.lead();
    }

    @Override
    public boolean canUse() {
        return mob.afloat() && mob.repelledFrom() == null && heard() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return mob.afloat() && mob.repelledFrom() == null && !lost && (!there || !mob.quiet() || doing != Doing.ROUND);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        there = asked = goes = lost = false;
        nearest = Double.MAX_VALUE;
        since = 0;
        due = EVERY / 2;
        about(heard());
        sense = side(mob.getViewVector(1), mob.position().subtract(middle)) > 0 ? -1 : 1;
        turnsTo(Doing.ROUND);
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        turnsTo(Doing.ROUND);
        mob.dropLead();
    }

    /** From now on {@code where} is what it goes round. */
    private void about(Vec3 where) {
        middle = where;
        BlockPos.MutableBlockPos at = BlockPos.containing(where).mutable();
        if (wet(at)) {
            for (int i = 0; i < 16 && wet(at.above()); i++) at.move(0, 1, 0);
            top = at.getY() + mob.level().getFluidState(at).getHeight(mob.level(), at);
        } else {
            Vec3 water = RiseGoal.opening(mob.level(), at);
            top = water == null ? mob.getY() + COVERED : water.y + WaterInfected.UP_TO;
        }
    }

    private boolean wet(BlockPos at) {
        return mob.level().getFluidState(at).is(FluidTags.WATER);
    }

    private void turnsTo(Doing next) {
        doing = next;
        ticks = 0;
        if (next == Doing.ROUND) prey = null;
        mob.setAfter(prey);
        mob.setAct(next == Doing.GATHERS ? NOTICE : next == Doing.COMES ? -LONGEST : 0);
    }

    @Override
    public void tick() {
        ticks++;
        Vec3 now = heard();
        if (now != null && now.distanceToSqr(middle) > 1) about(now);
        switch (doing) {
            case ROUND -> round();
            case GATHERS -> {
                if (!within(prey)) {
                    turnsTo(Doing.LEAVES);
                    return;
                }
                mob.glide(wayTo(prey), GATHERS, TURNS);
                if (ticks >= NOTICE) turnsTo(Doing.COMES);
            }
            case COMES -> comes();
            case LEAVES -> {
                mob.glide(mob.getViewVector(1).multiply(1, 0, 1).add(0, level(top - COVERED) * 0.3, 0), IN, TURNS_IN);
                if (ticks < LONGEST && !shut(mob.getViewVector(1)) && mob.position().subtract(middle).horizontalDistance() < AWAY) return;
                due = EVERY + mob.getRandom().nextInt(MORE + 1);
                // The shorter way round to their back.
                LivingEntity whom = prey;
                if (whom != null) sense = side(look(whom), mob.position().subtract(whom.position())) > 0 ? 1 : -1;
                turnsTo(Doing.ROUND);
            }
        }
    }

    // --- round

    private void round() {
        Vec3 out = mob.position().subtract(middle);
        double across = out.horizontalDistance();
        double deep = Math.min(middle.y + 0.3, top - COVERED);
        if (across > FAR && !there) {
            if (across < nearest - 1) {
                nearest = across;
                since = ticks;
            }
            if (!mob.getNavigation().isDone()) {
                lost = ticks - since > WAY;
                goes = true;
                return;
            }
            if (goes) since = ticks;
            goes = false;
            if (ticks - since > STUCK) {
                // No further on: the game is asked for a way, once; else it lets it be.
                lost = asked || !waysRound();
                asked = true;
                since = ticks;
                return;
            }
            Vec3 way = out.multiply(-1, 0, -1).add(0, Mth.clamp(deep - mob.getY(), -across, across), 0).normalize();
            // Up over what stands in its way, as far as there is water.
            if (!shut(way)) mob.glide(way, ROUND, TURNS);
            else if (mob.getY() < deep) mob.glide(way.multiply(0.3, 0, 0.3).add(0, 1, 0), ROUND, TURNS);
            else mob.swim(Vec3.ZERO);
            return;
        }
        if (!there) {
            there = true;
            mob.stir();
        }
        Vec3 from = across < 0.1 ? new Vec3(1, 0, 0) : out.multiply(1, 0, 1).normalize();
        Vec3 way = along(from, across);
        if (shut(way)) {
            sense = -sense;
            way = along(from, across);
            // Neither way round: nearer, or it stays where it is.
            if (shut(way)) way = from.scale(across > 3 ? -1 : 1);
            if (shut(way)) {
                mob.swim(new Vec3(0, level(deep) * ROUND, 0));
                return;
            }
        }
        mob.glide(way.add(0, level(deep), 0), ROUND, TURNS);
        if (--due > 0 || due % 5 != 0) return;
        LivingEntity whom = whom();
        if (whom == null || due > -WAITS && !behind(whom)) return;
        prey = whom;
        struck = false;
        turnsTo(Doing.GATHERS);
        mob.level().playSound(null, mob.getX(), mob.getEyeY(), mob.getZ(), MobsSounds.WATER_RISE.get(), SoundSource.HOSTILE, 1.5F, 1.4F + mob.getRandom().nextFloat() * 0.2F);
    }

    /** Whether the game knows a way that gets it nearer; then it goes that. */
    private boolean waysRound() {
        BlockPos to = BlockPos.containing(middle.x, top - COVERED, middle.z);
        Path path = mob.getNavigation().createPath(to, (int) RING);
        return path != null && path.getEndNode() != null && Math.sqrt(path.getEndNode().distanceToSqr(to)) < nearest - 1 && mob.getNavigation().moveTo(path, 1);
    }

    /** On along the ring, and in or out to it. */
    private Vec3 along(Vec3 from, double across) {
        return new Vec3(-from.z * sense, 0, from.x * sense).add(from.scale(Mth.clamp((RING - across) / 3, -1, 1)));
    }

    /** How much up or down there is in its way, to be {@code deep}. */
    private double level(double deep) {
        return Mth.clamp((deep - mob.getY()) / 3, -0.6, 0.6);
    }

    /** Whether there is no water a little way on, or something stands in it. */
    private boolean shut(Vec3 way) {
        Vec3 on = mob.getEyePosition().add(way.multiply(1, 0, 1).normalize().scale(1.6));
        BlockPos at = BlockPos.containing(on);
        return !wet(at) || !mob.level().getBlockState(at).getCollisionShape(mob.level(), at).isEmpty();
    }

    /** On which side of {@code ahead} {@code way} points: above zero to the right. */
    private static double side(Vec3 ahead, Vec3 way) {
        return ahead.x * way.z - ahead.z * way.x;
    }

    private static Vec3 look(LivingEntity whom) {
        return Vec3.directionFromRotation(0, whom.getYHeadRot());
    }

    private boolean behind(LivingEntity whom) {
        return look(whom).dot(mob.position().subtract(whom.position()).multiply(1, 0, 1).normalize()) < -0.3;
    }

    // --- in

    /** Whoever is nearest to it of those near where the noise was, with nothing between; null for nobody. */
    private @Nullable LivingEntity whom() {
        return Targets.touched(mob, COMES_FROM, e -> within(e) && e.position().distanceToSqr(middle) < THERE * THERE && clear(e));
    }

    /** Whether {@code e} is somebody it can get at: in the water, or in a boat on it. */
    private boolean within(@Nullable LivingEntity e) {
        return e != null && Targets.fair(mob, e) && (e.isInWater() || Craft.under(e) != null) && mob.distanceToSqr(e) < 4 * COMES_FROM * COMES_FROM;
    }

    private boolean clear(LivingEntity e) {
        Vec3 to = new Vec3(e.getX(), Math.min(e.getY(0.5), top - COVERED + 0.3), e.getZ());
        return mob.level().clip(new ClipContext(mob.getEyePosition(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
    }

    /** The way to {@code e}, a little to the one side of them, and never out of the water. */
    private Vec3 wayTo(LivingEntity e) {
        Vec3 to = new Vec3(e.getX(), Math.min(e.getY(0.3), top - COVERED), e.getZ()).subtract(mob.position());
        Vec3 aside = to.multiply(1, 0, 1).normalize().yRot(Mth.HALF_PI).scale(BESIDE);
        return to.add(aside);
    }

    private void comes() {
        LivingEntity whom = prey;
        if (ticks >= LONGEST || !within(whom)) {
            turnsTo(Doing.LEAVES);
            return;
        }
        Vec3 way = wayTo(whom);
        if (!struck && mob.getBoundingBox().inflate(REACH, REACH_UP, REACH).intersects(whom.getBoundingBox()) && mob.getSensing().hasLineOfSight(whom)) {
            struck = true;
            mob.doHurtTarget(whom);
            // It has felt them: that is where it goes round from now on.
            mob.heard(whom.position());
            about(whom.position());
        }
        mob.glide(way, IN, TURNS_IN);
        // Past them, or it has missed.
        if (struck || mob.getViewVector(1).dot(way) < 0) turnsTo(Doing.LEAVES);
        else if (mob.horizontalCollision && shut(mob.getViewVector(1))) turnsTo(Doing.LEAVES);
    }
}
