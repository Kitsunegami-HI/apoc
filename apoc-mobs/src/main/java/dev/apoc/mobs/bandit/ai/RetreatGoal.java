package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.npc.Awareness;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Falling back ({@link Brain.Intent#RETREAT}): away from whom it is after, to a place out of their sight if it finds one,
 * else just further off; as far as its tactics say ({@code retreat_to}).
 */
public class RetreatGoal extends Goal {
    /** How many places it tries; how often it looks again (ticks). */
    private static final int TRIES = 16, AGAIN = 20;

    private final Bandit bandit;
    private int again;

    public RetreatGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return bandit.brain().intent() == Brain.Intent.RETREAT && from() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        again = 0;
    }

    @Override
    public void tick() {
        if (--again > 0) return; // once a second, though there was no way or it is there: looking is not cheap
        again = adjustedTickDelay(AGAIN);
        Vec3 from = from();
        if (from == null) return;
        int reach = (int) Math.max(8, bandit.tier().fighting().retreatTo());
        Vec3 best = null;
        double bestScore = -1;
        for (int i = 0; i < TRIES; i++) {
            Vec3 at = DefaultRandomPos.getPosAway(bandit, reach, 7, from);
            if (at == null) continue;
            // Further off is better; out of their sight, much better.
            double score = at.distanceTo(from) + (hidden(at, from) ? 100 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = at;
            }
        }
        if (best != null) bandit.getNavigation().moveTo(best.x, best.y, best.z, 1.2);
    }

    /** Where whom it falls back from is, as it knows; null for no one. */
    private @Nullable Vec3 from() {
        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        return seen == null ? null : seen.at();
    }

    private boolean hidden(Vec3 at, Vec3 from) {
        return bandit.level().clip(new ClipContext(from.add(0, 1.6, 0), at.add(0, 1.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit))
                .getType() != HitResult.Type.MISS;
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }
}
