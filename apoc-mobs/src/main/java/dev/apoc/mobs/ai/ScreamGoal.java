package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.kind.Scream;
import dev.apoc.mobs.npc.Smoke;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Screams at the sight of its target ({@link Scream}): stops, draws breath, and wakes and calls all about; one that can
 * strikes with it whoever is at the right distance. A blow to its head or its core while it draws breath chokes it.
 */
public class ScreamGoal extends Goal {
    /** How long it screams for all to see, in ticks. */
    public static final int SCREAMING = 20;
    /** Choked, it tries again after this share of the usual wait. */
    private static final int CHOKED = 4;

    private final Infected mob;
    private @Nullable Scream scream;
    private @Nullable Scream.Strike strike;
    /** Which way it strikes, once that is set. */
    private @Nullable Vec3 way;
    private int ticks, windUp;
    private long next;

    public ScreamGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        scream = Scream.ALL.of(mob.getType());
        LivingEntity target = mob.getTarget();
        if (scream == null || target == null || !target.isAlive() || mob.level().getGameTime() < next) return false;
        double d = mob.distanceTo(target);
        if (d > scream.range() || !Smoke.sees(mob, target)) return false;
        strike = scream.strike().filter(s -> d >= s.min() && d <= s.max()).orElse(null);
        // One that can strike comes nearer for it, or draws off, rather than spend its breath.
        return strike != null || scream.strike().isEmpty();
    }

    @Override
    public boolean canContinueToUse() {
        return ticks < windUp + SCREAMING && (ticks >= windUp || !mob.shaken() && mob.getTarget() != null);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        way = null;
        windUp = strike != null ? strike.windUp() : scream.windUp();
        mob.steady();
        mob.getNavigation().stop();
        mob.setAct(windUp);
        mob.playSound(MobsSounds.DRAW_BREATH.get(), 2.5F, 34F / windUp); // the sound rises for 34 ticks
    }

    @Override
    public void tick() {
        LivingEntity target = mob.getTarget();
        if (scream == null || !(mob.level() instanceof ServerLevel level)) return;
        Vec3 mouth = mob.getEyePosition().add(0, -0.15, 0);
        if (way == null && target != null) {
            mob.getLookControl().setLookAt(target, 30, 40);
            if (strike != null && ticks >= windUp / 2) {
                way = target.getBoundingBox().getCenter().subtract(mouth).normalize();
                mob.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mouth.add(way.scale(8)));
            }
        }
        if (++ticks != windUp) return;
        if (strike != null && way != null) strike.strike(level, mob, mouth, way);
        mob.setAct(-SCREAMING);
        mob.playSound(MobsSounds.SCREAM.get(), 4, strike != null ? 0.75F : 1);
        mob.rouse(level, target, scream.radius(), scream.reinforcements(), Scream.CALL);
    }

    @Override
    public void stop() {
        mob.setAct(0);
        int wait = scream == null ? 0 : ticks < windUp ? scream.cooldown() / CHOKED : scream.cooldown();
        next = mob.level().getGameTime() + wait;
    }
}
