package dev.apoc.facility.crossing;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Somebody is near a level crossing: whether it is going to ring for them is told as they come, by one throw of the dice, and
 * when: some seconds later, or not until they turn their back on it.
 */
final class Visit {
    /** So long one has been there at least, in ticks, and so much further from it than one was, in blocks, to be walking away. */
    static final int LEAST = 60, AWAY = 8;

    private final long since;
    private final boolean rings, late;
    private final int after;
    private double nearest = Double.MAX_VALUE;

    Visit(long since, boolean rings, boolean late, int after) {
        this.since = since;
        this.rings = rings;
        this.late = late;
        this.after = after;
    }

    static Visit draw(long now, double chance, RandomSource random) {
        return new Visit(now, random.nextDouble() < chance, random.nextInt(3) == 0, Mth.nextInt(random, 80, 300));
    }

    boolean rings() {
        return rings;
    }

    /** Whether it is to ring now that the nearest of them is so {@code far} off. */
    boolean now(long time, double far) {
        nearest = Math.min(nearest, far);
        long been = time - since;
        return rings && (!late && been >= after || been >= LEAST && far >= nearest + AWAY);
    }

    /** The chance at that time of day: more from dusk to dawn, less by daylight, {@code usual} taken over all of it. */
    static double chance(double usual, long dayTime) {
        long hour = Math.floorMod(dayTime, 24000L);
        return Math.min(1, usual * (hour >= 11500 && hour < 23000 ? 1.4 : 0.65));
    }
}
