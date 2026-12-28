package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/** Stands where it is while its fuse burns; one that goes off on whoever it reaches keeps after them. */
public class SwellGoal extends Goal {
    private final Infected mob;

    public SwellGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return mob.fuseBurns() && !mob.goesOffOnTouch();
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
    }
}
