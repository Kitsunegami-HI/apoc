package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** A fluted shaft with a gold collar at each exposed end of a run of aligned pillars. */
public final class ArkPillarBlock extends RotatedPillarBlock {
    public static final MapCodec<ArkPillarBlock> CODEC = simpleCodec(ArkPillarBlock::new);
    public static final BooleanProperty NEGATIVE_END = BooleanProperty.create("negative_end");
    public static final BooleanProperty POSITIVE_END = BooleanProperty.create("positive_end");

    public ArkPillarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(NEGATIVE_END, true).setValue(POSITIVE_END, true));
    }

    @Override
    public MapCodec<ArkPillarBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NEGATIVE_END, POSITIVE_END);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withEnds(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        // Recheck both ends so even a side update refreshes pillars loaded from older saves.
        return withEnds(state, level, pos);
    }

    private BlockState withEnds(BlockState state, BlockGetter level, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        return state.setValue(NEGATIVE_END, isEnd(level.getBlockState(pos.relative(axis, -1)), axis))
                .setValue(POSITIVE_END, isEnd(level.getBlockState(pos.relative(axis, 1)), axis));
    }

    private boolean isEnd(BlockState neighbour, Direction.Axis axis) {
        return !neighbour.is(this) || neighbour.getValue(AXIS) != axis;
    }

    private static Direction positiveDirection(BlockState state) {
        return Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return orient(state, rotation.rotate(positiveDirection(state)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return orient(state, mirror.mirror(positiveDirection(state)));
    }

    private static BlockState orient(BlockState state, Direction positive) {
        BlockState turned = state.setValue(AXIS, positive.getAxis());
        if (positive.getAxisDirection() == Direction.AxisDirection.POSITIVE) return turned;
        return turned.setValue(NEGATIVE_END, state.getValue(POSITIVE_END)).setValue(POSITIVE_END, state.getValue(NEGATIVE_END));
    }
}
