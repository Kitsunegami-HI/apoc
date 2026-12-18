package dev.apoc.companion.room;

/**
 * What a room's flood fill reads of the world, cell by cell, so that it can be tested without one ({@link RoomFill}). A
 * cell is a block space; feet stand in it, the head in the one above.
 */
public interface Cells {
    /** What is in a cell, as far as moving through it goes. */
    enum Kind {
        /** Nothing to stop one: air, a plant, a carpet. */
        OPEN,
        /** A door, trapdoor or gate: an opening, never walked through by the fill. */
        DOOR,
        /** A low step one walks up onto: a slab, stairs. */
        STEP,
        /** Something one cannot stand in: a block, a fence, a wall, a liquid one does not wade. */
        SOLID
    }

    Kind at(int x, int y, int z);

    /** Whether the cell is loaded at all: the fill does not reach past what is. */
    default boolean loaded(int x, int y, int z) {
        return true;
    }
}
