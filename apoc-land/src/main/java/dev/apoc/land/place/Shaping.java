package dev.apoc.land.place;

import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import net.minecraft.core.BlockPos;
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
        Rims rims = placed.rims();
        int bank = placed.site().bank();
        BoundingBox box = placed.box();
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), box.minX() - bank); x <= Math.min(chunk.maxX(), box.maxX() + bank); x++) for (int z = Math.max(chunk.minZ(), box.minZ() - bank); z <= Math.min(chunk.maxZ(), box.maxZ() + bank); z++) {
            if (rims.holds(x, z)) continue;
            int[] range = rims.range(x, z, bank);
            if (range != null) meet(level, looks, at, x, z, range[0], range[1]);
        }
    }

    /** Banks a column up to {@code low} or cuts it down to {@code high}. */
    private static void meet(WorldGenLevel level, Look.Here looks, BlockPos.MutableBlockPos at, int x, int z, int low, int high) {
        int top = GroundFeature.top(level, x, z);
        if (top >= low && top <= high || !level.getFluidState(at.set(x, top + 1, z)).isEmpty()) return;
        Look look = looks.at(x, top, z);
        // Land that is not ours is made of what it is made of.
        BlockState on = level.getBlockState(at.set(x, top, z)), under = level.getBlockState(at.set(x, top - 1, z));
        for (int y = top; y > high; y--) level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int y = top + 1; y < low; y++) level.setBlock(at.set(x, y, z), look != null ? look.ground().under() : under, Block.UPDATE_CLIENTS);
        int to = Math.clamp(top, low, high);
        if (look != null) GroundFeature.lay(level, look.ground(), at, x, to, z, to - look.ground().depth());
        else level.setBlock(at.set(x, to, z), on, Block.UPDATE_CLIENTS);
    }
}
