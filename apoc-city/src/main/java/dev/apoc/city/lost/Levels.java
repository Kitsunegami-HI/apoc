package dev.apoc.city.lost;

import java.util.function.IntBinaryOperator;

/**
 * How high each lot of a town lies, in levels of six blocks. The Lost Cities takes the height of the land there, whatever
 * it is next door, so that a town on a mountain has walls of eight levels across it. Here two lots side by side are at
 * most {@link #STEP} levels apart: where the land is steeper the upper lots are cut into it and the lower ones raised,
 * half and half. Land that rises no faster is followed as it is.
 */
public final class Levels {
    /** The most levels between two lots side by side. */
    public static final int STEP = 2;
    /** The highest level there is, and how many lots away the land can be and still matter. */
    private static final int TOP = 8, FAR = (TOP - 1) / STEP;

    private Levels() {}

    /** The level of a lot, from those the land alone would give ({@code land}: of a chunk's x and z). */
    public static int eased(IntBinaryOperator land, int x, int z) {
        int low = TOP, high = 0;
        for (int dx = -FAR; dx <= FAR; dx++) for (int dz = -FAR; dz <= FAR; dz++) {
            int level = land.applyAsInt(x + dx, z + dz), away = STEP * Math.max(Math.abs(dx), Math.abs(dz));
            low = Math.min(low, level + away);
            high = Math.max(high, level - away);
        }
        return (low + high) / 2;
    }
}
