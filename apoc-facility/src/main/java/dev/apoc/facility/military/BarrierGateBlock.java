package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Checkpoint barrier gate motor housing. Right-clicking or powering with redstone raises/lowers up to 4
 * {@link BarrierGatePoleBlock} blocks extending to its right (clockWise from FACING) or ahead.
 */
public class BarrierGateBlock extends Block {
    public static final MapCodec<BarrierGateBlock> CODEC = simpleCodec(BarrierGateBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final int MAX_POLE_LENGTH = 4;
    private static final VoxelShape SHAPE_NORTH = Block.box(2, 0, 2, 14, 16, 14);
    private static final ResourceLocation ACTION_GATE = ApocFacility.id("use_barrier_gate");

    public BarrierGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(POWERED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VoxelShapes.rotateHorizontal(SHAPE_NORTH, state.getValue(FACING));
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
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Vanilla would have mobs walk into anything that is not a full cube. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN, POWERED);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION_GATE)) {
            return InteractionResult.CONSUME;
        }
        setGateOpen(level, pos, state, !state.getValue(OPEN));
        return InteractionResult.CONSUME;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
        if (level.isClientSide) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED)) {
            BlockState updated = state.setValue(POWERED, powered);
            if (updated.getValue(OPEN) != powered) {
                setGateOpen(level, pos, updated, powered);
            } else {
                level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
            }
        }
    }

    public void setGateOpen(Level level, BlockPos pos, BlockState state, boolean open) {
        if (state.getValue(OPEN) == open) return;
        level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_ALL);
        level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 1.0f);
        // Check both clockwise (arm extending sideways across road) and forward directions.
        Direction facing = state.getValue(FACING);
        syncPolesAlong(level, pos, facing.getClockWise(), open);
        syncPolesAlong(level, pos, facing.getCounterClockWise(), open);
        syncPolesAlong(level, pos, facing, open);
    }

    private void syncPolesAlong(Level level, BlockPos origin, Direction dir, boolean open) {
        for (int i = 1; i <= MAX_POLE_LENGTH; i++) {
            BlockPos p = origin.relative(dir, i);
            BlockState st = level.getBlockState(p);
            if (!st.is(MilitaryBlocks.BARRIER_GATE_POLE.get())) break;
            if (st.getValue(BarrierGatePoleBlock.OPEN) != open) {
                level.setBlock(p, st.setValue(BarrierGatePoleBlock.OPEN, open), Block.UPDATE_ALL);
            }
        }
    }
}
