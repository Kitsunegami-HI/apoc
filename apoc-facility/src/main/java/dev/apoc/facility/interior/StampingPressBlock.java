package dev.apoc.facility.interior;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.Look;
import javax.annotation.Nullable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A press, which is off, on or broken as any machine, and one of three that do not look alike: they stand in rows. */
public class StampingPressBlock extends BigBlock {
    private static final Look<Integer> MAKE = Look.VARIANT3;

    public StampingPressBlock(String id, int width, int height, int depth, Properties properties) {
        super(id, width, height, depth, Look.MACHINE_STATE, properties);
        registerDefaultState(defaultBlockState().setValue(MAKE.property(), MAKE.usual()));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : MAKE.at(context.getClickedPos(), state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(MAKE.property());
    }
}
