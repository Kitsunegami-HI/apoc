package dev.apoc.mobs.anatomy;

import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.mobs.ApocMobs;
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

    private record Fall(LivingEntity entity, int at) {}

    /** Bodies still falling, and the server tick their dissolve starts. */
    private static final List<Fall> FALLING = new ArrayList<>();

    private Ash() {}

    /** Starts {@code entity}'s crumble: now over the whole dying time if its core shattered, after its fall otherwise. */
    public static void crumble(LivingEntity entity, boolean shattered) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (shattered) Dissolving.entity(entity, DOWNWARD, DYING_TICKS, ASH_COLOUR);
        else FALLING.add(new Fall(entity, level.getServer().getTickCount() + FALL_TICKS));
    }

    /** Whether {@code entity} is still there and set to crumble or crumbling (for tests). */
    public static boolean crumbling(LivingEntity entity) {
        return !entity.isRemoved() && (dissolving(entity) || FALLING.stream().anyMatch(f -> f.entity() == entity));
    }

    /** Whether apoc-fx is dissolving {@code entity} (for tests). */
    public static boolean dissolving(LivingEntity entity) {
        return entity.getTags().contains(Dissolving.TAG);
    }

    /**
     * Last, and only for a death that stands: a listener that cancels the death would otherwise leave a living monster
     * for the dissolve to take away.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void died(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (event.isCanceled() || entity.level().isClientSide() || Anatomies.of(entity.getType()) == null || burst(entity)) return;
        boolean shattered = entity.hasData(Anatomies.STATE) && Anatomies.state(entity).shattered();
        crumble(entity, shattered);
    }

    /** Whether its body burst: there is nothing left of it to crumble. */
    private static boolean burst(LivingEntity entity) {
        return entity.hasData(Anatomies.STATE) && Anatomies.state(entity).burst();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (FALLING.isEmpty()) return;
        int now = event.getServer().getTickCount();
        FALLING.removeIf(f -> {
            if (f.entity().isRemoved()) return true;
            if (now < f.at()) return false;
            if (burst(f.entity())) return true; // by the last pellets of the shot that killed it
            Dissolving.entity(f.entity(), DOWNWARD, DYING_TICKS - FALL_TICKS, ASH_COLOUR);
            return true;
        });
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        FALLING.clear();
    }
}
