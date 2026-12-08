package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.ApocMobs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Death to ash (design doc, mobs and art: a shattered core crumbles from head to foot; a body that dies otherwise falls,
 * then turns to ash), within vanilla's dying time, so drops and kill statistics are untouched. For every entity with an
 * {@link Anatomy}.
 *
 * <p><b>Placeholder.</b> The real effect is apoc-fx's entity dissolve (design decision 23, issue #43, PR #61, not merged
 * yet). Until then the server throws ash down the body, top to bottom, and this mod's own renderer drops the shattered
 * body's parts head first. When apoc-fx lands, apoc-mobs embeds it ({@code embeds=apoc-lib,apoc-fx}) and
 * {@link #crumble} becomes, for a shattered core:
 * <pre>Dissolving.entity(entity, DissolveShape.sweep(0, -1, 0), DYING_TICKS, ASH_COLOUR)</pre>
 * and for a body death the same, started {@link #FALL_TICKS} in; {@link #PLACEHOLDER} goes to false, which takes the
 * renderer's part-dropping away.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Ash {
    /** Whether the stand-in is drawing the crumble (see the class note). */
    public static final boolean PLACEHOLDER = true;
    /** Vanilla's dying time: the body is taken away after it. */
    public static final int DYING_TICKS = 20;
    /** A body that dies otherwise falls for this long before it turns to ash. */
    public static final int FALL_TICKS = 8;
    /** The glow of the crumbling edge (for apoc-fx's dissolve): the core's blue-violet. */
    public static final int ASH_COLOUR = 0x9F8CFF;

    private record Crumbling(LivingEntity entity, boolean shattered, int start) {}

    private static final List<Crumbling> CRUMBLING = new ArrayList<>();

    private Ash() {}

    /** Starts {@code entity}'s crumble: from now if its core shattered, after its fall otherwise. */
    public static void crumble(LivingEntity entity, boolean shattered) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        CRUMBLING.add(new Crumbling(entity, shattered, level.getServer().getTickCount() + (shattered ? 0 : FALL_TICKS)));
    }

    /** Whether {@code entity} is crumbling now (for tests). */
    public static boolean crumbling(LivingEntity entity) {
        return CRUMBLING.stream().anyMatch(c -> c.entity() == entity);
    }

    @SubscribeEvent
    static void died(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || Anatomies.of(entity.getType()) == null) return;
        boolean shattered = entity.hasData(Anatomies.STATE) && Anatomies.state(entity).shattered();
        crumble(entity, shattered);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (CRUMBLING.isEmpty()) return;
        int now = event.getServer().getTickCount();
        CRUMBLING.removeIf(c -> {
            if (c.entity().isRemoved()) return true;
            int age = now - c.start();
            if (age < 0) return false;
            int length = DYING_TICKS - (c.shattered() ? 0 : FALL_TICKS);
            if (age >= length) return true;
            if (PLACEHOLDER && c.entity().level() instanceof ServerLevel level) ash(level, c.entity(), age, length);
            return false;
        });
    }

    /** Ash from the band of the body that is going now: the top first. */
    private static void ash(ServerLevel level, LivingEntity entity, int age, int length) {
        AABB box = entity.getBoundingBox();
        double band = box.maxY - (box.getYsize() * (age + 0.5) / length);
        double w = box.getXsize() / 2;
        level.sendParticles(ParticleTypes.WHITE_ASH, entity.getX(), band, entity.getZ(), 12, w, 0.1, w, 0.02);
        level.sendParticles(ParticleTypes.ASH, entity.getX(), band, entity.getZ(), 6, w, 0.1, w, 0.0);
        if (age % 4 == 0) level.sendParticles(ParticleTypes.SMOKE, entity.getX(), band, entity.getZ(), 2, w, 0.05, w, 0.01);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        CRUMBLING.clear();
    }
}
