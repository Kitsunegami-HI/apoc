package dev.apoc.mobs.crow;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * One way through the air, laid out before it is flown: a curve through a few points, looked along once for anything in the
 * way. So a bird in the air costs nothing but its place on the curve, and comes down on a wire to the hair.
 */
final class Flight {
    /** How far apart the points of the curve are. */
    private static final double STEP = 0.8;
    /** So far over its feet nothing of what it stands on is in the way. */
    private static final double SHOES = 0.55;
    /** How far over the roofs one goes that only wants to be up. */
    private static final int OVER = 7;

    private final Vec3[] at;
    private final double[] along;
    /** Whether it ends with its feet on something. */
    final boolean lands;

    private Flight(List<Vec3> way, boolean lands) {
        List<Vec3> line = new ArrayList<>();
        for (int i = 0; i + 1 < way.size(); i++) {
            Vec3 a = way.get(Math.max(0, i - 1)), b = way.get(i), c = way.get(i + 1), d = way.get(Math.min(way.size() - 1, i + 2));
            int parts = Math.max(1, Mth.ceil(b.distanceTo(c) / STEP));
            for (int k = 0; k < parts; k++) line.add(between(a, b, c, d, (double) k / parts));
        }
        line.add(way.getLast());
        at = line.toArray(Vec3[]::new);
        along = new double[at.length];
        for (int i = 1; i < at.length; i++) along[i] = along[i - 1] + at[i].distanceTo(at[i - 1]);
        this.lands = lands;
    }

    /** Through b and c, by a and d beside them (Catmull and Rom). */
    private static Vec3 between(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double t) {
        double t2 = t * t, t3 = t2 * t;
        return a.scale(-0.5 * t3 + t2 - 0.5 * t).add(b.scale(1.5 * t3 - 2.5 * t2 + 1)).add(c.scale(-1.5 * t3 + 2 * t2 + 0.5 * t)).add(d.scale(0.5 * t3 - 0.5 * t2));
    }

    double length() {
        return along[along.length - 1];
    }

    Vec3 end() {
        return at[at.length - 1];
    }

