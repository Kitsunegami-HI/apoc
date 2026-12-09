package dev.apoc.raid.difficulty;

import net.minecraft.util.Mth;

/**
 * How staying out raises the pressure (design doc: apoc-raid, staying out; decided item 39). Each player's time on their
 * sortie while online ({@code Sortie.online}) gives a factor on what comes for them, and past a while pursuits come on
 * their own. Without the extraction layer there are no sorties, so the factor stays 1 and nothing pursues. The running
 * server reads these from the config ({@code RaidConfig.stay()}); tests pass their own.
 *
 * @param enabled              whether staying out counts at all
 * @param graceMinutes         minutes on a sortie before the factor starts to grow...
 * @param rampMinutes          ...minutes it takes from there to reach...
 * @param maxFactor            ...this
 * @param pursuitAfterMinutes  the first pursuit comes after this many minutes...
 * @param pursuitEveryMinutes  ...and another every this many
 */
public record StayRules(boolean enabled, double graceMinutes, double rampMinutes, double maxFactor, double pursuitAfterMinutes,
                        double pursuitEveryMinutes) {
    public static final long TICKS_PER_MINUTE = 1200;

    /** The numbers decided in #87: x1 for 20 minutes, then up to x2.5 at 80; pursuits from 40 minutes, every 8. */
    public static final StayRules DEFAULT = new StayRules(true, 20, 60, 2.5, 40, 8);

    /** The factor after {@code ticks} online on a sortie: 1 through the grace, then linearly up to {@code maxFactor}. */
    public double factor(long ticks) {
        if (!enabled) return 1;
        double minutes = ticks / (double) TICKS_PER_MINUTE;
        if (minutes <= graceMinutes) return 1;
        double ramp = rampMinutes <= 0 ? 1 : Mth.clamp((minutes - graceMinutes) / rampMinutes, 0, 1);
        return 1 + (Math.max(1, maxFactor) - 1) * ramp;
    }

    /** Whether going from {@code before} to {@code after} ticks passes the end of the grace (when the player is told). */
    public boolean graceEnds(long before, long after) {
        long grace = ticks(graceMinutes);
        return enabled && before < grace && after >= grace;
    }

    /** How many pursuits fall due going from {@code before} to {@code after} ticks online (normally 0 or 1). */
    public int pursuitsBetween(long before, long after) {
        if (!enabled || after <= before) return 0;
        return dueBy(after) - dueBy(before);
    }

    /** Pursuits due by {@code ticks} online in all: the first at {@code pursuitAfterMinutes}, then every interval. */
    private int dueBy(long ticks) {
        long first = ticks(pursuitAfterMinutes);
        if (ticks < first) return 0;
        long every = Math.max(1, ticks(pursuitEveryMinutes));
        return (int) Math.min(Integer.MAX_VALUE, (ticks - first) / every + 1);
    }

    private static long ticks(double minutes) {
        return Math.round(minutes * TICKS_PER_MINUTE);
    }
}
