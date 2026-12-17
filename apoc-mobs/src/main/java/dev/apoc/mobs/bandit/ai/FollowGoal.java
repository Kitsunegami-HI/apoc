package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * One of a crew, not its lead, with nothing to do, keeps after the lead ({@link PatrolGoal}): no further behind it than its
 * crew says ({@code follow}), and no nearer than that says either; behind it as it goes.
 */
public class FollowGoal extends Goal {
    /** How often it looks for the way on (ticks). */
    private static final int REPATH = 20;

    private final Bandit bandit;
    private Bandit lead;
    private int repath;

    public FollowGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (bandit.brain().intent() != Brain.Intent.IDLE) return false;
        Bandit lead = Squad.crewLead(bandit);
        if (lead == null || lead == bandit) return false;
        this.lead = lead;
        return bandit.distanceTo(lead) > follow().max();
    }

    @Override
    public boolean canContinueToUse() {
        return bandit.brain().intent() == Brain.Intent.IDLE && lead.isAlive() && Squad.crewLead(bandit) == lead && bandit.distanceTo(lead) > follow().min();
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void tick() {
        bandit.getLookControl().setLookAt(lead, 10, 10);
        if (--repath > 0) return;
        repath = adjustedTickDelay(REPATH);
        // Behind it, the way it is going: as far back as the middle of how far it keeps.
        Marksmanship.Range follow = follow();
        Vec3 going = lead.getDeltaMovement().multiply(1, 0, 1);
        Vec3 back = going.lengthSqr() > 1e-4 ? going.normalize().scale(-(follow.min() + follow.max()) / 2.0) : Vec3.ZERO;
        Vec3 to = lead.position().add(back);
        bandit.getNavigation().moveTo(to.x, to.y, to.z, bandit.distanceTo(lead) > follow.max() * 2 ? 1.1 : 0.9);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }

    private Marksmanship.Range follow() {
        return bandit.tier().crew().map(c -> c.follow()).orElse(new Marksmanship.Range(4, 8));
    }
}
