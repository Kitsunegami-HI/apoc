package dev.apoc.raid.supply;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * The way a plane goes: straight and level, from far off, over the people outside, then over where it drops its crate,
 * and on. So it is heard to come, to pass overhead, and which way it went.
 *
 * @param from  where it starts, out of hearing
 * @param to    where it ends, out of hearing
 * @param site  how many ticks into it it is over the site
 * @param ticks how long all of it takes
 */
public record Flight(Vec3 from, Vec3 to, int site, int ticks) {
    /** How high over the site it flies: over the clouds. */
    static final double ALTITUDE = 170;
    /** How far before the people, and past the site, it is flown. */
    static final double LEAD = 700;
    /** The people nearer the site than this say nothing of which way it comes. */
    private static final double SAME_PLACE = 32;

    /** Over {@code people} to {@code site} at {@code speed} blocks a second. */
    public static Flight over(List<Vec3> people, Vec3 site, double speed, RandomSource random) {
        double x = 0, z = 0;
        for (Vec3 p : people) {
            x += p.x / people.size();
            z += p.z / people.size();
        }
        Vec3 way = people.isEmpty() ? Vec3.ZERO : new Vec3(site.x - x, 0, site.z - z);
        double apart = way.length();
        if (apart < SAME_PLACE) {
            float angle = random.nextFloat() * Mth.TWO_PI;
            way = new Vec3(Mth.cos(angle), 0, Mth.sin(angle));
        } else {
            way = way.scale(1 / apart);
        }
        Vec3 over = site.add(0, ALTITUDE, 0);
        double before = LEAD + apart;
        double ticks = 20 / Math.max(1, speed);
        return new Flight(over.subtract(way.scale(before)), over.add(way.scale(LEAD)), (int) Math.round(before * ticks), (int) Math.round((before + LEAD) * ticks));
    }

    /** Where it is {@code tick} ticks into it. */
    public Vec3 at(double tick) {
        return from.lerp(to, Mth.clamp(tick / Math.max(1, ticks), 0, 1));
    }
}
