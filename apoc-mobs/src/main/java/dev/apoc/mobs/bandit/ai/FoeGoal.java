package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;

/**
 * Goes for the nearest foe in sight ({@link Bandit#isFoe}), the downed only when there is no other; and for a while after
 * it is out of sight. One its mates have called it to it goes for likewise.
 */
public class FoeGoal extends TargetGoal {
    /** How long one out of sight is still gone after (ticks). */
    private static final int MEMORY = 160;
    /** How far above and below it looks, in blocks: they hold towers. */
    private static final double HEIGHT = 24;

    private final Bandit bandit;
    private @Nullable LivingEntity foe;

    public FoeGoal(Bandit bandit) {
        super(bandit, true);
        this.bandit = bandit;
        setUnseenMemoryTicks(MEMORY);
        setFlags(EnumSet.of(Flag.TARGET));
    }

    public static @Nullable LivingEntity best(Bandit bandit) {
        return Targets.best(bandit, HEIGHT, e -> bandit.isFoe(e) && bandit.getSensing().hasLineOfSight(e));
    }

    @Override
    public boolean canUse() {
        foe = bandit.getTarget();
        if (foe != null) return true;
        if (bandit.getRandom().nextInt(reducedTickDelay(10)) != 0) return false;
        foe = best(bandit);
        return foe != null;
    }

    @Override
    protected double getFollowDistance() {
        return Targets.range(bandit, bandit.getTarget());
    }

    @Override
    public void start() {
        bandit.setTarget(foe);
        super.start();
    }
}
