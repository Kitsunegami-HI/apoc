package dev.apoc.land.look;

import dev.apoc.land.place.Contour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How high the land is in a chunk being made and right beside it, once all is built there. In the chunk it is as it lies. Beyond
 * its border it may be made already or not: there it is what the game's own heights from before anything was built say, and
 * what the plan of the wild makes of them. So it is the same whichever of two chunks is first.
 */
final class Relief {
    /** What is no dry land of nature's, or nobody can tell: water, a building, a town, a highway, land that another mod's building has shaped. */
    static final int NONE = Contour.NONE;

    private final WorldGenLevel level;
    private final ChunkPos chunk;
    private final Built built;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    Relief(WorldGenLevel level, ChunkPos chunk, Built built) {
        this.level = level;
        this.chunk = chunk;
        this.built = built;
    }

    /** The highest block of the ground, or {@link #NONE}. */
    int top(int x, int z) {
        if (x >> 4 == chunk.x && z >> 4 == chunk.z) {
            int y = down(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
            BlockState top = level.getBlockState(at.set(x, y, z));
            return top.is(Built.NATURAL) && top.isCollisionShapeFullBlock(level, at) ? dry(x, y, z) : NONE;
        }
        ChunkPos its = new ChunkPos(x >> 4, z >> 4);
        if (built.town(its) || built.road(its)) return NONE;
        int y = down(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
        if (built.shaped(x, y, z) || dry(x, y, z) == NONE) return NONE;
        for (Contour place : built.places()) if (y != NONE) y = place.top(x, z, y);
        return y;
    }

    private int dry(int x, int y, int z) {
        return level.getFluidState(at.set(x, y + 1, z)).isEmpty() ? y : NONE;
    }

    /** Under trees and what one walks through. */
    private int down(int x, int y, int z) {
        for (BlockState there = level.getBlockState(at.set(x, y, z)); y > level.getMinBuildHeight() && (there.is(Trees.TREES) || !there.blocksMotion() && there.getFluidState().isEmpty()); there = level.getBlockState(at.set(x, y, z))) y--;
        return y;
    }
}
