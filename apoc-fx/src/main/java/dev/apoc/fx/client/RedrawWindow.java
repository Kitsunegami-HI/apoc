package dev.apoc.fx.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * The timing of {@link SectionRedraw}, on its own so it can be tested: for {@code noting} ticks after the level changes
 * (or every chunk is rebuilt) the sections whose blocks change are noted, and {@code after} ticks later they are handed
 * back, once, to be drawn again. The wait lets the last of them finish the build that may have missed the change.
 */
final class RedrawWindow {
    private static final long[] NONE = {};
    private final int noting, after;
    private final LongOpenHashSet noted = new LongOpenHashSet();
    /** Ticks until the noted sections are handed back; 0 when nothing is going on. */
    private int left;

    RedrawWindow(int noting, int after) {
        this.noting = noting;
        this.after = after;
    }

    /** Another level: what was noted in the last one is forgotten. */
    void open() {
        noted.clear();
        left = noting + after;
    }

    /** Every chunk is being rebuilt: the time starts over, with what is already noted. */
    void restart() {
        left = noting + after;
    }

    void close() {
        noted.clear();
        left = 0;
    }

    boolean noting() {
        return left > after;
    }

    void note(long section) {
        if (noting()) noted.add(section);
    }

    /** A tick goes by with the world showing: the sections to draw again now (none, on most ticks). */
    long[] tick() {
        if (left <= 0 || --left > 0 || noted.isEmpty()) return NONE;
        long[] out = noted.toLongArray();
        noted.clear();
        return out;
    }
}
