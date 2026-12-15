package dev.apoc.fx;

import dev.apoc.fx.client.smoke.SmokeCloud;
import dev.apoc.fx.net.FxPayloads;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Server-side volumetric smoke and chemical mist broadcaster. Each call creates a tracked cloud timeline sent to every
 * in-range client with {@code apoc_fx} installed, and catches up players who walk into range mid-duration without
 * streaming per-frame updates.
 */
@EventBusSubscriber(modid = ApocFx.MODID)
public final class Smokes {
    /** Longest duration supported for a single synced smoke cloud (2 minutes). */
    public static final int MAX_TICKS = 20 * 120;
    public static final float DENSE_DEFAULT = 1.6f;
    public static final float HAZE_DENSITY = 0.35f;
    private static final double RANGE_MARGIN = 32.0;

    private record Active(
            int id, ServerLevel level, Vec3 center, float radius, float height, int color,
            float density, float seed, long startGameTime, int durationTicks, Set<UUID> sentTo) {
        double reachSq() {
            double r = SmokeCloud.FAR + radius + RANGE_MARGIN;
            return r * r;
        }
    }

    private static final Int2ObjectMap<Active> ACTIVE = new Int2ObjectOpenHashMap<>();
    private static int nextId = 1;

    private Smokes() {}

    /** Spawns a thick opaque tactical smoke cloud synced across clients; returns its positive handle or 0 if invalid. */
    public static int dense(ServerLevel level, Vec3 center, float radius, float height, int color, float density, int ticks) {
        return spawn(level, center, radius, height, color, density, ticks, level.random.nextFloat() * 100.0f);
    }

    /** Spawns a translucent chemical/CS mist synced across clients; returns its positive handle or 0 if invalid. */
    public static int haze(ServerLevel level, Vec3 center, float radius, float height, int color, int ticks) {
        return spawn(level, center, radius, height, color, HAZE_DENSITY, ticks, level.random.nextFloat() * 100.0f);
    }

    /** Spawns a synced world-space volumetric cloud with an explicit noise seed; returns its id or 0 if rejected. */
    public static int spawn(
            ServerLevel level, Vec3 center, float radius, float height, int color,
            float density, int ticks, float seed) {
        if (ticks < 1 || !validNumbers(center, radius, height, density, seed)) return 0;
        if (!level.isLoaded(BlockPos.containing(center))) return 0;

        int duration = Math.min(ticks, MAX_TICKS);
        int rgb = color & 0xFFFFFF;
        long now = level.getGameTime();
        int id = allocId();
        Active active = new Active(id, level, center, radius, height, rgb, density, seed, now, duration, new HashSet<>());
        ACTIVE.put(id, active);

        double reachSq = active.reachSq();
        FxPayloads.AddSmoke packet = new FxPayloads.AddSmoke(
                id, center.x, center.y, center.z, radius, height, rgb, density, seed, now, duration);
        for (ServerPlayer sp : level.players()) {
            if (sp.position().distanceToSqr(center) <= reachSq
                    && FxPayloads.sendTo(List.of(sp), packet) > 0) {
                active.sentTo().add(sp.getUUID());
            }
        }
        return id;
    }

    /** Removes an active synced cloud early across every client that received it. */
    public static boolean remove(int id) {
        if (id <= 0) return false;
        Active removed = ACTIVE.remove(id);
        if (removed == null) return false;
        FxPayloads.RemoveSmoke packet = new FxPayloads.RemoveSmoke(id);
        for (ServerPlayer sp : removed.level().players()) {
            if (removed.sentTo().contains(sp.getUUID())) {
                FxPayloads.sendTo(List.of(sp), packet);
            }
        }
        return true;
    }

    /**
     * How much of what lies from {@code from} to {@code to} shows through the smoke in {@code level} now: 1 clear, toward
     * 0 through thick smoke ({@code exp} of the optical depth). Worked out as the clouds are drawn, by their shape, growth
     * and fading, their billowing taken at its mean: for mobs that should not see through what players cannot.
     */
    public static float clearance(ServerLevel level, Vec3 from, Vec3 to) {
        if (ACTIVE.isEmpty()) return 1f;
        long now = level.getGameTime();
        double depth = 0;
        for (Active a : ACTIVE.values()) {
            if (a.level() != level) continue;
            SmokeCloud cloud = SmokeCloud.grown(
                    a.center(), a.radius(), a.height(), a.color(), a.density(), a.seed(), now - a.startGameTime(), a.durationTicks());
            if (cloud != null) depth += cloud.depth(from, to);
        }
        return (float) Math.exp(-depth);
    }

    /** Whether a synced cloud handle is currently active on the server. */
    public static boolean active(int id) {
        return id > 0 && ACTIVE.containsKey(id);
    }

    private static int allocId() {
        int id = nextId++;
        if (nextId <= 0) nextId = 1;
        while (ACTIVE.containsKey(id) || id <= 0) {
            id = nextId++;
            if (nextId <= 0) nextId = 1;
        }
        return id;
    }

    private static boolean validNumbers(Vec3 center, float radius, float height, float density, float seed) {
        return Double.isFinite(center.x) && Double.isFinite(center.y) && Double.isFinite(center.z)
                && Float.isFinite(radius) && Float.isFinite(height)
                && Float.isFinite(density) && Float.isFinite(seed)
                && radius > 0.1f && radius <= 64f
                && height > 0.1f && height <= 64f
                && density > 0f;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        Iterator<Active> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Active a = it.next();
            long elapsed = a.level().getGameTime() - a.startGameTime();
            if (elapsed >= a.durationTicks()) {
                it.remove();
                FxPayloads.RemoveSmoke expire = new FxPayloads.RemoveSmoke(a.id());
                for (ServerPlayer sp : a.level().players()) {
                    if (a.sentTo().contains(sp.getUUID())) {
                        FxPayloads.sendTo(List.of(sp), expire);
                    }
                }
                continue;
            }
            double reachSq = a.reachSq();
            FxPayloads.AddSmoke catchUp = null;
            for (ServerPlayer sp : a.level().players()) {
                if (a.sentTo().contains(sp.getUUID())) continue;
                if (sp.position().distanceToSqr(a.center()) > reachSq) continue;
                if (catchUp == null) {
                    catchUp = new FxPayloads.AddSmoke(
                            a.id(), a.center().x, a.center().y, a.center().z,
                            a.radius(), a.height(), a.color(), a.density(), a.seed(),
                            a.startGameTime(), a.durationTicks());
                }
                if (FxPayloads.sendTo(List.of(sp), catchUp) > 0) {
                    a.sentTo().add(sp.getUUID());
                }
            }
        }
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!ACTIVE.isEmpty()) clearSentTo(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (!ACTIVE.isEmpty()) clearSentTo(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!ACTIVE.isEmpty()) clearSentTo(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void levelUnload(LevelEvent.Unload event) {
        if (!ACTIVE.isEmpty() && event.getLevel() instanceof ServerLevel unloaded) {
            ACTIVE.values().removeIf(a -> a.level() == unloaded);
        }
    }

    private static void clearSentTo(UUID playerId) {
        for (Active a : ACTIVE.values()) {
            a.sentTo().remove(playerId);
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
