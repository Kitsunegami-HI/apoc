package dev.apoc.land.place;

import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The land made to meet a place: round its buildings it is cut back or banked up, a block of height for each block out
 * ({@link Rims}), with what the land there is of. By the heights the game keeps from before anything was built, and in the
 * chunk being made alone: it comes out the same whichever of two is first. Water, and what is in it, stays.
 */
final class Shaping {
    private Shaping() {}

    static void shape(WorldGenLevel level, Plan.Placed placed, BoundingBox chunk) {
        Contour contour = placed.contour();
        int bank = contour.bank();
        BoundingBox box = placed.box();
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), box.minX() - bank); x <= Math.min(chunk.maxX(), box.maxX() + bank); x++) for (int z = Math.max(chunk.minZ(), box.minZ() - bank); z <= Math.min(chunk.maxZ(), box.maxZ() + bank); z++) {
            // On its ways that is done, and they lie there.
            if (contour.rims().holds(x, z) || contour.trodden(x, z)) continue;
            int top = GroundFeature.top(level, x, z), to = contour.top(x, z, top);
            if (to != Contour.NONE && level.getFluidState(at.set(x, top + 1, z)).isEmpty()) meet(level, looks, contour, at, x, z, top, to);
        }
    }

    /**
     * Banks a column that is {@code top} high up or cuts it down {@code to} that. The steps this makes, and those that were there, have
     * on their edges what the land has where it is steep: so they are not bare.
     */
    static void meet(WorldGenLevel level, Look.Here looks, Contour contour, BlockPos.MutableBlockPos at, int x, int z, int top, int to) {
        boolean edge = edge(level, contour, x, z, to);
        if (to != top || edge) meet(level, looks, at, x, z, top, to, edge);
    }

    static void meet(WorldGenLevel level, Look.Here looks, BlockPos.MutableBlockPos at, int x, int z, int top, int to, boolean edge) {
        Look look = looks.at(x, top, z);
        // Land that is not ours is made of what it is made of.
        BlockState on = level.getBlockState(at.set(x, top, z)), under = level.getBlockState(at.set(x, top - 1, z));
        for (int y = top; y > to; y--) level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int y = top + 1; y < to; y++) level.setBlock(at.set(x, y, z), look != null ? look.ground().under() : under, Block.UPDATE_CLIENTS);
        if (look != null) GroundFeature.cut(level, look.ground(), at, x, to, z, edge);
        else level.setBlock(at.set(x, to, z), on, Block.UPDATE_CLIENTS);
    }

    /** Whether the land beside a column {@code y} high will be lower once the place is there. */
    private static boolean edge(WorldGenLevel level, Contour contour, int x, int z, int y) {
        for (Direction way : Direction.Plane.HORIZONTAL) {
            int bx = x + way.getStepX(), bz = z + way.getStepZ(), beside = contour.top(bx, bz, GroundFeature.height(level, bx, bz) - 1);
            if (beside != Contour.NONE && beside < y) return true;
        }
        return false;
    }
}
