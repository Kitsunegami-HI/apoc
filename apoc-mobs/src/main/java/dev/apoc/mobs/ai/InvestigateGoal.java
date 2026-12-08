package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Goes to where it means to look: a noise it heard, or where others of its herd were heading. Only without a target;
 * done on arrival or when the lead goes stale.
 */
public class InvestigateGoal extends Goal {
    /** Close enough to have had a look. */
    static final double ARRIVED = 2.5;

    private final Infected mob;
    private final double speed;

    public InvestigateGoal(Infected mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return mob.getTarget() == null && mob.lead() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        move();
    }

    @Override
    public void tick() {
        Vec3 lead = mob.lead();
        if (lead == null) return;
        if (mob.position().distanceToSqr(lead) < ARRIVED * ARRIVED) {
            mob.dropLead();
        } else if (mob.getNavigation().isDone() && (mob.tickCount + mob.getId()) % 20 == 0) {
            move();
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    private void move() {
        Vec3 lead = mob.lead();
        if (lead != null) mob.getNavigation().moveTo(lead.x, lead.y, lead.z, speed);
    }
}
