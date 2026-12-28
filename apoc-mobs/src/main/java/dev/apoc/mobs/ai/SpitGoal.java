package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.kind.Gob;
import dev.apoc.mobs.kind.Spit;
import dev.apoc.mobs.npc.Smoke;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Spits at its target from a way off ({@link Spit}): stops, swells at the throat, and sends a gob over to where the target
 * stands as it lets go. Whoever keeps moving to one side is not there when it comes down.
 */
public class SpitGoal extends Goal {
    private final Infected mob;
    private @Nullable Spit spit;
    private int ticks;
    private long next;

    public SpitGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        spit = Spit.ALL.of(mob.getType());
        LivingEntity target = mob.getTarget();
        if (spit == null || target == null || !target.isAlive() || mob.level().getGameTime() < next) return false;
        double d = mob.distanceTo(target);
        return d >= spit.min() && d <= spit.max() && Smoke.sees(mob, target);
    }

    @Override
    public boolean canContinueToUse() {
        return spit != null && ticks <= spit.windUp() && mob.getTarget() != null && mob.getTarget().isAlive();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        mob.getNavigation().stop();
        mob.setAct(spit.windUp());
        mob.playSound(MobsSounds.GURGLE.get(), 1.2F, 1);
    }

    @Override
    public void tick() {
        LivingEntity target = mob.getTarget();
        if (target == null || spit == null) return;
        mob.getLookControl().setLookAt(target, 30, 30);
        if (++ticks != spit.windUp() || !(mob.level() instanceof ServerLevel level)) return;
        Gob.spit(level, mob, target.position(), spit);
        level.broadcastEntityEvent(mob, Infected.EVENT_BITE);
    }

    @Override
    public void stop() {
        mob.setAct(0);
        next = mob.level().getGameTime() + (spit == null ? 0 : spit.cooldown());
    }
}
