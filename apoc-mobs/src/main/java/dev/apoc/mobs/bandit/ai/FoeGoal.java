package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.npc.Awareness;
import java.util.EnumSet;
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

    /** It changes whom it goes for only for one this much better (in {@link #score}): not back and forth between two alike. */
    private static final double BETTER = 0.5;

    /** The best of those it knows of now; null for none. */
    public static @Nullable LivingEntity best(Bandit bandit) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity who : bandit.awareness().known().keySet()) {
            double score = score(bandit, who);
            if (score < bestScore) {
                bestScore = score;
                best = who;
            }
        }
        return best;
    }

    /** How good a target {@code who} is, lower better: up before downed, in sight before remembered, near before far. */
    private static double score(Bandit bandit, LivingEntity who) {
        Awareness.Sighting s = bandit.awareness().of(who);
        if (s == null || !bandit.isFoe(who)) return Double.MAX_VALUE;
        return bandit.distanceToSqr(s.at()) + (s.inSight() ? 0 : 1e6) + (Targets.downed(who) ? 1e9 : 0);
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
        // A better one may have come into sight, or the one it is after gone down.
        LivingEntity better = best(bandit), now = bandit.getTarget();
        if (better != null && better != now && (now == null || score(bandit, better) < score(bandit, now) * BETTER)) bandit.setTarget(better);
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
