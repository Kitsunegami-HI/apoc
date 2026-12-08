package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;

/** Picks a target by {@link Targets#best}, about twice a second; the downed only when there is no one else. */
public class HuntGoal extends TargetGoal {
    private final Infected infected;
    private @Nullable LivingEntity candidate;

    public HuntGoal(Infected mob) {
        super(mob, false);
        this.infected = mob;
        // TargetGoal sets no flags itself (vanilla's subclasses do); without this nothing could hold it off.
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (infected.getRandom().nextInt(reducedTickDelay(10)) != 0) return false;
        candidate = Targets.best(infected);
        return candidate != null;
    }

    @Override
    public void start() {
        infected.setTarget(candidate);
        super.start();
    }
}
