package dev.apoc.mobs.anatomy;

import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Bulwark;
import dev.apoc.mobs.entity.Floater;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Death to ash (design doc, mobs and art: a shattered core crumbles from head to foot; a body that dies otherwise falls,
 * then turns to ash) with apoc-fx's entity dissolve (design decision 23), a front sweeping down the body. All within
 * vanilla's dying time, so drops and kill statistics are untouched: a shattered core dissolves over the whole
 * {@link #DYING_TICKS}; a body that dies otherwise falls for {@link #FALL_TICKS} and dissolves over what is left. One that
 * burst is ash already. For every entity with an {@link Anatomy}.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Ash {
    /** Vanilla's dying time: the body is taken away after it. */
    public static final int DYING_TICKS = 20;
    /** A body that dies otherwise falls for this long before it turns to ash. */
    public static final int FALL_TICKS = 8;
    /** The glow of the crumbling edge: the core's blue-violet. */
    public static final int ASH_COLOUR = 0x9F8CFF;
    /** Head to foot, the front a little frayed. */
    static final DissolveShape DOWNWARD = DissolveShape.sweep(0, -1, 0);

    private record Death(LivingEntity entity, int at) {}

    /** The dead who have yet to crumble, and the server tick they died in. */
    private static final List<Death> DEAD = new ArrayList<>();

    private Ash() {}

    /** Whether {@code entity} is still there and set to crumble or crumbling (for tests). */
    public static boolean crumbling(LivingEntity entity) {
        return !entity.isRemoved() && (dissolving(entity) || DEAD.stream().anyMatch(d -> d.entity() == entity));
    }

    /** Whether apoc-fx is dissolving {@code entity} (for tests). */
    public static boolean dissolving(LivingEntity entity) {
        return entity.getTags().contains(Dissolving.TAG);
    }

    /**
     * Last, and only for a death that stands: a listener that cancels the death would otherwise leave a living monster
     * for the dissolve to take away. How it goes is settled as the tick ends, when all of the shot has landed.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void died(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (event.isCanceled() || !(entity.level() instanceof ServerLevel level) || burst(entity)) return;
        if (!(entity instanceof Bulwark) && Anatomies.of(entity.getType()) == null) return;
        if (entity instanceof Infected infected && infected.fuseBurns()) return; // it lies there until it goes off
        crumble(level, entity);
    }

    /** {@code entity}, dead, crumbles from now on. */
    public static void crumble(ServerLevel level, LivingEntity entity) {
        DEAD.add(new Death(entity, level.getServer().getTickCount()));
    }

    /** Whether its body burst: there is nothing left of it to crumble. */
    private static boolean burst(LivingEntity entity) {
        return entity.hasData(Anatomies.STATE) && Anatomies.state(entity).burst();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (DEAD.isEmpty()) return;
        int now = event.getServer().getTickCount();
        DEAD.removeIf(d -> {
            if (d.entity().isRemoved() || burst(d.entity())) return true;
            if (d.entity() instanceof Bulwark boss) {
                if (now < d.at() + Bulwark.FALL) return false;
                Dissolving.entity(boss, DOWNWARD, Bulwark.DYING - Bulwark.FALL, ASH_COLOUR);
                return true;
            }
            // A shattered core crumbles at once, over the whole dying time; any other body falls first.
            // One that hung at the top of the water goes down first, whatever it died of.
            int fall = d.entity() instanceof Floater ? Floater.SINKS : d.entity().hasData(Anatomies.STATE) && Anatomies.state(d.entity()).shattered() ? 0 : FALL_TICKS;
            if (now < d.at() + fall) return false;
            Dissolving.entity(d.entity(), DOWNWARD, DYING_TICKS - fall, ASH_COLOUR);
            return true;
        });
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        DEAD.clear();
    }
}
