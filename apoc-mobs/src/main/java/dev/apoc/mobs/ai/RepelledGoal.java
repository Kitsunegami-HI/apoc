package dev.apoc.mobs.ai;

import dev.apoc.lib.event.RepelEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Runs from what drives it off ({@link Infected#repel}), for as long as that says: until then it neither bites nor breaks
 * anything. It keeps its target, and comes back for it.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public class RepelledGoal extends Goal {
    private final Infected mob;
    private final double speed;

    public RepelledGoal(Infected mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @SubscribeEvent
    static void repel(RepelEvent event) {
        double range = event.radius();
        for (Infected i : event.level().getEntitiesOfClass(Infected.class, new AABB(event.from(), event.from()).inflate(range),
                i -> i.isAlive() && i.distanceToSqr(event.from()) <= range * range)) {
            i.repel(event.from(), event.ticks());
        }
    }

    @Override
    public boolean canUse() {
        return mob.repelledFrom() != null;
    }

    @Override
    public void start() {
        run();
    }

    @Override
    public void tick() {
        if (mob.getNavigation().isDone()) run();
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    private void run() {
        Vec3 from = mob.repelledFrom();
        if (from == null) return;
        Vec3 to = DefaultRandomPos.getPosAway(mob, 16, 7, from);
        if (to != null) mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
    }
}
