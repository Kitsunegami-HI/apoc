package dev.apoc.land.place;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/**
 * The ways that bring one to a place ({@link Place.Lead}) and those between its buildings ({@link Place.Track}). Not walked
 * yet: this says only what {@link Plan} and {@link PlaceStructure} ask for, and answers that there are none.
 */
public final class Track {
    private Track() {}

    /**
     * One lead as it was walked, from the door on.
     *
     * @param line  the middle of it every few blocks, on the ground
     * @param boxes what it takes, in short lengths
     */
    public record Walked(Place.Lead lead, List<BlockPos> line, int length, List<BoundingBox> boxes) {}

    /**
     * One for each lead of {@code place}, be it of no length, in the order of the file. Told by the ground and the seed alone.
     *
     * @param free whether a box is open to it: in the place's own cell, within the chunks its start is seen from, dry of towns, highways, camps, larger places and buildings
     */
    static List<Walked> walk(Place place, Sites.Found site, Ground ground, long dice, Predicate<BoundingBox> free) {
        return List.of();
    }

    /** What they are built of; each is a piece of the place's structure. */
    static List<StructurePiece> pieces(Plan.Placed placed) {
        return List.of();
    }
}
