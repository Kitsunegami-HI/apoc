package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.player.Player;

/**
 * Picks a target by {@link Targets#best}, about twice a second; the downed only when there is no one else. A player it
 * must keep seeing: out of sight for {@link #UNSEEN_TICKS} it gives them up, and finds them again by hearing them or
 * seeing them anew (design doc: at high miasma the infected hunt mostly by sound). One that hides in a shut house is not
 * hunted, and its doors broken, for ever. Villagers, golems and companions it keeps after unseen, as vanilla's zombies do.
 */
public class HuntGoal extends TargetGoal {
    /** How long a player may be out of sight before it gives them up (vanilla's default memory). */
    static final int UNSEEN_TICKS = 60;

    private final Infected infected;
    private @Nullable LivingEntity candidate;
    private int unseen;

    public HuntGoal(Infected mob) {
        super(mob, false);
        this.infected = mob;
        // TargetGoal sets no flags itself (vanilla's subclasses do); without this nothing could hold it off.
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (infected.getRandom().nextInt(reducedTickDelay(10)) != 0) return false;
        Player after = infected.rayPlayer();
        if (after != null) {
            candidate = after;
            return infected.distanceTo(after) <= Targets.range(infected, after) && Targets.prey(infected, after);
        }
        candidate = Targets.best(infected);
        return candidate != null;
    }

    @Override
    public void start() {
        infected.setTarget(candidate);
        unseen = 0;
        super.start();
    }

    @Override
    protected double getFollowDistance() {
        return Targets.range(infected, infected.getTarget());
    }

    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) return false;
        if (infected.getTarget() instanceof Player player) {
            if (infected.has(Ability.RELENTLESS) || dev.apoc.mobs.npc.Smoke.sees(infected, player)) unseen = 0;
            else if (++unseen > reducedTickDelay(UNSEEN_TICKS)) return false;
        }
        return true;
    }
}
