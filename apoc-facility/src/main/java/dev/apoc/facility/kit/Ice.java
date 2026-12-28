package dev.apoc.facility.kit;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** What all ice of ours that lies on water has in common. */
public final class Ice {
    private Ice() {}

    /**
     * Fills the hole a player dug at {@code pos} with water, if there is water under it: to the rim, as with the game's ice, or
     * whoever dives through his own hole could not climb out of it again. Ice on anything else, on land or in a bath, leaves nothing.
     */
    public static void dugOut(Level level, BlockPos pos) {
        if (level.getFluidState(pos.below()).is(FluidTags.WATER)) level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
    }
}
