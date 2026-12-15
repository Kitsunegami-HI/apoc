package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Taking cover ({@link dev.apoc.mobs.bandit.Brain.Intent#COVER}: reloading, or suppressed): out of its target's sight, to the nearest place it finds behind something, or else just away. */
public class CoverGoal extends Goal {
    /** How many places it tries (how far it goes is its tactics' {@code cover_radius}). */
    private static final int TRIES = 24;
    /** How much of it must be hidden, from the feet. */
    private static final double TALL = 1.5;

    private final Bandit bandit;
    private @Nullable Path way;
    /** Whether it has looked for a way out this time. */
    private boolean looked;

    public CoverGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = bandit.getTarget();
        if (!wants()) looked = false;
        if (target == null || !wants() || looked || hidden(bandit.position(), target)) return false;
        looked = true;
        way = wayOut(target);
        return way != null;
    }

    @Override
    public boolean canContinueToUse() {
        return wants() && !bandit.getNavigation().isDone();
    }

    private boolean wants() {
        return bandit.brain().intent() == dev.apoc.mobs.bandit.Brain.Intent.COVER;
    }

    @Override
    public void start() {
        bandit.getNavigation().moveTo(way, 1.2);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }

    private @Nullable Path wayOut(LivingEntity target) {
        Path nearest = null;
        for (int i = 0; i < TRIES; i++) {
            Vec3 at = DefaultRandomPos.getPos(bandit, (int) bandit.tier().fighting().coverRadius(), 3);
            if (at == null || !hidden(at, target)) continue;
            Path path = bandit.getNavigation().createPath(at.x, at.y, at.z, 0);
            if (path != null && path.canReach() && (nearest == null || path.getNodeCount() < nearest.getNodeCount())) nearest = path;
        }
        if (nearest != null) return nearest;
        Vec3 away = DefaultRandomPos.getPosAway(bandit, (int) bandit.tier().fighting().coverRadius(), 3, target.position());
        return away == null ? null : bandit.getNavigation().createPath(away.x, away.y, away.z, 0);
    }

    /** Whether one standing at {@code feet} is out of {@code from}'s sight. */
    private static boolean hidden(Vec3 feet, LivingEntity from) {
        return from.level().clip(new ClipContext(from.getEyePosition(), feet.add(0, TALL, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from))
                .getType() != HitResult.Type.MISS;
    }
}
