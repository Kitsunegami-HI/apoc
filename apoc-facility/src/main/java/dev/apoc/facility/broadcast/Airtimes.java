package dev.apoc.facility.broadcast;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import java.util.OptionalLong;
import java.util.SplittableRandom;

/**
 * When a town's loudspeakers say something, from the world's seed, the town and the time alone: nothing has to be kept, and
 * whoever asks gets the same answer. Times are the world's day time, so a night slept through is a night less to be startled in.
 */
final class Airtimes {
    static final int DAY = 24000;
    /** Between two that come unasked there are at least so many ticks. */
    static final int APART = DAY / 2;
    /** None comes unasked so near to what a town has at its hour every day. */
    static final int CLEAR = 1200;

    private Airtimes() {}

    static SplittableRandom dice(long seed, String town, long of) {
        return new SplittableRandom(HashCommon.murmurHash3(HashCommon.murmurHash3(seed ^ town.hashCode() * 0x9E3779B97F4A7C15L) ^ of * 0xC2B2AE3D27D4EB4FL));
    }

    /** The first time of day {@code daily} after {@code from}, up to and with {@code to}. */
    static OptionalLong daily(int daily, long from, long to) {
        long at = Math.floorDiv(from, DAY) * DAY + daily;
        if (at <= from) at += DAY;
        return at <= to ? OptionalLong.of(at) : OptionalLong.empty();
    }

    /**
     * One that comes unasked after {@code from}, up to and with {@code to}. There is one in every {@code days} days, at any
     * moment of them but the last half day: so there is always that much between two.
     *
     * @param hours the times of day to keep clear of
     */
    static OptionalLong unasked(long seed, String town, double days, List<Integer> hours, long from, long to) {
        long window = Math.max(DAY, Math.round(days * DAY));
        for (long n = Math.floorDiv(from, window); n * window <= to; n++) {
            long at = in(seed, town, window, hours, n);
            if (at > from && at <= to) return OptionalLong.of(at);
        }
        return OptionalLong.empty();
    }

    private static long in(long seed, String town, long window, List<Integer> hours, long n) {
        SplittableRandom dice = dice(seed, town, n);
        long at = 0;
        for (int i = 0; i < 32; i++) {
            at = n * window + dice.nextLong(window - APART);
            long hour = Math.floorMod(at, DAY);
            if (hours.stream().noneMatch(h -> Math.abs(hour - h) < CLEAR)) break;
        }
        return at;
    }
}
