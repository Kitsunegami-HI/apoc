package dev.apoc.facility.weapon;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where an emplacement's rounds go, worked out tick by tick just as {@link OrdnanceProjectile} flies them: from the
 * muzzle, a step along its speed, then its speed slowed by its drag and pulled down by its gravity. By it a gunner that
 * is not a player is pointed to hit a place, and its reach is told. Pitches are as entities pitch: up is negative.
 */
final class Ballistics {
    /** How finely pitches are tried before the one that hits is narrowed down, in degrees. */
    private static final float STEP = 0.5F;

    private Ballistics() {}

    /** A barrel's pitch, and whether a round fired at it strikes where it was asked to. */
    record Shot(float pitch, boolean hits) {}

    /**
     * How high above the pivot a round fired at {@code pitch} is as it comes {@code distance} level blocks out from the
     * pivot; NaN if it is gone before it gets there.
     */
    static double height(EmplacementKind kind, float pitch, double distance) {
        Vec3 aim = Vec3.directionFromRotation(pitch, 0);
        double h = aim.z * kind.barrel(), y = aim.y * kind.barrel(), vh = aim.z * kind.speed(), vy = aim.y * kind.speed();
        if (h >= distance) return y;
        for (int t = 0; t < OrdnanceProjectile.MAX_AGE_TICKS; t++) {
            double nh = h + vh, ny = y + vy;
            if (nh >= distance) return y + (ny - y) * (distance - h) / (nh - h);
            h = nh;
            y = ny;
            vh *= kind.drag();
            vy = vy * kind.drag() - kind.gravity();
        }
        return Double.NaN;
    }

    /** How far out, level from the pivot, a round fired at {@code pitch} comes down to the pivot's height; 0 if it never does. */
    static double reach(EmplacementKind kind, float pitch) {
        Vec3 aim = Vec3.directionFromRotation(pitch, 0);
        double h = aim.z * kind.barrel(), y = aim.y * kind.barrel(), vh = aim.z * kind.speed(), vy = aim.y * kind.speed();
        for (int t = 0; t < OrdnanceProjectile.MAX_AGE_TICKS; t++) {
            double nh = h + vh, ny = y + vy;
            if (vy < 0 && y >= 0 && ny < 0) return h + (nh - h) * y / (y - ny);
            h = nh;
            y = ny;
            vh *= kind.drag();
            vy = vy * kind.drag() - kind.gravity();
        }
        return 0;
    }

    /** The furthest {@link #reach} of a barrel pitched anywhere from {@code up} to {@code down}. */
    static double furthest(EmplacementKind kind, float up, float down) {
        double most = 0;
        int steps = Math.max(1, Mth.ceil((down - up) / (STEP / 2)));
        for (int i = 0; i <= steps; i++) most = Math.max(most, reach(kind, Mth.lerp(i / (float) steps, up, down)));
        return most;
    }

    /**
     * The pitch, from {@code up} to {@code down}, at which a round comes {@code distance} level blocks out from the pivot
     * at {@code height} above it: the flattest that does, or for a {@code high} shot the steepest. If none does, the
     * pitch that comes nearest to it from below, and it does not hit.
     */
    static Shot solve(EmplacementKind kind, double distance, double height, float up, float down, boolean high) {
        // Tried from the pitch whose round passes lowest there: the flattest, or the steepest for a high shot.
        float from = high ? up : down, to = high ? down : up;
        int steps = Math.max(1, Mth.ceil(Math.abs(to - from) / STEP));
        float last = from, best = from;
        double nearest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i <= steps; i++) {
            float pitch = Mth.lerp(i / (float) steps, from, to);
            double over = over(kind, pitch, distance, height);
            if (over >= 0) {
                // Even the lowest passes over it: it is nearer (or lower) than the barrel can be brought down to.
                if (i == 0) return new Shot(pitch, false);
                double below = last, above = pitch;
                for (int k = 0; k < 40; k++) {
                    double mid = (below + above) / 2;
                    if (over(kind, (float) mid, distance, height) >= 0) above = mid;
                    else below = mid;
                }
                return new Shot((float) above, true);
            }
            if (over > nearest) {
                nearest = over;
                best = pitch;
            }
            last = pitch;
        }
        return new Shot(best, false);
    }

    /** How far over {@code height} a round fired at {@code pitch} passes there; below as negative, never as minus infinity. */
    private static double over(EmplacementKind kind, float pitch, double distance, double height) {
        double at = height(kind, pitch, distance);
        return Double.isNaN(at) ? Double.NEGATIVE_INFINITY : at - height;
    }
}