    /** Where one is that has come {@code far} blocks. */
    Vec3 at(double far) {
        if (far <= 0) return at[0];
        if (far >= length()) return end();
        int lo = 0, hi = along.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) / 2;
            if (along[mid] <= far) lo = mid;
            else hi = mid;
        }
        return at[lo].lerp(at[hi], (far - along[lo]) / Math.max(1e-6, along[hi] - along[lo]));
    }

    /**
     * From where it is to a place to sit: up, over, and down on it from a little above. Tried low first, then higher; null if
     * something is always in the way.
     *
     * @param going the way it flies now, zero if it sits: it does not turn on the spot
     */
    static @Nullable Flight to(ServerLevel level, Vec3 from, Vec3 going, Vec3 foot) {
        Vec3 flat = foot.subtract(from).multiply(1, 0, 1);
        double far = flat.length();
        Vec3 ahead = far < 0.3 ? new Vec3(1, 0, 0) : flat.scale(1 / far);
        double off = Math.min(1.4, far * 0.25), last = Math.min(2.2, far * 0.3);
        for (double lift : new double[] {Math.min(1 + far * 0.05, 3), 5, 10, 18}) {
            double high = Math.max(from.y, foot.y) + lift;
            List<Vec3> way = new ArrayList<>(List.of(from));
            if (going.horizontalDistanceSqr() > 0.01 && far > 6) way.add(from.add(going.normalize().add(ahead.scale(0.5)).scale(2.2)));
            else way.add(from.add(ahead.scale(off)).add(0, Math.min(1.1, high - from.y), 0));
            if (far > 7) {
                way.add(from.add(ahead.scale(far * 0.35)).with(Direction.Axis.Y, Mth.lerp(0.85, from.y, high)));
                way.add(from.add(ahead.scale(far * 0.65)).with(Direction.Axis.Y, Mth.lerp(0.8, foot.y, high)));
            } else {
                way.add(from.add(ahead.scale(far * 0.5)).with(Direction.Axis.Y, high));
            }
            way.add(foot.subtract(ahead.scale(last)).add(0, Math.min(0.9, last * 0.5), 0));
            way.add(foot);
            Flight flight = new Flight(way, true);
            if (flight.clear(level)) return flight;
        }
        return null;
    }

    /** Up and away from {@code danger}, over the roofs; null if it does not get there. */
    static @Nullable Flight away(ServerLevel level, Vec3 from, Vec3 danger, double far, RandomSource random) {
        double straight = Math.atan2(from.z - danger.z, from.x - danger.x);
        for (int i = 0; i < 8; i++) {
            double angle = straight + (i % 2 == 0 ? 1 : -1) * (0.25 * i + random.nextDouble() * 0.5);
            Vec3 ahead = new Vec3(Math.cos(angle), 0, Math.sin(angle)), end = from.add(ahead.scale(far));
            int roof = roofs(level, from, end);
            if (roof == Integer.MIN_VALUE) continue;
            double high = Math.max(from.y + 4, roof + OVER + random.nextInt(5));
            // Steeper where it is walled in.
            for (double steep : new double[] {0.45, 0.2, 0.03}) {
                Flight flight = new Flight(List.of(from, from.add(ahead.scale(far * steep * 0.4)).add(0, 1.4, 0),
                        from.add(ahead.scale(far * steep)).add(0, (high - from.y) * 0.6, 0), end.with(Direction.Axis.Y, high)), false);
                if (flight.clear(level)) return flight;
            }
        }
        return null;
    }

    /** A third of a circle about {@code middle} over the roofs, on from {@code from}, {@code round} 1 or -1. */
    static @Nullable Flight round(ServerLevel level, Vec3 from, Vec3 going, Vec3 middle, double radius, int round, RandomSource random) {
        double angle = Math.atan2(from.z - middle.z, from.x - middle.x);
        List<Vec3> way = new ArrayList<>(List.of(from));
        double wide = radius * (0.85 + random.nextDouble() * 0.3), high = Double.NEGATIVE_INFINITY;
        Vec3 was = from;
        for (int i = 1; i <= 3; i++) {
            double a = angle + round * i * 0.7;
            Vec3 next = new Vec3(middle.x + wide * Math.cos(a), from.y, middle.z + wide * Math.sin(a));
            int roof = roofs(level, was, next);
            if (roof == Integer.MIN_VALUE) return null;
            high = Math.max(high, roof + OVER + random.nextInt(4));
            way.add(next);
            was = next;
        }
        for (int i = 1; i < way.size(); i++) {
            double y = Mth.lerp(i / 3.0, from.y, high);
            Vec3 p = way.get(i);
            if (y < Perches.surface(level, Mth.floor(p.x), Mth.floor(p.z)) + 1) return null;
            way.set(i, new Vec3(p.x, y, p.z));
        }
        Vec3 first = way.get(1).subtract(from).normalize();
        if (going.horizontalDistanceSqr() > 0.01 && going.normalize().dot(first) < 0.8) way.add(1, from.add(going.normalize().add(first.scale(0.6)).scale(2.5)));
        Flight flight = new Flight(way, false);
        return flight.clear(level) ? flight : null;
    }

    /** A hop: a small bow through the air from one foothold to the next. */
    static Flight hop(Vec3 from, Vec3 to) {
        return new Flight(List.of(from, from.lerp(to, 0.5).add(0, 0.16 + Math.max(0, to.y - from.y) * 0.5, 0), to), true);
    }

    /** The highest there is along the line; {@link Integer#MIN_VALUE} if some of it is not loaded. */
    private static int roofs(ServerLevel level, Vec3 from, Vec3 to) {
        int highest = Integer.MIN_VALUE, parts = Math.max(1, Mth.ceil(from.distanceTo(to) / 3));
        for (int i = 0; i <= parts; i++) {
            Vec3 p = from.lerp(to, (double) i / parts);
            int y = Perches.surface(level, Mth.floor(p.x), Mth.floor(p.z));
            if (y == Integer.MIN_VALUE) return y;
            highest = Math.max(highest, y);
        }
        return highest;
    }

    /** Whether nothing stands in the way, and all of it is where the world runs. */
    private boolean clear(ServerLevel level) {
        // Over whatever is highest there is nothing to look for; and most of a way is.
        boolean[] over = new boolean[at.length];
        for (int i = 0; i < at.length; i++) {
            int roof = Perches.surface(level, Mth.floor(at[i].x), Mth.floor(at[i].z));
            if (roof == Integer.MIN_VALUE) return false;
            over[i] = at[i].y > roof + 0.3;
        }
        if (!level.isPositionEntityTicking(BlockPos.containing(end()))) return false;
        int last = at.length - 1;
        for (int i = 0; i < last; ) {
            int next = Math.min(last, i + 2);
            if (!(over[i] && over[Math.min(last, i + 1)] && over[next]) && !clear(level, seen(i), seen(next))) return false;
            i = next;
        }
        return true;
    }

    /** Where to look along from: not right where it stands and comes down, for a fence there stops one half a block over it. */
    private Vec3 seen(int i) {
        return at[i].add(0, i == 0 || i == at.length - 1 && lands ? SHOES : 0.12, 0);
    }

    private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }
}
