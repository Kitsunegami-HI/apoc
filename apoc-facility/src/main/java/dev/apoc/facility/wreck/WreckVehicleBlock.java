package dev.apoc.facility.wreck;

import dev.apoc.facility.VoxelShapes;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
 * A wrecked vehicle as big as the real one. One item puts up every cell of it; each cell is a block of its own that shows
 * its piece of the model and has its piece of the body to bump into. Taking out any cell takes the whole vehicle, and
 * nothing drops. Whatever else is of several cells is one of these too ({@link dev.apoc.facility.kit.BigBlock}).
 *
 * <p>Cells: x across to the vehicle's right, y up, z back from the nose; {@code part} is x + width * (y + height * z). The
 * nose faces {@link #FACING}, so facing north the vehicle runs south from its nose and east from its left side. Its body is
 * given as boxes in its own pixels, in the same frame (x 0 .. 16 * width, z 0 .. 16 * length).
 */
public abstract class WreckVehicleBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final int width, height, length;
    private final Map<BlockState, VoxelShape> shapes = new IdentityHashMap<>();

    protected WreckVehicleBlock(int width, int height, int length, List<AABB> body, Properties properties) {
        super(properties);
        this.width = width;
        this.height = height;
        this.length = length;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(part(), 0));
        for (BlockState state : stateDefinition.getPossibleStates()) shapes.put(state, shape(state, body));
    }

    /** The cell property, 0 .. width * height * length - 1: a static constant, as it is asked for while the block is made. */
    protected abstract IntegerProperty part();

    public int cells() {
        return width * height * length;
    }

    private VoxelShape shape(BlockState state, List<AABB> body) {
        int part = state.getValue(part());
        int x = part % width, y = part / width % height, z = part / (width * height);
        VoxelShape north = Shapes.empty();
        for (AABB box : body) {
            double x0 = Math.max(box.minX, 16 * x), x1 = Math.min(box.maxX, 16 * x + 16);
            double y0 = Math.max(box.minY, 16 * y), y1 = Math.min(box.maxY, 16 * y + 16);
            double z0 = Math.max(box.minZ, 16 * z), z1 = Math.min(box.maxZ, 16 * z + 16);
            if (x0 < x1 && y0 < y1 && z0 < z1) {
                north = Shapes.or(north, Block.box(x0 - 16 * x, y0 - 16 * y, z0 - 16 * z, x1 - 16 * x, y1 - 16 * y, z1 - 16 * z));
            }
        }
        return VoxelShapes.rotateHorizontal(north.optimize(), state.getValue(FACING));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state);
    }

    /** The piece of the body that is in the cell {@code state}. */
    protected VoxelShape shape(BlockState state) {
        return shapes.get(state);
    }

    /** The cell {@code state} as it is to stand at {@code cell}. */
    protected BlockState inCell(Level level, BlockPos cell, BlockState state) {
        return state;
    }

    /** Where the cell {@code part} of a vehicle whose nose-left-bottom cell is at {@code origin} stands. */
    public BlockPos cell(BlockPos origin, Direction facing, int part) {
        int x = part % width, y = part / width % height, z = part / (width * height);
        return origin.relative(facing.getClockWise(), x).above(y).relative(facing.getOpposite(), z);
    }

    /** The nose-left-bottom cell of the vehicle the cell at {@code pos} ({@code state}) is part of. */
    public BlockPos origin(BlockPos pos, BlockState state) {
        int part = state.getValue(part());
        int x = part % width, y = part / width % height, z = part / (width * height);
        Direction facing = state.getValue(FACING);
        return pos.relative(facing.getCounterClockWise(), x).below(y).relative(facing, z);
    }

    private boolean isCell(BlockState state, Direction facing, int part) {
        return state.is(this) && state.getValue(FACING) == facing && state.getValue(part()) == part;
    }

    /** Whether the vehicle the cell at {@code pos} ({@code state}) is part of is all there, each cell in its place. */
    public boolean isWhole(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.is(this)) return false;
        Direction facing = state.getValue(FACING);
        BlockPos origin = origin(pos, state);
        for (int part = 0; part < cells(); part++) {
            if (!isCell(level.getBlockState(cell(origin, facing, part)), facing, part)) return false;
        }
        return true;
    }

    /**
     * The nose faces whoever puts it down; the vehicle runs away from them from the block they aimed at, and to their left.
     * It goes up only if every cell could take a block of its own: in the world and its border, where they may build,
     * with nothing there that would not give way, and nobody standing in it.
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        CollisionContext collision = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        BlockPos origin = context.getClickedPos();
        Direction facing = context.getHorizontalDirection().getOpposite();
        for (int part = 0; part < cells(); part++) {
            BlockPos cell = cell(origin, facing, part);
            BlockState state = defaultBlockState().setValue(FACING, facing).setValue(part(), part);
            if (!level.isInWorldBounds(cell) || !level.getWorldBorder().isWithinBounds(cell)
                    || player != null && !level.mayInteract(player, cell)
                    || !level.getBlockState(cell).canBeReplaced(context)
                    || !level.isUnobstructed(state, cell, collision)) {
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(part(), 0);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int part = 1; part < cells(); part++) {
            BlockPos cell = cell(pos, facing, part);
            level.setBlock(cell, inCell(level, cell, state.setValue(part(), part)), Block.UPDATE_ALL);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction facing = state.getValue(FACING);
            BlockPos origin = origin(pos, state);
            for (int part = 0; part < cells(); part++) {
                BlockPos cell = cell(origin, facing, part);
                if (!cell.equals(pos) && isCell(level.getBlockState(cell), facing, part)) {
                    level.setBlock(cell, level.getFluidState(cell).createLegacyBlock(), Block.UPDATE_ALL);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** A mirror turns the vehicle round as it does its nose, and swaps its sides: the cell on its left goes to its right. */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        int part = state.getValue(part());
        int x = part % width, rest = part / width;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(part(), width - 1 - x + width * rest);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, part());
    }
}
