package dev.apoc.facility.land;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;

/**
 * A thin branch of a tree, mostly a dead one: it reaches to each side where there is more of it, a trunk ({@code #minecraft:logs}) or leaves,
 * bends between two of them, and forks into twigs where it ends. Nothing has to hold it up: what is left of a felled tree
 * hangs there as vanilla's does.
 */
public class BranchBlock extends PipeBlock implements SimpleWaterloggedBlock {
    /** On which side it comes out of a trunk. Those are thinner than a block: it goes on to them, through the gap between. */
    public enum Root implements StringRepresentable {
        NONE, NORTH, EAST, SOUTH, WEST;

        static Root of(Direction side) {
            return valueOf(side.name());
        }

        @Nullable Direction side() {
            return this == NONE ? null : Direction.valueOf(name());
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Root> ROOT = EnumProperty.create("root", Root.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public BranchBlock(Properties properties) {
        super(2 / 16f, properties);
        BlockState state = stateDefinition.any().setValue(WATERLOGGED, false).setValue(ROOT, Root.NONE);
        for (BooleanProperty side : PROPERTY_BY_DIRECTION.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends PipeBlock> codec() {
        return MapCodec.unit(this);
    }

    /** Whether it goes on into {@code other}. */
    static boolean joins(BlockState other) {
        return other.getBlock() instanceof BranchBlock || other.is(BlockTags.LOGS) || other.is(BlockTags.LEAVES);
    }

    private static BlockState join(BlockState state, Direction side, BlockState other) {
        state = state.setValue(PROPERTY_BY_DIRECTION.get(side), joins(other));
        if (side.getAxis().isVertical()) return state;
        boolean trunk = other.is(BlockTags.LOGS);
        if (trunk && state.getValue(ROOT) == Root.NONE) return state.setValue(ROOT, Root.of(side));
        return !trunk && state.getValue(ROOT).side() == side ? state.setValue(ROOT, Root.NONE) : state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(pos).getType() == Fluids.WATER);
        for (Direction side : Direction.values()) state = join(state, side, context.getLevel().getBlockState(pos.relative(side)));
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return join(state, direction, neighborState);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState out = state;
        for (Direction side : Direction.Plane.HORIZONTAL) out = out.setValue(PROPERTY_BY_DIRECTION.get(rotation.rotate(side)), state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        Direction root = state.getValue(ROOT).side();
        return root == null ? out : out.setValue(ROOT, Root.of(rotation.rotate(root)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState out = state;
        for (Direction side : Direction.Plane.HORIZONTAL) out = out.setValue(PROPERTY_BY_DIRECTION.get(mirror.mirror(side)), state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        Direction root = state.getValue(ROOT).side();
        return root == null ? out : out.setValue(ROOT, Root.of(mirror.mirror(root)));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    // Dry wood: as vanilla's logs and planks burn.
    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(WATERLOGGED) ? 0 : 20;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(WATERLOGGED) ? 0 : 5;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN, ROOT, WATERLOGGED);
    }
}
