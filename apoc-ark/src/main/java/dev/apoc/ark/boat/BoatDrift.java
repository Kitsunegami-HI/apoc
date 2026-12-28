package dev.apoc.ark.boat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;

/**
 * A boat among what is in its way, at any heading: as far as it gets, and along it for the rest. What it is in already does
 * not hold it, or a block put down inside it would for good. Arithmetic alone; what is in its way is found by {@link Waters}.
 */
final class BoatDrift {
    /** Something upright: a box turned about the vertical. */
    record Slab(double x, double z, double halfX, double halfZ, double cos, double sin, double low, double high) {
        static Slab of(AABB box) {
            return new Slab((box.minX + box.maxX) / 2, (box.minZ + box.maxZ) / 2, box.getXsize() / 2, box.getZsize() / 2, 1, 0, box.minY, box.maxY);
        }

        /** {@code box} of the boat's space, the boat at {@code pose}. */
        static Slab of(AABB box, BoatPose pose) {
            double a = Math.toRadians(pose.yaw()), s = Math.sin(a), c = Math.cos(a), x = (box.minX + box.maxX) / 2, z = (box.minZ + box.maxZ) / 2;
            return new Slab(pose.x() + x * c - z * s, pose.z() + x * s + z * c, box.getXsize() / 2, box.getZsize() / 2, c, s, pose.y() + box.minY, pose.y() + box.maxY);
        }

        boolean touches(Slab o) {
            if (high <= o.low + E || low >= o.high - E) return false;
            double dx = o.x - x, dz = o.z - z;
            return !(apart(dx, dz, cos, sin, o) || apart(dx, dz, -sin, cos, o) || apart(dx, dz, o.cos, o.sin, o) || apart(dx, dz, -o.sin, o.cos, o));
        }

        /** Whether the two are apart along one direction. */
        private boolean apart(double dx, double dz, double ax, double az, Slab o) {
            return Math.abs(dx * ax + dz * az) >= reach(ax, az) + o.reach(ax, az) - E;
        }

        private double reach(double ax, double az) {
            return halfX * Math.abs(cos * ax + sin * az) + halfZ * Math.abs(cos * az - sin * ax);
        }
    }

    private static final double E = 1.0E-4;
    /** How far aside it is shoved at most by what it turns against, in blocks a tick. */
    private static final double SHOVED = 0.15;

    /**
     * What came of a tick.
     *
     * @param aside which way it was turned off its course to get along what is in its way, in degrees; 0 if nothing was, 180 if it is held
     */
    record Got(BoatPose pose, double aside, boolean turned, boolean rose) {}

    private final List<Slab> inTheWay;

    BoatDrift(BoatPose from, List<Slab> about) {
        List<Slab> here = slabs(from);
        inTheWay = about.stream().filter(o -> here.stream().noneMatch(o::touches)).toList();
    }

    static List<Slab> slabs(BoatPose pose) {
        return BoatShape.OUTLINE.stream().map(box -> Slab.of(box, pose)).toList();
    }

    boolean free(BoatPose pose) {
        if (inTheWay.isEmpty()) return true;
        for (Slab part : slabs(pose)) for (Slab o : inTheWay) if (part.touches(o)) return false;
        return true;
    }

    /** From {@code from}, up or down, then round, then on. */
    Got go(BoatPose from, double dx, double dy, double dz, double turn) {
        double lifted = share(from, 0, dy, 0);
        boolean rose = lifted == 1;
        BoatPose at = from.moved(0, dy * lifted, 0, 0);
        boolean turned = true;
        if (turn != 0) {
            BoatPose round = round(at, turn);
            turned = round != null;
            if (turned) at = round;
        }
        if (dx == 0 && dz == 0) return new Got(at, 0, turned, rose);
        if (free(at.moved(dx, 0, dz, 0))) return new Got(at.moved(dx, 0, dz, 0), 0, turned, rose);
        // Up to it, then along it.
        double share = share(at, dx, 0, dz);
        at = at.moved(dx * share, 0, dz * share, 0);
        double left = 1 - share, blocked = 0;
        for (int by = 5; by < 90; by += 5) {
            for (int side : new int[] {1, -1}) {
                double aside = side * by;
                if (!free(along(at, dx * left, dz * left, aside))) continue;
                // As close along it as it goes.
                double off = side * blocked;
                for (int i = 0; i < 5; i++) {
                    double mid = (off + aside) / 2;
                    if (free(along(at, dx * left, dz * left, mid))) aside = mid;
                    else off = mid;
                }
                return new Got(along(at, dx * left, dz * left, aside), aside, turned, rose);
            }
            blocked = by;
        }
        return new Got(at, 180, turned, rose);
    }

    /** How much of the way it gets: 1 for all of it, else to within a thirtieth. */
    private double share(BoatPose from, double dx, double dy, double dz) {
        if (free(from.moved(dx, dy, dz, 0))) return 1;
        double share = 0;
        for (double step = 0.5; step > 0.03; step /= 2) if (free(from.moved(dx * (share + step), dy * (share + step), dz * (share + step), 0))) share += step;
        return share;
    }

    /** On by what is left of its way that points {@code aside} degrees off it. */
    private static BoatPose along(BoatPose at, double dx, double dz, double aside) {
        double a = Math.toRadians(aside), s = Math.sin(a), c = Math.cos(a);
        return at.moved((dx * c - dz * s) * c, 0, (dx * s + dz * c) * c, 0);
    }

    /** Turned, and shoved off what it turns against, as little as will do; null if it cannot. */
    private BoatPose round(BoatPose at, double turn) {
        BoatPose round = at.moved(0, 0, 0, turn);
        if (free(round)) return round;
        for (double by = SHOVED / 3; by < SHOVED * 1.01; by += SHOVED / 3) {
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * i / 8;
                BoatPose shoved = round.moved(Math.cos(a) * by, 0, Math.sin(a) * by, 0);
                if (free(shoved)) return shoved;
            }
        }
        return null;
    }

    /** What of {@code about} the boat is in at {@code pose}. */
    static <T> List<T> touched(BoatPose pose, List<T> about, java.util.function.Function<T, Slab> slab) {
        List<Slab> here = slabs(pose);
        List<T> all = new ArrayList<>();
        for (T o : about) if (here.stream().anyMatch(slab.apply(o)::touches)) all.add(o);
        return all;
    }
}
