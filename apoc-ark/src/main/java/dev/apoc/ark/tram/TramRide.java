package dev.apoc.ark.tram;

/**
 * How a tram goes along its track, in blocks and ticks: it gets up to {@link #PACE} and comes down from it evenly. Arithmetic
 * alone.
 */
final class TramRide {
    /** Blocks a tick at full speed, and by how much that changes in one. */
    static final double PACE = 0.45, GAINS = 0.006;
    /** How far it goes, and for how long, until it is at full speed, or from there to rest. */
    private static final double TO_REST = PACE * PACE / (2 * GAINS), TICKS_TO_REST = PACE / GAINS;

    private TramRide() {}

    /** How many ticks it takes to come to rest from {@code from} blocks off at full speed, or, closer than it can stop from that, at what it can. */
    static double ticks(double from) {
        return from <= TO_REST ? Math.sqrt(2 * from / GAINS) : TICKS_TO_REST + (from - TO_REST) / PACE;
    }

    /** How far it has still to go, {@code left} ticks before it is at rest. */
    static double off(double left) {
        if (left <= 0) return 0;
        return left <= TICKS_TO_REST ? GAINS * left * left / 2 : TO_REST + (left - TICKS_TO_REST) * PACE;
    }

    /** How far it has got, {@code gone} ticks after it set off: the same the other way round. */
    static double on(double gone) {
        return off(gone);
    }
}
