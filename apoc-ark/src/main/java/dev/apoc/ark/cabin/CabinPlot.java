package dev.apoc.ark.cabin;

import dev.apoc.ark.ArkConfig;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * A player's plot in the cabins' dimension: a square of {@value #PITCH} by {@value #PITCH} blocks on a grid of
 * 32 a row ({@code ArkConfig.Cabins#row}), numbered from 0 (row by row). The room stands in the middle of it, its floor at
 * y {@value #FLOOR_Y}, and grows round the middle of its floor; the floor never moves.
 *
 * <p>The middle of the floor is on a chunk's corner, so a room of any tier, T5 too (27 blocks across with its walls),
 * stays in the four chunks round that corner ({@link #chunks}). Between two rooms there are 62 chunks, more than the
 * farthest anyone sees or keeps running (32): someone in one room never keeps the next one going, so a room runs only
 * while its owner is online and catching up covers just the time it stood still.
 *
 * @param index the plot's number on the grid
 */
public record CabinPlot(int index) {
    /** The side of a plot, in blocks: 64 chunks. */
    public static final int PITCH = 1024;
    /** The height of every room's floor: what stands on it is at this y. */
    public static final int FLOOR_Y = 64;

    public CabinPlot {
        if (index < 0) throw new IllegalArgumentException("plot " + index);
    }

    /** The middle of the floor, where things standing on it are: the room grows round it. */
    public BlockPos centre() {
        ArkConfig.Cabins cabins = ArkConfig.cabins();
        return new BlockPos(cabins.gridX() + Math.floorMod(index, cabins.row()) * PITCH + PITCH / 2, FLOOR_Y,
                cabins.gridZ() + Math.floorDiv(index, cabins.row()) * PITCH + PITCH / 2);
    }

    /** The plot {@code pos} is on, if it is on the grid at all. */
    public static Optional<CabinPlot> at(BlockPos pos) {
        ArkConfig.Cabins cabins = ArkConfig.cabins();
        int col = Math.floorDiv(pos.getX() - cabins.gridX(), PITCH), row = Math.floorDiv(pos.getZ() - cabins.gridZ(), PITCH);
        if (col < 0 || col >= cabins.row() || row < 0 || (long) row * cabins.row() + col > Integer.MAX_VALUE) return Optional.empty();
        return Optional.of(new CabinPlot(row * cabins.row() + col));
    }

    /** The inside of the room at {@code tier}: where things go. */
    public BoundingBox inside(CabinTier tier) {
        BlockPos c = centre();
        int h = tier.half();
        return new BoundingBox(c.getX() - h, FLOOR_Y, c.getZ() - h, c.getX() + h, FLOOR_Y + tier.height() - 1, c.getZ() + h);
    }

    /** The room at {@code tier} with its walls, floor and ceiling. */
    public BoundingBox outside(CabinTier tier) {
        return inside(tier).inflatedBy(1);
    }

    /** The lift in the middle of the south wall, a block above the floor, facing into the room ({@link #LIFT_FACING}). */
    public BlockPos lift(CabinTier tier) {
        BlockPos c = centre();
        return new BlockPos(c.getX(), FLOOR_Y + 1, c.getZ() + tier.half() + 1);
    }

    /** Which way the room's lift faces: north, into the room. */
    public static final Direction LIFT_FACING = Direction.NORTH;

    /** Where someone coming up by the lift stands: on the floor in front of it, facing into the room. */
    public BlockPos door(CabinTier tier) {
        BlockPos c = centre();
        return new BlockPos(c.getX(), FLOOR_Y, c.getZ() + tier.half());
    }

    /** The four chunks round the middle of the floor, which hold the room at any tier. */
    public List<ChunkPos> chunks() {
        BlockPos c = centre();
        int x = c.getX() >> 4, z = c.getZ() >> 4;
        return List.of(new ChunkPos(x - 1, z - 1), new ChunkPos(x, z - 1), new ChunkPos(x - 1, z), new ChunkPos(x, z));
    }
}
