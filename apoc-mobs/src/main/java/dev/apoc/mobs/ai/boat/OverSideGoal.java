package dev.apoc.mobs.ai.boat;

import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * At a boat's side, or on the way over it: for that while it holds her, goes where she goes, and is moved by this alone, step by
 * step ({@link dev.apoc.lib.service.WalkableBoats#hold}). A hard blow on its way over, or the loss of an arm, and it falls.
 */
public abstract class OverSideGoal extends Goal {
    /** How high over the deck its feet come as it goes over the gunwale: on its belly, through what it lies on. */
    private static final double HIGH = 0.8;
    /** What it has to lose within a tick to lose its hold on the way over. */
    private static final float HARD = 5;
    /** How far a tick takes it as it falls back, in blocks. */
    private static final double FALLS = 0.5;
    /** How long it has at most to come to stand on deck once it let go over that, in ticks. */
    private static final int COMES_DOWN = 5;
    /** How long one that fell or let go leaves her alone, in ticks. */
    protected static final int RESTS = 60;

    protected final Infected mob;
    protected @Nullable Entity boat;
    /** It has let go, or is where it was to get. */
    protected boolean done;
    /** Game time before which it does not try again. */
    protected long next;
    /** How many ticks of the way over are behind it, from how high over the water that went, and whether that is all of it. */
    private int over, waits;
    private double from;
    private boolean across;
    private float health;
    private int arms;

    protected OverSideGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !done && boat != null && !boat.isRemoved() && boat.level() == mob.level();
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        done = across = false;
        over = waits = 0;
        health = mob.getHealth();
        arms = arms();
    }

    @Override
    public void stop() {
        mob.overSide(null);
        mob.setClimbing(false);
        boat = null;
    }

    protected int arms() {
        return (mob.limb(Limb.RIGHT_ARM).gone() ? 0 : 1) + (mob.limb(Limb.LEFT_ARM).gone() ? 0 : 1);
    }

    /** Whether it is on its way over. */
    protected boolean goingOver() {
        return over > 0;
    }

    /** Whether, since this was last asked, it was struck so that it loses its hold. */
    protected boolean struckOff() {
        float lost = health - mob.getHealth();
        boolean maimed = arms() < arms;
        health = mob.getHealth();
        arms = arms();
        return maimed || goingOver() && lost >= HARD;
    }

    /** Has it hold her for this tick, which leaves her so much of her pace. */
    protected void holds(float slowed) {
        mob.overSide(boat);
        Decks.boats().hold(boat, mob, slowed);
        mob.resetFallDistance();
    }

    /** By its own step: blocks are in its way, she is not. */
    protected void goes(Vec3 by) {
        if (mob instanceof WaterInfected of) of.swim(by);
        else mob.setDeltaMovement(by);
    }

    protected void faces(Vec3 at) {
        Vec3 way = at.subtract(mob.position());
        if (way.horizontalDistance() < 0.1) return;
        mob.setYRot((float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG));
        mob.setYBodyRot(mob.getYRot());
        mob.setYHeadRot(mob.getYRot());
    }

    /**
     * One tick of the {@code ticks} it takes over her side to {@code to}, the deck being {@code deck} high: up, then across, then
     * down. She moves, so all of it is as she has it in this tick.
     */
    protected void goesOver(Vec3 to, double deck, int ticks) {
        if (over == 0) from = mob.getY() - boat.getY();
        mob.setClimbing(true);
        goes(step(mob.position(), boat.getY() + from, to, deck, over++, ticks));
        across = over >= ticks;
    }

    /** The step over the rail, with both ends as high as they are now. The first step is number zero. */
    public static Vec3 step(Vec3 at, double start, Vec3 to, double deck, int over, int ticks) {
        double was = across((double) over / ticks), t = (double) (over + 1) / ticks;
        double top = Math.max(deck + HIGH, Math.max(start, to.y) + 0.1);
        double y = t < 0.5 ? Mth.lerp(t / 0.5, start, top) : Mth.lerp(Mth.square((t - 0.5) / 0.5), top, to.y);
        // So much of what is left of the way across as this tick is of the time that is left.
        double share = was >= 1 ? 1 : (across(t) - was) / (1 - was);
        return new Vec3((to.x - at.x) * share, y - at.y, (to.z - at.z) * share);
    }

    /** Whether it is over her side, and lets go of her: it is done once it stands on deck, which is a tick later or two. */
    protected boolean comesDown() {
        if (across) done = mob.aboard() == boat || ++waits > COMES_DOWN;
        return across;
    }

    /** Whether all of the way over is behind it. */
    protected boolean isAcross() {
        return across;
    }

    /** How much of the way across is behind it at {@code t}, from 0 to 1. */
    private static double across(double t) {
        return Mth.clamp((t - 0.4) / 0.5, 0, 1);
    }

    /** One tick of falling back: out over her side and down, till it is there. */
    protected void fallsBack() {
        mob.setClimbing(false);
        next = mob.level().getGameTime() + RESTS;
        Vec3 way = Decks.boats().side(boat, mob.position()).subtract(mob.position());
        if (way.horizontalDistance() < 0.05) done = true;
        else goes(way.length() > FALLS ? way.normalize().scale(FALLS) : way);
    }
}
