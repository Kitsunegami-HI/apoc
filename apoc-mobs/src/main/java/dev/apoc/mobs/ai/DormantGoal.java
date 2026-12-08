package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Holds still while dormant: at the top of both selectors and holding every flag, so no other goal (or target goal) is
 * even asked whether it could run. Waking is the entity's own business ({@link Infected#wake}).
 */
public class DormantGoal extends Goal {
    private final Infected mob;

    public DormantGoal(Infected mob, boolean targeting) {
        this.mob = mob;
        setFlags(targeting ? EnumSet.of(Flag.TARGET) : EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return mob.isDormant();
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        mob.setTarget(null);
    }

    @Override
    public boolean isInterruptable() {
        return false;
    }
}
