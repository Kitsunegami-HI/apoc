package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * With nothing to do, out of where it keeps to (after a fight took it off, or a search), it goes back: as the design doc
 * has it, having lost whom it was after, it looks for them a while and then goes home.
 */
public class HomeGoal extends Goal {
    /** It looks for a way back this often (ticks). */
    private static final int REPATH = 40;

    private final Bandit bandit;
    private int repath;

    public HomeGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return bandit.brain().intent() == Brain.Intent.IDLE && bandit.hasRestriction() && !bandit.isWithinRestriction();
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void tick() {
        // Every so often, and no oftener: with no way there (off a tower it climbed a ladder to), it would look each tick.
        if (--repath > 0) return;
        repath = adjustedTickDelay(REPATH);
        BlockPos home = bandit.getRestrictCenter();
        bandit.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.9);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }
}
