package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.battery.WatchSeat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Fixed joinery and medical fittings, only used by the suite builder. */
public final class SuiteDetail extends HorizontalDirectionalBlock {
    public static final int BASE = 0, MONITOR = 1, ARCH = 2, HOOD = 3, LOCKER = 4, SIGN_MEDICAL = 5,
            SIGN_WORKSHOP = 6, SIGN_HOME = 7, PLANTER = 8, BENCH = 9, LAMP = 10, EMBLEM = 11, RIB = 12,
            FIN = 13, GUARD = 14, CANOPY = 15, SILL = 16, RATES = 17,
            MARBLE = 18, GUIDE = 19, PANEL = 20, TRIM = 21;
    public static final IntegerProperty KIND = IntegerProperty.create("kind", 0, TRIM);
    static final MapCodec<SuiteDetail> CODEC = simpleCodec(SuiteDetail::new);

    SuiteDetail(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(KIND, BASE).setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<SuiteDetail> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, KIND); }

    static int light(BlockState state) {
        return switch (state.getValue(KIND)) {
            case HOOD, LAMP -> 15;
            case MONITOR, RATES, SIGN_MEDICAL, SIGN_WORKSHOP, SIGN_HOME, EMBLEM -> 10;
            default -> 0;
        };
    }

    public static boolean bench(BlockState state) {
        return state.is(ArkBlocks.SUITE_DETAIL.get()) && state.getValue(KIND) == BENCH;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!bench(state)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && !WatchSeat.sit(sp, pos)) return InteractionResult.FAIL;
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction front = state.getValue(FACING);
        return switch (state.getValue(KIND)) {
            case BASE, MONITOR, ARCH, LOCKER -> CabinLiftBlock.wall(front, 12, 0, 16, 0);
            case HOOD -> box(0, 9, 0, 16, 16, 16);
            case LAMP -> box(0, 13, 0, 16, 16, 16);
            case RATES, SIGN_MEDICAL, SIGN_WORKSHOP, SIGN_HOME -> CabinLiftBlock.wall(front, 3, 1, 15, 1);
            case PLANTER -> box(1, 0, 1, 15, 13, 15);
            case BENCH -> Shapes.or(box(0, 0, 0, 16, 9, 16), CabinLiftBlock.wall(front, 3, 9, 16, 0));
            case RIB -> CabinLiftBlock.wall(front, 5, 0, 16, 0);
            case FIN, GUARD -> CabinLiftBlock.wall(front, 5, 0, state.getValue(KIND) == FIN ? 15 : 10, 0);
            case SILL -> box(0, 0, 0, 16, 1, 16);
            case CANOPY -> box(0, 9, 0, 16, 16, 16);
            default -> Shapes.block();
        };
    }
}
