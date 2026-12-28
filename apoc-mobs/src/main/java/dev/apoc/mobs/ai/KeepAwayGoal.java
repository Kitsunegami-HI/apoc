package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.kind.Scream;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

/** A screamer lets nobody near: it backs off from its target, and claws only when there is nowhere to go. */
public class KeepAwayGoal extends Goal {
    private final Infected mob;
    private final double speed;
    private @Nullable Vec3 to;

    public KeepAwayGoal(Infected mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Whether {@code mob} would rather not close with its target: it has a voice, and sees them. */
    public static boolean holdsOff(Infected mob) {
        LivingEntity target = mob.getTarget();
        Scream scream = Scream.ALL.of(mob.getType());
        return scream != null && target != null && mob.getSensing().hasLineOfSight(target) && mob.distanceTo(target) < scream.keepAway() * 1.6
                && !mob.isWithinMeleeAttackRange(target);
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mob.getTarget();
        Scream scream = Scream.ALL.of(mob.getType());
        if (scream == null || target == null || mob.distanceTo(target) >= scream.keepAway()) return false;
        to = DefaultRandomPos.getPosAway(mob, 10, 5, target.position());
        return to != null && target.distanceToSqr(to) > target.distanceToSqr(mob);
    }

    @Override
    public boolean canContinueToUse() {
        return !mob.getNavigation().isDone();
    }

    @Override
    public void start() {
        if (to != null) mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
