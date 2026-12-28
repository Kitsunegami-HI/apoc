package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.kit.Ice;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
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
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, entity, tool);
        Ice.dugOut(level, pos);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return fills(neighbor);
    }
}
