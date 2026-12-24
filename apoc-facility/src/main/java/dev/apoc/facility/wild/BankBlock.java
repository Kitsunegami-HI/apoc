package dev.apoc.facility.wild;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.VoxelShapes;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Earth that has slid down against a step of one, so that a slope is a slope: as high as its block where it leans on the
 * step, nothing at its foot. One walks up it without a jump: what one bumps into is 4/16 and then 12/16 high, so that from each
 * bank to the next, where one lies right behind the other a block higher, it is half a block as well. (With 5 and 10 it would be
 * 11/16 there, more than anybody steps; mobs would stand before it for good.)
 *
 * <p>It is drawn, as all is, with its front to the north. The front is its low side: {@link #FACING} is the way down.
 * <ul>
 * <li>{@code straight} leans on the block behind it: facing north, on the one to the south.
 * <li>{@code inner} lies in a corner, on two of them: behind it and on its right as it looks, facing north to the south and
 * to the east.
 * <li>{@code outer} goes round a corner and leans on the one that is behind it on the right alone: facing north, to the
 * south-east.
 * </ul>
 * So its corner is the way {@code facing.getOpposite()} and {@code facing.getClockWise()} lead together.
 */
public class BankBlock extends HorizontalDirectionalBlock {
    public enum Shape implements StringRepresentable {
        STRAIGHT, INNER, OUTER;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);

    private static final Map<Shape, Map<Direction, VoxelShape>> BODIES = new EnumMap<>(Map.of(
            Shape.STRAIGHT, turned(Shapes.or(Block.box(0, 0, 0, 16, 4, 8), Block.box(0, 0, 8, 16, 12, 16))),
            Shape.INNER, turned(Shapes.or(Block.box(0, 0, 0, 8, 4, 8), Block.box(0, 0, 8, 16, 12, 16), Block.box(8, 0, 0, 16, 12, 8))),
            Shape.OUTER, turned(Shapes.or(Block.box(8, 0, 0, 16, 4, 8), Block.box(0, 0, 8, 8, 4, 16), Block.box(8, 0, 8, 16, 12, 16)))));

    private static Map<Direction, VoxelShape> turned(VoxelShape north) {
        Map<Direction, VoxelShape> out = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) out.put(facing, VoxelShapes.rotateHorizontal(north, facing).optimize());
        return out;
    }

    public BankBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHAPE, Shape.STRAIGHT));
    }

    /** Nothing makes these from data; this only says what they are. */
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODIES.get(state.getValue(SHAPE)).get(state.getValue(FACING));
    }

    /** Its foot is towards whoever puts it down. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return type == PathComputationType.LAND;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return !level.isEmptyBlock(pos.below());
    }

    /** It goes with the ground under it. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** One with a corner is no image of itself: in a mirror its two sides change places. */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction facing = state.getValue(FACING), behind = mirror.mirror(facing.getOpposite());
        if (state.getValue(SHAPE) == Shape.STRAIGHT || mirror == Mirror.NONE) return state.setValue(FACING, behind.getOpposite());
        Direction beside = mirror.mirror(facing.getClockWise());
        return state.setValue(FACING, behind.getCounterClockWise() == beside ? behind.getOpposite() : beside.getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE);
    }
}
