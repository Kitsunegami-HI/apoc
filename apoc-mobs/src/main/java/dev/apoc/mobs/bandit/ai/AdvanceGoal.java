package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/** Goes to where its target is in sight, and near enough to shoot at. */
public class AdvanceGoal extends Goal {
    /** It looks for a way there this often (ticks). */
    private static final int REPATH = 10;

    private final Bandit bandit;
    private int repath;

    public AdvanceGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = bandit.getTarget();
        return target != null && target.isAlive() && bandit.hands().armed() && !bandit.hands().reloading()
                && !(bandit.closerThan(target, bandit.tier().range() * 0.8) && bandit.getSensing().hasLineOfSight(target));
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void tick() {
        if (--repath > 0) return;
        repath = adjustedTickDelay(REPATH);
        bandit.getNavigation().moveTo(bandit.getTarget(), 1);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }
}
