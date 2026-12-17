package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.npc.Awareness;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

/**
 * Out of sight of whom it is after, goes to where it last saw or heard them, and looks about there while it remembers
 * them; with no one to go after, goes to look at a noise it heard. Not while reloading or suppressed.
 */
public class SearchGoal extends Goal {
    /** Within this of the place, in blocks, it is there; it then looks about this far around. */
    private static final double THERE = 2, AROUND = 6;

    private final Bandit bandit;
    private @Nullable Vec3 place;

    public SearchGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Where it would go to look now; null for nowhere. */
    private @Nullable Vec3 where() {
        if (bandit.brain().intent() != dev.apoc.mobs.bandit.Brain.Intent.SEARCH) return null;
        LivingEntity target = bandit.getTarget();
        if (target != null) {
            Awareness.Sighting s = bandit.awareness().of(target);
            return s == null || s.inSight() ? null : s.at();
        }
        Awareness.Clue clue = bandit.awareness().clue();
        return clue == null ? null : clue.at();
    }

    @Override
    public boolean canUse() {
        place = where();
        return place != null;
    }

    @Override
    public boolean canContinueToUse() {
        Vec3 now = where();
        if (now == null) return false;
        place = now;
        return true;
    }

    @Override
    public void start() {
        go();
    }

    @Override
    public void tick() {
        if (bandit.getNavigation().isDone()) {
            if (bandit.position().closerThan(place, THERE)) {
                if (bandit.getTarget() == null) bandit.awareness().forgetClue();
                else {
                    Vec3 about = DefaultRandomPos.getPosTowards(bandit, (int) AROUND, 3, place, Math.PI);
                    if (about != null) bandit.getNavigation().moveTo(about.x, about.y, about.z, 0.9);
                }
            } else {
                go();
            }
        }
        bandit.getLookControl().setLookAt(place.x, place.y + 1.5, place.z);
    }

    private void go() {
        bandit.getNavigation().moveTo(place.x, place.y, place.z, bandit.brain().charging() ? bandit.tier().fighting().rushSpeed() : 1);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }
}
