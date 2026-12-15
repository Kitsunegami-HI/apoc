package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import dev.apoc.mobs.npc.Awareness;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Going round to the side ({@link Brain.Intent#FLANK}, its squad's lead's order): to a place {@link #ROUND} degrees about
 * whom they are after from where it is, the way away from the rest of its squad, as far from them as it is now but
 * {@link #NEAREST} to {@link #FURTHEST} blocks, looking their way. There, or on the way (with them in sight, its brain sees
 * it done), it stops.
 */
public class FlankGoal extends Goal {
    /** How far round it goes, in degrees; how near and far from them it goes, in blocks. */
    static final double ROUND = 75, NEAREST = 6, FURTHEST = 14;

    private final Bandit bandit;

    public FlankGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return bandit.brain().intent() == Brain.Intent.FLANK && target() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse() && !bandit.getNavigation().isDone();
    }

    @Override
    public void start() {
        Vec3 at = target();
        if (at == null) return;
        Vec3 goal = goal(at, Squad.middle(bandit, Squad.members(bandit)), bandit.position());
        bandit.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.1); // as near as there is a way, if not there
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Vec3 at = target();
        if (at != null) bandit.getLookControl().setLookAt(at.x, at.y + 1.5, at.z);
    }

    /** Where one at {@code me} goes round to, after someone at {@code at}, with the rest of its squad about {@code mates}. */
    public static Vec3 goal(Vec3 at, Vec3 mates, Vec3 me) {
        Vec3 fromThem = flat(mates.subtract(at)), fromMe = flat(me.subtract(at));
        if (fromMe.lengthSqr() < 1e-6) fromMe = fromThem.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : fromThem;
        double r = Math.max(NEAREST, Math.min(FURTHEST, fromMe.length()));
        Vec3 left = turn(fromMe.normalize(), ROUND), right = turn(fromMe.normalize(), -ROUND);
        Vec3 way = left.dot(fromThem) <= right.dot(fromThem) ? left : right;
        return at.add(way.scale(r));
    }

    private @Nullable Vec3 target() {
        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        return seen == null ? null : seen.at();
    }

    private static Vec3 flat(Vec3 v) {
        return new Vec3(v.x, 0, v.z);
    }

    private static Vec3 turn(Vec3 v, double degrees) {
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        return new Vec3(v.x * c - v.z * s, 0, v.x * s + v.z * c);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
        bandit.flanked();
    }
}
