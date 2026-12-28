package dev.apoc.ark.gametest;

import dev.apoc.lib.service.WalkableBoats;
import java.util.EnumSet;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;

/**
 * One of the game's zombies at a boat, steered by nothing but what the library has of her ({@link WalkableBoats}): as whoever
 * writes a monster that holds her, climbs aboard and walks about there would do it. What it does each tick is all here.
 */
public final class Boarder extends Goal {
    /** How near it has to be to take hold of her, and how far along her side it gets in a tick, in blocks. */
    private static final double REACH = 2, SHUFFLES = 0.12;
    /** Ticks to climb over her side, and to pound on a door before that gives. */
    public static final int CLIMBS = 30;
    static final int POUNDS = 30;
    /** How high over the deck its feet come as it climbs over the gunwale: on its belly, through what it lies on. */
    private static final double OVER = 0.8;

    private final Mob mob;
    /** Whether it holds on to her while it is in the water, what that leaves her of her pace, and whether it goes on from there up on deck. */
    boolean holds = true, climbs;
    float slowed = 0.6f;
    /** Where it wants to go once it is aboard; nowhere without it. */
    @Nullable Supplier<Vec3> to;
    /** How far over her side it has got, in ticks, from how high under the deck; how often it has pounded on the door before it, and how many it has forced. */
    int over;
    private double from;
    /** Where on that way it stays, for a picture. */
    int stops = CLIMBS;
    private int pounds;
    int forced;
    /** Whether it was before a shut door, in this tick. */
    boolean shut;

    Boarder(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        mob.goalSelector.addGoal(0, this);
    }

    /** Puts one into the world at {@code at}, to hold on to her there, or, with {@code stops}, to climb so far over her side, and then to walk to {@code to}. */
    public static void puts(ServerLevel level, Vec3 at, int stops, @Nullable Supplier<Vec3> to) {
        Husk husk = EntityType.HUSK.create(level);
        husk.goalSelector.removeAllGoals(g -> true);
        husk.targetSelector.removeAllGoals(g -> true);
        husk.setPersistenceRequired();
        husk.moveTo(at.x, at.y, at.z, 0, 0);
        Boarder it = new Boarder(husk);
        it.climbs = stops > 0;
        it.stops = stops;
        it.slowed = 1;
        it.to = to;
        level.addFreshEntity(husk);
    }

    Mob mob() {
        return mob;
    }

    @Override
    public boolean canUse() {
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        WalkableBoats boats = WalkableBoats.get();
        Entity on = boats.under(mob).orElse(null);
        if (on != null) {
            over = 0;
            walk(boats, on);
            return;
        }
        // In the water it takes hold of her; on a quay beside her only to step over. In the air it may be over her deck, and is aboard once it is down.
        boolean takes = holds && (over > 0 || mob.isInWater() || climbs && mob.onGround());
        Entity boat = takes ? boats.near((ServerLevel) mob.level(), mob.position(), REACH).orElse(null) : null;
        // Over the side it lets go, and stands on deck.
        if (boat == null || over >= CLIMBS) {
            over = 0;
            return;
        }
        boats.hold(boat, mob, over == 0 ? slowed : 1);
        Vec3 side = boats.side(boat, mob.position()), deck = climbs ? boats.deck(boat, mob).orElse(null) : null, target = side;
        if (deck != null) {
            Vec3 along = mob.isInWater() ? boats.side(boat, deck).subtract(side).multiply(1, 0, 1) : Vec3.ZERO;
            if (over == 0 && along.length() > 0.3) target = boats.side(boat, side.add(along.normalize().scale(SHUFFLES)));
            else target = climb(deck);
        }
        // Moved by its own step: blocks are in its way, she is not.
        mob.setDeltaMovement(target.subtract(mob.position()));
        // Its face to her side.
        Vec3 in = (deck == null ? boat.position() : deck).subtract(mob.position());
        if (in.horizontalDistance() > 0.1) mob.setYRot((float) (Mth.atan2(-in.x, in.z) * Mth.RAD_TO_DEG));
        mob.yBodyRot = mob.yHeadRot = mob.getYRot();
    }

    /** Up first, then in over the gunwale, then down to {@code deck}: as she has that in this tick, so it is asked for anew in each. */
    private Vec3 climb(Vec3 deck) {
        if (over == 0) from = mob.getY() - deck.y;
        double was = in((double) over / CLIMBS);
        over = Math.min(over + 1, stops);
        double t = (double) over / CLIMBS, in = in(t);
        double high = t < 0.5 ? Mth.lerp(t / 0.5, from, OVER) : OVER * (1 - Mth.square((t - 0.5) / 0.5));
        Vec3 at = mob.position();
        // So much of what is left of the way as this tick is of the time that is left.
        double share = was >= 1 ? 1 : (in - was) / (1 - was);
        return new Vec3(Mth.lerp(share, at.x, deck.x), deck.y + high, Mth.lerp(share, at.z, deck.z));
    }

    /** How much of the way in over her side is behind it at {@code t}, from 0 to 1. */
    private static double in(double t) {
        return Mth.clamp((t - 0.4) / 0.5, 0, 1);
    }

    private void walk(WalkableBoats boats, Entity boat) {
        shut = false;
        if (to == null) return;
        Vec3 there = to.get();
        WalkableBoats.Way way = mob.position().distanceTo(there) < 0.3 ? null : boats.way(mob, there).orElse(null);
        if (way == null) return;
        shut = way.shut();
        if (!shut) mob.getMoveControl().setWantedPosition(way.next().x, way.next().y, way.next().z, 1);
        else if (++pounds >= POUNDS && boats.force(boat, mob)) forced++;
        if (!shut || pounds >= POUNDS) pounds = 0;
        mob.getLookControl().setLookAt(way.next().x, way.next().y + 1.6, way.next().z);
    }
}
