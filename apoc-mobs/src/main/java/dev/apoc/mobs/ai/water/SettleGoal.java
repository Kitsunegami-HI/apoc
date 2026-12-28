package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/** In the water, after nobody: it sinks to the bed, and once all has been quiet for long enough it sleeps there again. */
public class SettleGoal extends Goal {
    private final WaterInfected mob;

    public SettleGoal(WaterInfected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return mob.afloat() && mob.getTarget() == null && mob.lead() == null;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (mob.onGround() && mob.quiet()) mob.fallDormant();
    }
}
