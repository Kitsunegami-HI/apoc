package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Anchor;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.Hauler;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A hauler's: along the bed to whom he hears, or where he heard something. In reach of whom he hears he stands and swings the
 * anchor, the chain rattling, and throws it at where they will be. While it is out he stands fast; somebody it has brought to
 * him he strikes, over and over. What comes near enough without it he claws.
 */
public class HaulGoal extends Goal {
    /** How long he swings it, how long between two throws, and between two blows, in ticks. */
    public static final int SWINGS = 30;
    private static final int RESTS = 40, BLOWS = 30;
    /** How fast he walks, gets up over what stands in his way, and sinks, in blocks a tick. */
    private static final double PACE = 0.07, UP = 0.1, DOWN = 0.15;
    /** How near he goes to where he heard something, and how long he feels about there, in ticks. */
    private static final double THERE = 1.5;
    private static final int LINGERS = 40;
    /** How often the anchor rattles behind him, in ticks. */
    private static final int DRAGS = 28;

    private final Hauler mob;
    /** Whom he swings it at; where they are, as far as he hears; and how they go, a tick. */
    private @Nullable LivingEntity at;
    private Vec3 where = Vec3.ZERO, goes = Vec3.ZERO;
    private int swings, rests, claws, lingers, ticks;

    public HaulGoal(Hauler mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return mob.afloat() && mob.repelledFrom() == null && (mob.out() != null || mob.getTarget() != null || mob.lead() != null || mob.quarry() != null);
    }

    @Override
    public boolean canContinueToUse() {
        return swings > 0 && mob.mayThrow() && mob.afloat() && mob.repelledFrom() == null || canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        swings = lingers = 0;
        at = null;
    }

    @Override
    public void stop() {
        mob.setAct(0);
        swings = 0;
        if (mob.out() != null && !mob.out().comesBack()) mob.out().letGo();
    }

    @Override
    public void tick() {
        ticks++;
        if (rests > 0) rests--;
        if (claws > 0) claws--;
        if (mob.out() != null) {
            tends(mob.out());
            return;
        }
        listens();
        if (swings > 0) {
            swings();
            return;
        }
        LivingEntity target = mob.getTarget();
        if (target != null) claw(target);
        if (at != null && rests == 0 && mob.mayThrow() && willReach()) {
            swings = SWINGS;
            mob.setAct(SWINGS);
            mob.playSound(MobsSounds.CHAIN_RATTLE.get(), 2, 1);
            return;
        }
        Vec3 to = target != null ? target.position() : at != null ? at.position() : mob.lead();
        if (to != null) walks(to);
    }

    /** Keeps count of where whom he hears is, and how they go. Once they are still he knows no more than he did. */
    private void listens() {
        LivingEntity now = mob.quarry();
        if (now == null) {
            if (swings == 0) at = null;
            return;
        }
        if (swings > 0 && now != at) return;
        Vec3 there = middle(now);
        goes = now == at ? goes.lerp(there.subtract(where), 0.3) : Vec3.ZERO;
        at = now;
        where = there;
    }

    /** What he aims at: them, or the boat they are in. */
    private static Vec3 middle(LivingEntity e) {
        Entity boat = Boats.under(e);
        return boat != null ? boat.position().add(0, 0.2, 0) : e.getBoundingBox().getCenter();
    }

    /** Whether the chain reaches as far as they are now, or as they will be once he has swung it. */
    private boolean willReach() {
        return reaches(where) || reaches(where.add(goes.scale(SWINGS)));
    }

    private boolean reaches(Vec3 to) {
        Vec3 hand = mob.hand();
        return mob.chest().distanceTo(to) <= MobsConfig.chainLength()
                && mob.level().clip(new ClipContext(hand, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
    }

    private void swings() {
        mob.face(where);
        if (--swings > 0) return;
        mob.setAct(0);
        rests = RESTS;
        // Where they will be when it gets there.
        Vec3 aim = where.add(goes.scale(mob.hand().distanceTo(where) / Anchor.SPEED));
        if (reaches(aim)) mob.throwAt(aim);
    }

    /** It is out: he stands, and hauls it in, or strikes whom it has brought him. */
    private void tends(Anchor anchor) {
        // Not when it is all but in his hand: he would turn after it, and it after his hand.
        if (anchor.distanceToSqr(mob.chest()) > 4 || anchor.hooked() != null) mob.face(anchor.position());
        rests = RESTS;
        if (anchor.comesBack() != mob.act() < 0) mob.setAct(anchor.comesBack() ? -Anchor.HAULED : 0);
        if (anchor.hooked() instanceof LivingEntity one) {
            mob.setTarget(one);
            claw(one);
        }
    }

    private void claw(LivingEntity one) {
        if (claws > 0 || !mob.canStrike(one)) return;
        claws = BLOWS;
        mob.doHurtTarget(one);
    }

    private void walks(Vec3 to) {
        Vec3 way = to.subtract(mob.position()).multiply(1, 0, 1);
        if (way.lengthSqr() < THERE * THERE) {
            if (++lingers >= LINGERS && mob.getTarget() == null) {
                lingers = 0;
                mob.dropLead();
            }
            return;
        }
        lingers = 0;
        WaterMoveControl.go(mob, way.normalize().scale(PACE).add(0, mob.horizontalCollision ? UP : -DOWN, 0));
        if (ticks % DRAGS == 0 && mob.mayThrow()) mob.playSound(MobsSounds.CHAIN_RATTLE.get(), 0.5F, 0.7F);
    }
}
