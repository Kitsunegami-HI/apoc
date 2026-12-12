package dev.apoc.ark.cabin;

import java.util.Optional;

/**
 * How big a cabin is (design doc: ark, personal cabins): inside, square, so many blocks across and high, and how many
 * entities it holds. A cabin grows a tier at a time, round the middle of its floor. T4 and T5 come with M5: they are
 * here so that the grid leaves room for them, but nothing grows past {@link #TOP} yet.
 */
public enum CabinTier {
    T1(7, 5, 8),
    T2(9, 6, 12),
    T3(13, 7, 16),
    T4(17, 8, 24),
    T5(25, 10, 32);

    /** The highest tier a cabin grows to for now (T4 and T5 are M5's). */
    public static final CabinTier TOP = T3;

    private final int width, height, cap;

    CabinTier(int width, int height, int cap) {
        this.width = width;
        this.height = height;
        this.cap = cap;
    }

    /** 1 for T1. */
    public int number() {
        return ordinal() + 1;
    }

    /** Blocks across inside, both ways. */
    public int width() {
        return width;
    }

    /** Blocks from the floor to the ceiling inside. */
    public int height() {
        return height;
    }

    /** How many entities (not players, dropped items, XP or projectiles) it holds. */
    public int cap() {
        return cap;
    }

    /** Blocks from the middle of the floor to the inside of a wall. */
    public int half() {
        return width / 2;
    }

    /** The tier it grows to next; empty at {@link #TOP}. */
    public Optional<CabinTier> next() {
        return this == TOP || ordinal() + 1 >= values().length ? Optional.empty() : Optional.of(values()[ordinal() + 1]);
    }

    /** Tier {@code number} (1 for T1); empty if there is none. */
    public static Optional<CabinTier> of(int number) {
        return number < 1 || number > values().length ? Optional.empty() : Optional.of(values()[number - 1]);
    }
}
