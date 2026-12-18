package dev.apoc.companion.ragdoll;

import java.util.List;

/**
 * The ground a ragdoll lies on, as boxes in the solver's frame (model units, 32 a block). The game's reads the blocks'
 * collision shapes; tests give fixed scenes.
 */
public interface Terrain {
    /** The boxes that may touch what lies within {@code min}–{@code max}; the same boxes, in the same order, while nothing there changes. */
    List<Box> around(double[] min, double[] max);

    /** A fixed list of boxes, whatever is asked: the lead's test scenes. */
    static Terrain of(List<Box> boxes) {
        List<Box> fixed = List.copyOf(boxes);
        return (min, max) -> fixed;
    }
}
