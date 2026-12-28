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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Panels with a front. North faces the room. The windows seal the room without blocking skylight. */
public final class BridgeDetail extends HorizontalDirectionalBlock {
    private static final MapCodec<BridgeDetail> CODEC = simpleCodec(BridgeDetail::new);
    private static final VoxelShape CHAIR = Block.box(1, 0, 1, 15, 16, 15);
    private static final VoxelShape RAIL_X = Block.box(0, 0, 6, 16, 16, 10);
    private static final VoxelShape RAIL_Z = Block.box(6, 0, 0, 10, 16, 16);

    public BridgeDetail(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<BridgeDetail> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!state.is(ArkStyleBlocks.BRIDGE_CHAIR.get())) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && !WatchSeat.sit(sp, pos)) return InteractionResult.FAIL;
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context) {
        if (state.is(ArkStyleBlocks.BRIDGE_CHAIR.get())) return CHAIR;
        if (state.is(ArkStyleBlocks.BRIDGE_RAIL.get())) {
            return state.getValue(FACING).getAxis() == Direction.Axis.Z ? RAIL_X : RAIL_Z;
        }
        return Shapes.block();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.is(ArkStyleBlocks.BRIDGE_WINDOW.get()) || state.is(ArkStyleBlocks.BRIDGE_VAULT.get())
                || super.propagatesSkylightDown(state, level, pos);
    }
}
