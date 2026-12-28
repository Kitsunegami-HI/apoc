package dev.apoc.mobs.entity;

import dev.apoc.lib.service.WalkableBoats;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Boats of either kind, for whoever listens for them or has one on a chain: the game's ({@link WaterInfected#BOATS}), which one
 * sits in and whose rower's client moves them, and those one walks about on ({@link WalkableBoats}), which the server does.
 */
public final class Boats {
    private static Supplier<WalkableBoats> walkable = WalkableBoats::get;

    private Boats() {}

    /** Those one walks about on, and all there is to know of them. Server side. */
    public static WalkableBoats walkable() {
        return walkable.get();
    }

    /** Whether {@code e} is one of the game's. */
    public static boolean is(Entity e) {
        return e.getType().is(WaterInfected.BOATS);
    }

    /** The boat {@code e} is aboard of; null if of none. Server side. */
    public static @Nullable Entity under(Entity e) {
        Entity in = e.getVehicle();
        return in != null && is(in) ? in : walkable.get().under(e).orElse(null);
    }

    /** The nearest of those one walks about on whose hull is no further than {@code within} from {@code pos}; null for none. */
    public static @Nullable Entity near(ServerLevel level, Vec3 pos, double within) {
        return walkable.get().near(level, pos, within).orElse(null);
    }

    /** Where one was when somebody last asked whether she is under way, and whether she was. */
    private record Seen(long when, Vec3 at, boolean moves) {}

    private static final Map<Entity, Seen> SEEN = new WeakHashMap<>();
    /** So long after that it says nothing any more, in ticks; and how far she goes in a tick, at least, in blocks. */
    private static final int STALE = 20;
    private static final double GOES = 0.01;

    /** Whether {@code boat} is under way. */
    public static boolean moves(Entity boat) {
        if (is(boat)) return goes(boat.getControllingPassenger() instanceof ServerPlayer rows ? rows : boat);
        // Those one walks about on have moved before anything in the tick does: by itself it shows nothing of that.
        long now = boat.level().getGameTime();
        Seen last = SEEN.get(boat);
        if (last != null && last.when == now) return last.moves;
        boolean known = last != null && now > last.when && now - last.when <= STALE;
        Seen seen = new Seen(now, boat.position(), known && boat.position().subtract(last.at).horizontalDistance() > GOES * (now - last.when));
        SEEN.put(boat, seen);
        return seen.moves;
    }

    /** Whether {@code e} goes anywhere. */
    private static boolean goes(Entity e) {
        Vec3 by = e instanceof LivingEntity one ? WaterInfected.goes(one) : new Vec3(e.getX() - e.xo, 0, e.getZ() - e.zo);
        return by.horizontalDistanceSqr() > 1e-4;
    }

    /** {@code boat} is on a chain {@code length} long that ends at {@code to}: said in every tick in which it is, on either side. */
    static void moor(Entity boat, Vec3 to, double length) {
        if (is(boat)) Held.chain(boat, to, length);
        else if (!boat.level().isClientSide()) walkable.get().moor(boat, to, length);
    }

    /** For tests: what boats there are to walk about on, in place of apoc-ark's. Returns what it replaced, to put back. */
    public static Supplier<WalkableBoats> setWalkableForTests(Supplier<WalkableBoats> boats) {
        Supplier<WalkableBoats> was = walkable;
        walkable = boats;
        return was;
    }
}
