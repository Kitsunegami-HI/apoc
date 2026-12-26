package dev.apoc.instance.check;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The bounds of a building, and what is in them: places count from its lowest corner on.
 *
 * @param foot the height of that corner among {@code blocks}, where it is at x 0, z 0
 */
record Inside(BlockGetter blocks, int foot, int wide, int high, int deep) {
    BlockState state(int x, int y, int z) {
        return blocks.getBlockState(at(x, y, z));
    }

    BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y + foot, z);
    }
}
