package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The shopkeeper's loud yellow kei truck, its cargo box opened on the left side as a street stall: one block, three cells
 * wide, five high and seven long, each cell a block of its own that shows its piece of the model (drawn by
 * {@code tools/art/apoc_art/senryou.py}) and has its piece of the body to bump into. Taking out any cell takes the whole
 * truck; the stall's fixtures, blocks of their own, stay.
 *
 * <p>Cells: x across to the truck's right, y up, z back from the nose; {@code part} is x + 3 * (y + 5 * z). The nose faces
 * {@link #FACING}, so facing north the truck runs south from its nose and east from its left side, which is the shop
 * side. Not every cell is the truck's: the fixtures stand in some (the maneki-neko, the noren, the lanterns), and the
 * aisle behind the counter, where the shopkeeper stands, is open. A structure with the truck in it may be turned, not
 * mirrored: a mirrored truck would need mirrored models.
 */
public final class SenryouTruckBlock extends Block {
    public static final MapCodec<SenryouTruckBlock> CODEC = simpleCodec(SenryouTruckBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int WIDTH = 3, HEIGHT = 5, LENGTH = 7;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, WIDTH * HEIGHT * LENGTH - 1);
    /**
     * The body to bump into, in the truck's own pixels (x 0 .. 48 from its left, y up from the ground, z 0 .. 112 from
     * the nose), as the model has it but plainer. No box fills a cell whole, so no cell darkens its neighbours' corners.
     */
    private static final List<AABB> BODY = List.of(
            new AABB(1, 0, 3, 47, 12, 110),         // wheels, frame, the box's floor
            new AABB(3, 4, 0, 45, 27, 3),           // bumper and bull bar
            new AABB(2, 8, 3, 46, 46, 30),          // the cab
            new AABB(4, 46, 6, 44, 54, 30),         // its rack, lamps, the bag on it
            new AABB(0, 12, 30, 48, 64, 33),        // the box's front wall
            new AABB(0, 12, 108, 48, 64, 112),      // its back wall and the bumper
            new AABB(34, 12, 33, 48, 62, 108),      // the right wall and the shelves on it
            new AABB(0, 12, 33, 16, 24, 108),       // under the counter, the counter
            new AABB(0, 24, 33, 3, 62, 36),         // the opening's posts
            new AABB(0, 24, 105, 3, 62, 108),
            new AABB(0, 62, 31, 48, 64, 110),       // the roof
            new AABB(1, 64, 34, 47, 72, 108));      // the rack on it and its load

    private final Map<BlockState, VoxelShape> shapes = new IdentityHashMap<>();

    public SenryouTruckBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0));
        for (BlockState state : stateDefinition.getPossibleStates()) shapes.put(state, shape(state));
    }

    @Override
    protected MapCodec<SenryouTruckBlock> codec() {
        return CODEC;
    }

    /** The cell's piece of the body, turned to its facing. */
    private static VoxelShape shape(BlockState state) {
        int part = state.getValue(PART);
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        VoxelShape north = Shapes.empty();
        for (AABB box : BODY) {
            double x0 = Math.max(box.minX, 16 * x), x1 = Math.min(box.maxX, 16 * x + 16);
            double y0 = Math.max(box.minY, 16 * y), y1 = Math.min(box.maxY, 16 * y + 16);
            double z0 = Math.max(box.minZ, 16 * z), z1 = Math.min(box.maxZ, 16 * z + 16);
            if (x0 < x1 && y0 < y1 && z0 < z1) {
                north = Shapes.or(north, Block.box(x0 - 16 * x, y0 - 16 * y, z0 - 16 * z, x1 - 16 * x, y1 - 16 * y, z1 - 16 * z));
            }
        }
        return FixtureShapes.turned(north.optimize(), state.getValue(FACING));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state);
    }

    /** Where the cell {@code part} of a truck whose nose-left-bottom cell is at {@code origin} stands. */
    public static BlockPos cell(BlockPos origin, Direction facing, int part) {
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        return origin.relative(facing.getClockWise(), x).above(y).relative(facing.getOpposite(), z);
    }

    /** The nose-left-bottom cell of the truck the cell at {@code pos} ({@code state}) is part of. */
    public static BlockPos origin(BlockPos pos, BlockState state) {
        int part = state.getValue(PART);
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        Direction facing = state.getValue(FACING);
        return pos.relative(facing.getCounterClockWise(), x).below(y).relative(facing, z);
    }

    private boolean isCell(BlockState state, Direction facing, int part) {
        return state.is(this) && state.getValue(FACING) == facing && state.getValue(PART) == part;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction facing = state.getValue(FACING);
            BlockPos origin = origin(pos, state);
            for (int part = 0; part < WIDTH * HEIGHT * LENGTH; part++) {
                BlockPos at = cell(origin, facing, part);
                if (!at.equals(pos) && isCell(level.getBlockState(at), facing, part)) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** A mirror turns the truck round as it does its nose and swaps its sides' cells, so the truck stays whole. */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        int part = state.getValue(PART);
        int x = part % WIDTH, rest = part / WIDTH;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(PART, WIDTH - 1 - x + WIDTH * rest);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }
}
