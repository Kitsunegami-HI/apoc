package dev.apoc.land.look;

import dev.apoc.land.place.Contour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How high the land is in a chunk being made and right beside it, once all is built and all trees stand there. In the chunk it
 * is as it lies. Beyond its border it may be made already or not: there it is what the game's own heights from before anything
 * was built say, and what the plan of the wild makes of them; what lies there now is not looked at, or land that is cut to meet a
 * place would be cut twice ({@code Rims.met}). So it is the same whichever of two chunks is first.
 */
final class Relief {
    /** What is no dry land of nature's, or nobody can tell: water, a building, a town, a highway, land that another mod's building has shaped. */
    private static final int NONE = Contour.NONE;

    private final WorldGenLevel level;
    private final ChunkPos chunk;
    private final Built built;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    /** The highest block of the ground in the chunk and a column round it. */
    private final int[][] tops = new int[18][18];

    /** @param strewn whose ground is its own: nothing keeps to the steps it makes */
    Relief(WorldGenLevel level, ChunkPos chunk, Built built, Strewn strewn) {
        this.level = level;
        this.chunk = chunk;
        this.built = built;
        for (int i = 0; i < 18; i++) for (int k = 0; k < 18; k++) {
            int x = chunk.getMinBlockX() - 1 + i, z = chunk.getMinBlockZ() - 1 + k;
            tops[i][k] = strewn.takes(x, z) ? NONE : top(x, z);
        }
    }

    /** Whether a column of the chunk lies so on the steps of the land. */
    boolean is(Look.Step step, int x, int z) {
        if (step == Look.Step.ANYWHERE) return true;
        int i = x - chunk.getMinBlockX() + 1, k = z - chunk.getMinBlockZ() + 1;
        if (tops[i][k] == NONE) return false;
        for (Direction way : Direction.Plane.HORIZONTAL) {
            int beside = tops[i + way.getStepX()][k + way.getStepZ()];
            if (beside != NONE && (step == Look.Step.FOOT ? beside > tops[i][k] : beside < tops[i][k])) return true;
        }
        return false;
    }

    private int top(int x, int z) {
        if (x >> 4 == chunk.x && z >> 4 == chunk.z) {
            int y = down(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
            BlockState top = level.getBlockState(at.set(x, y, z));
            return top.is(Built.NATURAL) && top.isCollisionShapeFullBlock(level, at) || built.stair(x, z) ? dry(x, y, z) : NONE;
        }
        return told(level, built, x, z);
    }

    /** The highest block of the land there by what is known of it beforehand: the same whatever has been made. */
    static int told(WorldGenLevel level, Built built, int x, int z) {
        ChunkPos its = new ChunkPos(x >> 4, z >> 4);
        if (built.town(its) || built.road(its)) return NONE;
        int y = GroundFeature.height(level, x, z) - 1;
        if (built.shaped(x, y, z) || !level.getFluidState(new BlockPos(x, y + 1, z)).isEmpty()) return NONE;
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
