package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The frame is indexed in model order. The two rear controls remain the old lift address. */
public final class LiftFrame extends HorizontalDirectionalBlock {
    static final MapCodec<LiftFrame> CODEC = simpleCodec(LiftFrame::new);
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 35);
    static final int BASE = 7, KEYS = 16;
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    LiftFrame(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CELL, 0));
    }

    @Override protected MapCodec<LiftFrame> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CELL);
    }

    static BlockPos offset(Direction front, int cell) {
        return BlockPos.ZERO.relative(front.getClockWise(), cell % 3 - 1).relative(front, 2 - cell / 3 % 3).above(cell / 9);
    }

    private static BlockState state(int cell, Direction front) {
        if (cell == BASE || cell == KEYS) {
            var core = ArkBlocks.CABIN_LIFT.get().defaultBlockState().setValue(FACING, front).setValue(CabinLiftBlock.WIDE, true);
            return cell == BASE ? core : core.cycle(CabinLiftBlock.HALF);
        }
        return ArkBlocks.LIFT_FRAME.get().defaultBlockState().setValue(FACING, front).setValue(CELL, cell);
    }

    public static boolean fits(Level level, BlockPos base, Direction front, boolean retrofit) {
        for (int cell = 0; cell < 36; cell++) {
            var p = base.offset(offset(front, cell));
            if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p)) return false;
            var old = level.getBlockState(p);
            if (retrofit && old == state(cell, front)) continue;
            if (retrofit && (cell == BASE || cell == KEYS) && old.is(ArkBlocks.CABIN_LIFT.get())
                    && old.getValue(FACING) == front && old.getValue(CabinLiftBlock.HALF) == state(cell, front).getValue(CabinLiftBlock.HALF)) continue;
            if (!old.isAir() || level.getBlockEntity(p) != null) return false;
        }
        return true;
    }

    /** The caller has checked the entire footprint before changing the first block. */
    public static void install(Level level, BlockPos base, Direction front) {
        for (int cell = 0; cell < 36; cell++) {
            var p = base.offset(offset(front, cell));
            level.setBlock(p, state(cell, front), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    static void clear(Level level, BlockPos base, Direction front, BlockPos removed) {
        if (level.isClientSide || REMOVING.get()) return;
        REMOVING.set(true);
        try {
            for (int cell = 0; cell < 36; cell++) {
                var p = base.offset(offset(front, cell));
                if (!p.equals(removed) && level.getBlockState(p) == state(cell, front)) level.removeBlock(p, false);
            }
        } finally {
            REMOVING.remove();
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (next.is(this)) return;
        Direction front = state.getValue(FACING);
        clear(level, pos.subtract(offset(front, state.getValue(CELL))), front, pos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state.getValue(FACING), state.getValue(CELL));
    }

    static VoxelShape shape(Direction front, int cell) {
        int y = cell / 9, side = cell % 3;
        VoxelShape shell = y == 0 ? box(0, 0, 0, 16, 1, 16) : y == 3 ? box(0, 9, 0, 16, 16, 16) : Shapes.empty();
        if (side != 1) shell = Shapes.or(shell, CabinLiftBlock.wall(side == 0 ? front.getClockWise() : front.getCounterClockWise(),
                cell / 3 % 3 == 0 ? 6 : 4, 0, 16, 0));
        if (cell / 3 % 3 == 2) shell = Shapes.or(shell, CabinLiftBlock.wall(front, 2, 0, 16, 0));
        if (cell == KEYS) shell = Shapes.or(shell, CabinLiftBlock.wall(front, 3, 2, 12, 4));
        return shell;
    }
}
