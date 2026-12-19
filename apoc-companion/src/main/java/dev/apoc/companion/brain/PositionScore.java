package dev.apoc.companion.brain;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * How good a point is for a companion to fight from (the squad AI plan, 六: 选位置, after CryEngine's tactical point
 * system), once the points no one may take are left out ({@link Positions}): how well it covers her from the enemies
 * known; whether she can see or peek at her target (or her side) from it; how well the distance fits her weapon's band;
 * how well it suits what she is good at (the medic near the middle, the marksman high, the support a wide field); how near
 * where she is now it is; how well apart from the others; and a little for height. What it is now counts a little more,
 * so she does not hop from one to the next.
 */
public final class PositionScore {
    /** Nearer than this to another of the squad (blocks) is too near: they spread out. */
    public static final double APART = 3;
    /** Further than this from all the others counts against it (blocks). */
    static final double ALONE = 14;
    /** Within this of the line another fires along (blocks), she would be in it. */
    public static final double IN_LINE = 1.2;
    /** How much more the point she has counts. */
    static final double KEEP = 0.6;

    /**
     * What is known of a point.
     *
     * @param cover     0–1: how much of the enemies' fire it keeps off her (1 behind high cover from all of them)
     * @param peek      0–1: whether she can shoot her target or watch her side from it (1 in cover and able to peek)
     * @param band      0–1: how well the distance to her target fits her weapon
     * @param specialty 0–1: how well it suits what she is good at
     * @param travel    how far it is from where she is (blocks)
     * @param spacing   how far it is from the nearest other of the squad (blocks)
     * @param rise      how much higher it is than where she is (blocks)
     * @param current   whether it is the point she has now
     */
    public record Features(double cover, double peek, double band, double specialty, double travel, double spacing, double rise, boolean current) {}

    /** What each counts for. */
    public record Weights(double cover, double peek, double band, double specialty, double travel, double spacing, double height) {}

    private PositionScore() {}

    /**
     * The weights for a fight: against those who shoot, cover counts most; against the infected alone, less (they come
     * at her, wherever she hides). Holding fire, being hidden counts more than a view.
     */
    public static Weights weights(boolean shooters, boolean holdingFire) {
        return new Weights(shooters ? 3.0 : 0.8, holdingFire ? 1.0 : 2.5, 2.0, 1.0, 0.8, 0.6, 0.3);
    }

    /** A point's score: higher is better. {@code reach} is how far she looks about (blocks), to weigh the way there. */
    public static double score(Features f, Weights w, double reach) {
        double s = w.cover() * f.cover() + w.peek() * f.peek() + w.band() * f.band() + w.specialty() * f.specialty();
        s -= w.travel() * f.travel() / Math.max(1, reach);
        s += w.spacing() * Math.min(1, Math.max(0, f.spacing() - APART) / 5) - (f.spacing() > ALONE ? w.spacing() * 0.5 : 0);
        s += w.height() * Math.min(1, Math.max(0, f.rise()) / 3);
        return s + (f.current() ? KEEP : 0);
    }

    /**
     * How well {@code distance} fits {@code weapon}'s band: 1 within it, less the further out of it, to 0 eight blocks (or
     * half the band's near end) too near, fifteen (or half its far end) too far.
     */
    public static double band(double distance, WeaponClass weapon) {
        if (distance < weapon.near) return Math.max(0, 1 - (weapon.near - distance) / Math.max(8, weapon.near / 2));
        if (distance > weapon.far) return Math.max(0, 1 - (distance - weapon.far) / Math.max(15, weapon.far / 2));
        return 1;
    }

    /** Whether {@code p} is within {@code width} of the line from {@code a} to {@code b}, along it (level with the ground; not near its ends' far side). */
    public static boolean onLine(Vec3 p, Vec3 a, Vec3 b, double width) {
        double ax = b.x - a.x, az = b.z - a.z, len = ax * ax + az * az;
        if (len < 1e-6) return false;
        double t = ((p.x - a.x) * ax + (p.z - a.z) * az) / len;
        if (t <= 0 || t >= 1) return false;
        double x = a.x + ax * t - p.x, z = a.z + az * t - p.z;
        return x * x + z * z < width * width;
    }

    /** How far {@code p} is from the nearest of {@code others} (level with the ground); infinite for none. */
    public static double spacing(Vec3 p, List<Vec3> others) {
        double least = Double.POSITIVE_INFINITY;
        for (Vec3 o : others) least = Math.min(least, Math.hypot(p.x - o.x, p.z - o.z));
        return least;
    }
}
