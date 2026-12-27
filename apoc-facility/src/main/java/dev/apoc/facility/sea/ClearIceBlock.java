package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Black ice: as clear as a window. It runs on without a seam round the lanterns that froze into it ({@link FloatLanternBlock}). */
public class ClearIceBlock extends TransparentBlock {
    public ClearIceBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends TransparentBlock> codec() {
        return MapCodec.unit(this);
    }

    /** Whether {@code state} is black ice from side to side of its block. */
    static boolean fills(BlockState state) {
        return state.getBlock() instanceof ClearIceBlock || state.getBlock() instanceof FloatLanternBlock && state.getValue(FloatLanternBlock.FROZEN);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return fills(neighbor);
    }
}
