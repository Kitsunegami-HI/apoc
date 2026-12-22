package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Multi-block unlocked heavy bunker bulkhead doors (2x3 hermetic blast door and 3x3 heavy steel bulkhead gate).
 * Columns run along {@code facing.getClockWise()} from {@code col = 0} (LEFT) so model +X aligns across all rotations.
 */
public abstract class BulkheadDoorBlock extends Block {
    public enum Row implements StringRepresentable {
        BOTTOM("bottom"),
        MIDDLE("middle"),
        TOP("top");

        private final String name;

        Row(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum Col implements StringRepresentable {
        LEFT("left"),
        CENTER("center"),
        RIGHT("right");

        private final String name;

        Col(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<Row> ROW = EnumProperty.create("row", Row.class);

    private static final VoxelShape CLOSED_NORTH = Block.box(0, 0, 5, 16, 16, 11);
    private static final VoxelShape OPEN_LEFT_NORTH = Block.box(0, 0, 1, 4, 16, 15);
    private static final VoxelShape OPEN_RIGHT_NORTH = Block.box(12, 0, 1, 16, 16, 15);
    private static final VoxelShape OPEN_CENTER_TOP_NORTH = Block.box(0, 13, 4, 16, 16, 12);

    private final int width;

    protected BulkheadDoorBlock(int width, Properties properties) {
        super(properties);
        this.width = width;
    }

    protected abstract int colIndex(BlockState state);

    protected abstract BlockState withColIndex(BlockState state, int col);

    protected abstract BlockState mirrorColumn(BlockState state);

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (!state.getValue(OPEN)) {
            return VoxelShapes.rotateHorizontal(CLOSED_NORTH, facing);
        }
        int col = colIndex(state);
        if (col == 0) {
            return VoxelShapes.rotateHorizontal(OPEN_LEFT_NORTH, facing);
        }
        if (col == width - 1) {
            return VoxelShapes.rotateHorizontal(OPEN_RIGHT_NORTH, facing);
        }
        if (state.getValue(ROW) == Row.TOP) {
            return VoxelShapes.rotateHorizontal(OPEN_CENTER_TOP_NORTH, facing);
        }
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return state.getValue(OPEN);
    }

    /**
     * The door goes up only if every one of its cells could take a block of its own: inside the world and its border,
     * where the player may build, with nothing there that would not give way, and nobody standing in it.
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        CollisionContext collision = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        BlockPos origin = context.getClickedPos();
        Direction facing = context.getHorizontalDirection().getOpposite();
        Direction colDir = facing.getClockWise();
        BlockState bottomLeft = withColIndex(defaultBlockState().setValue(FACING, facing).setValue(OPEN, false).setValue(ROW, Row.BOTTOM), 0);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < width; c++) {
                BlockPos cell = origin.relative(colDir, c).above(r);
                BlockState part = withColIndex(bottomLeft, c).setValue(ROW, Row.values()[r]);
                if (!level.isInWorldBounds(cell) || !level.getWorldBorder().isWithinBounds(cell)
                        || player != null && !level.mayInteract(player, cell)
                        || !level.getBlockState(cell).canBeReplaced(context)
                        || !level.isUnobstructed(part, cell, collision)) {
                    return null;
                }
            }
        }
        return bottomLeft;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        Direction colDir = state.getValue(FACING).getClockWise();
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < width; c++) {
                if (c == 0 && r == 0) continue;
                BlockPos cell = pos.relative(colDir, c).above(r);
                BlockState part = withColIndex(state, c).setValue(ROW, Row.values()[r]);
                level.setBlock(cell, part, Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, HeavyBunkerDoorBlock.ACTION_DOOR)) {
            return InteractionResult.CONSUME;
        }
        // What is left of a door, or a cell beside another door of the kind, moves nothing.
        if (!isWhole(level, pos, state)) return InteractionResult.PASS;
        Direction colDir = state.getValue(FACING).getClockWise();
        BlockPos origin = origin(pos, state);
        boolean nextOpen = !state.getValue(OPEN);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < width; c++) {
                BlockPos cell = origin.relative(colDir, c).above(r);
                level.setBlock(cell, level.getBlockState(cell).setValue(OPEN, nextOpen), Block.UPDATE_ALL);
            }
        }
        level.playSound(null, pos, nextOpen ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 1.0f, 0.55f);
        level.playSound(null, pos, nextOpen ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                SoundSource.BLOCKS, 0.8f, 0.55f);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction facing = state.getValue(FACING);
            Direction colDir = facing.getClockWise();
            BlockPos origin = origin(pos, state);
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < width; c++) {
                    BlockPos cell = origin.relative(colDir, c).above(r);
                    if (!cell.equals(pos) && isCell(level.getBlockState(cell), facing, c, r)) {
                        level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** The bottom left cell of the door the cell at {@code pos} is part of, as it is seen from in front. */
    public BlockPos origin(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(FACING).getCounterClockWise(), colIndex(state)).below(state.getValue(ROW).ordinal());
    }

    /** Every cell of the whole door whose bottom left cell is at {@code origin}. */
    public List<BlockPos> cells(BlockPos origin, BlockState state) {
        List<BlockPos> cells = new ArrayList<>();
        for (int r = 0; r < 3; r++) for (int c = 0; c < width; c++) cells.add(origin.relative(state.getValue(FACING).getClockWise(), c).above(r));
        return cells;
    }

    /** Whether {@code state} is the cell of a door facing {@code facing} that is in column {@code col} and row {@code row}. */
    private boolean isCell(BlockState state, Direction facing, int col, int row) {
        return state.is(this) && state.getValue(FACING) == facing && colIndex(state) == col && state.getValue(ROW).ordinal() == row;
    }

    /** Whether the door the cell at {@code pos} ({@code state}) is part of is all there, each cell in its own row and column. */
    public boolean isWhole(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.is(this)) return false;
        Direction facing = state.getValue(FACING);
        Direction colDir = facing.getClockWise();
        BlockPos origin = origin(pos, state);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < width; c++) {
                if (!isCell(level.getBlockState(origin.relative(colDir, c).above(r)), facing, c, r)) return false;
            }
        }
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return mirrorColumn(state.rotate(mirror.getRotation(state.getValue(FACING))));
    }

    /** 2-wide x 3-tall hermetic blast door with handwheel. */
    public static final class TwoByThree extends BulkheadDoorBlock {
        public static final MapCodec<TwoByThree> CODEC = simpleCodec(TwoByThree::new);
        public static final EnumProperty<DoorHingeSide> HINGE = BlockStateProperties.DOOR_HINGE;

        public TwoByThree(Properties properties) {
            super(2, properties);
            registerDefaultState(stateDefinition.any()
                    .setValue(FACING, Direction.NORTH)
                    .setValue(OPEN, false)
                    .setValue(HINGE, DoorHingeSide.LEFT)
                    .setValue(ROW, Row.BOTTOM));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected int colIndex(BlockState state) {
            return state.getValue(HINGE) == DoorHingeSide.LEFT ? 0 : 1;
        }

        @Override
        protected BlockState withColIndex(BlockState state, int col) {
            return state.setValue(HINGE, col == 0 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
        }

        @Override
        protected BlockState mirrorColumn(BlockState state) {
            return state.setValue(HINGE, state.getValue(HINGE) == DoorHingeSide.LEFT ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, OPEN, HINGE, ROW);
        }
    }

    /** 3-wide x 3-tall heavy steel bulkhead gate. */
    public static final class ThreeByThree extends BulkheadDoorBlock {
        public static final MapCodec<ThreeByThree> CODEC = simpleCodec(ThreeByThree::new);
        public static final EnumProperty<Col> COL = EnumProperty.create("col", Col.class);

        public ThreeByThree(Properties properties) {
            super(3, properties);
            registerDefaultState(stateDefinition.any()
                    .setValue(FACING, Direction.NORTH)
                    .setValue(OPEN, false)
                    .setValue(COL, Col.LEFT)
                    .setValue(ROW, Row.BOTTOM));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected int colIndex(BlockState state) {
            return state.getValue(COL).ordinal();
        }

        @Override
        protected BlockState withColIndex(BlockState state, int col) {
            return state.setValue(COL, Col.values()[col]);
        }

        @Override
        protected BlockState mirrorColumn(BlockState state) {
            return switch (state.getValue(COL)) {
                case LEFT -> state.setValue(COL, Col.RIGHT);
                case RIGHT -> state.setValue(COL, Col.LEFT);
                case CENTER -> state;
            };
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, OPEN, COL, ROW);
        }
    }
}
