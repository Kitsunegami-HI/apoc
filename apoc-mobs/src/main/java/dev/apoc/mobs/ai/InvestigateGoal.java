package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Goes to where it means to look: a noise it heard, or where others of its herd were heading. Only without a target;
 * done on arrival, when the lead goes stale, or when it keeps stopping short of it.
 */
public class InvestigateGoal extends Goal {
    /** Close enough to have had a look. */
    static final double ARRIVED = 2.5;
    /** The same on a boat, where one is soon as near as that to all there is: behind a shut door, too. */
    private static final double ARRIVED_ABOARD = 0.8;
    /** How often it sets out again after stopping short before it gives the lead up. */
    static final int MAX_STALLS = 3;

    private final Infected mob;
    private final double speed;
    /** Times it stood still short of the lead and set out again. */
    private int stalls;
    private boolean behindLeader;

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
        stalls = 0;
        behindLeader = mob.behindLeader();
        move();
    }

    @Override
    public void tick() {
        Vec3 lead = mob.lead();
        if (lead == null) return;
        if (mob.position().distanceTo(lead) < (mob.aboard() == null ? ARRIVED : ARRIVED_ABOARD)) {
            mob.dropLead();
        } else if (behindLeader != mob.behindLeader()) {
            // Change course as soon as the horde closes in or loses its leader.
            mob.getNavigation().stop();
            start();
        } else if (mob.getNavigation().isDone() && (mob.tickCount + mob.getId()) % 20 == 0) {
            // Stopped short (no way there: a roof, a wall): try again a few times, then give it up.
            if (++stalls > MAX_STALLS) mob.dropLead();
            else move();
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
