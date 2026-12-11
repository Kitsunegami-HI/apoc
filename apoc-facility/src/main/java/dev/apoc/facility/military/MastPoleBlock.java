package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One length of a light mast's pole; the lowest stands on a footing. */
public class MastPoleBlock extends HorizontalPropBlock {
    public static final MapCodec<MastPoleBlock> CODEC = simpleCodec(MastPoleBlock::new);
    /** Whether it is the lowest. */
    public static final BooleanProperty FOOT = BooleanProperty.create("foot");
    private static final VoxelShape FOOTING = Shapes.or(ShapePreset.ANTENNA.shape(Direction.NORTH), Block.box(1.5, 0, 1.5, 14.5, 4, 14.5));

    public MastPoleBlock(Properties properties) {
        super(ShapePreset.ANTENNA, properties);
        registerDefaultState(defaultBlockState().setValue(FOOT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FOOT) ? FOOTING : super.getShape(state, level, pos, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FOOT, !context.getLevel().getBlockState(context.getClickedPos().below()).is(this));
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockState now = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        return direction == Direction.DOWN && now.is(this) ? now.setValue(FOOT, !neighborState.is(this)) : now;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FOOT);
    }
}
