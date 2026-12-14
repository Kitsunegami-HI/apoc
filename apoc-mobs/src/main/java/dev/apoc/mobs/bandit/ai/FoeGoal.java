package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.npc.Awareness;
import java.util.EnumSet;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Goes for whom it knows of ({@link Awareness}): one in sight before one only remembered, the nearest first, the downed only
 * when there is no other. It keeps to them as long as it knows of them.
 */
public class FoeGoal extends Goal {
    private final Bandit bandit;
    private @Nullable LivingEntity foe;

    public FoeGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    /** The best of those it knows of now; null for none. */
    public static @Nullable LivingEntity best(Bandit bandit) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Map.Entry<LivingEntity, Awareness.Sighting> e : bandit.awareness().known().entrySet()) {
            LivingEntity who = e.getKey();
            if (!bandit.isFoe(who)) continue;
            // Up before downed, in sight before remembered, near before far.
            double score = bandit.distanceToSqr(e.getValue().at()) + (e.getValue().inSight() ? 0 : 1e6) + (Targets.downed(who) ? 1e9 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = who;
            }
        }
        return best;
    }

    @Override
    public boolean canUse() {
        foe = best(bandit);
        return foe != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = bandit.getTarget();
        return target != null && bandit.awareness().of(target) != null && bandit.isFoe(target);
    }

    @Override
    public void start() {
        bandit.setTarget(foe);
    }

    @Override
    public void tick() {
        // A better one may have come into sight.
        LivingEntity better = best(bandit);
        if (better != null && better != bandit.getTarget()) bandit.setTarget(better);
    }

    @Override
    public void stop() {
        bandit.setTarget(null);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return false;
    }
}
