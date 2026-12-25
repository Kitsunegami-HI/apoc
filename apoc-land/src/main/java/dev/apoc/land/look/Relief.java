package dev.apoc.land.look;

import dev.apoc.land.place.Contour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How high the land is in a chunk being made and round it, once all is built and all trees stand there. In the chunk it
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
    /** So many columns round the chunk are looked at. */
    private static final int ROUND = 2;
    /** The highest block of the ground in the chunk and round it. */
    private final int[][] tops = new int[16 + 2 * ROUND][16 + 2 * ROUND];

    /** @param strewn whose ground is its own: nothing keeps to the steps it makes */
    Relief(WorldGenLevel level, ChunkPos chunk, Built built, Strewn strewn) {
        this.level = level;
        this.chunk = chunk;
        this.built = built;
        for (int i = 0; i < tops.length; i++) for (int k = 0; k < tops.length; k++) {
            int x = chunk.getMinBlockX() - ROUND + i, z = chunk.getMinBlockZ() - ROUND + k;
            tops[i][k] = strewn.takes(x, z) ? NONE : top(x, z);
        }
    }

    /** Whether a column of the chunk lies so on the steps of the land. */
    boolean is(Look.Step step, int x, int z) {
        if (step == Look.Step.ANYWHERE) return true;
        int i = x - chunk.getMinBlockX() + ROUND, k = z - chunk.getMinBlockZ() + ROUND;
        if (tops[i][k] == NONE) return false;
        for (Direction way : Direction.Plane.HORIZONTAL) {
            int beside = tops[i + way.getStepX()][k + way.getStepZ()];
            if (beside != NONE && (step == Look.Step.FOOT ? beside > tops[i][k] : beside < tops[i][k])) return true;
        }
        return false;
    }

    /** How near a step up a column of the chunk lies: 2 right at its foot, 1 a block out from there or in its corner, 0 further off. */
    int foot(int x, int z) {
        if (is(Look.Step.FOOT, x, z)) return 2;
        int i = x - chunk.getMinBlockX() + ROUND, k = z - chunk.getMinBlockZ() + ROUND, here = tops[i][k];
        if (here == NONE) return 0;
        for (int dx = -ROUND; dx <= ROUND; dx++) for (int dz = -ROUND; dz <= ROUND; dz++) {
            // Not over a hollow between.
            if (Math.abs(dx) + Math.abs(dz) == 2 && tops[i + dx][k + dz] > here && tops[i + dx / 2][k + dz / 2] >= here) return 1;
        }
        return 0;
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
