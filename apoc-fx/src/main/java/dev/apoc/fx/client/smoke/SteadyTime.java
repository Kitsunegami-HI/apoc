package dev.apoc.fx.client.smoke;

/**
 * The world time smoke is drawn at. The client counts world time on by itself and the server sets it back when it runs
 * slow (each second): smoke then stands still until it catches up, instead of jumping back.
 */
final class SteadyTime {
    /** A set-back longer than this is not lag (a new world): the smoke goes by the new time at once. */
    private static final long LONGEST_HOLD = 60;

    private long tick = Long.MIN_VALUE;
    private float partial;

    /** The world's time is {@code now} and {@code part} of a tick. */
    void read(long now, float part) {
        boolean back = tick != Long.MIN_VALUE && (now < tick || now == tick && part < partial);
        if (back && tick - now <= LONGEST_HOLD) return;
        tick = now;
        partial = part;
    }

    void reset() {
        tick = Long.MIN_VALUE;
    }

    /** The world time in ticks, for what goes by that alone; see {@link #since} for an age. */
    double now() {
        return tick + (double) partial;
    }

    /** Ticks since {@code start}, in whole ticks first: a long plus a float is worked out in floats, 8 ticks apart by day 39. */
    double since(long start) {
        return since(tick, partial, start);
    }

    static double since(long tick, float partial, long start) {
        return (tick - start) + (double) partial;
    }
}
