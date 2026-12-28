package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Doorframe pin-pull booby trap kit: mounts next to a {@link DoorBlock} or {@link TrapDoorBlock}, accepts any
 * {@code #apoc_gear:throwables} grenade, and pulls the pin immediately when the door opens or breaks.
 */
public final class DoorBoobyTrapBlock extends BaseEntityBlock {
    public static final MapCodec<DoorBoobyTrapBlock> CODEC = simpleCodec(DoorBoobyTrapBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LOADED = BooleanProperty.create("loaded");
    public static final ResourceLocation ACTION_ARM = ApocGear.id("arm_door_trap");

    private static final VoxelShape SHAPE_NORTH = Block.box(4.0, 2.0, 11.0, 12.0, 10.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(4.0, 2.0, 0.0, 12.0, 10.0, 5.0);
    private static final VoxelShape SHAPE_WEST = Block.box(11.0, 2.0, 4.0, 16.0, 10.0, 12.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 2.0, 4.0, 5.0, 10.0, 12.0);

    public DoorBoobyTrapBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LOADED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOADED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
            default -> SHAPE_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    public static boolean isDoorBlock(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock;
    }

    public static boolean isDoorOpen(BlockState state) {
        if (state.getBlock() instanceof DoorBlock) return state.getValue(DoorBlock.OPEN);
        if (state.getBlock() instanceof TrapDoorBlock) return state.getValue(TrapDoorBlock.OPEN);
        return false;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Direction clicked = ctx.getClickedFace();
        if (clicked.getAxis().isHorizontal() && isDoorBlock(level.getBlockState(pos.relative(clicked.getOpposite())))) {
            return defaultBlockState().setValue(FACING, clicked);
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (isDoorBlock(level.getBlockState(pos.relative(dir.getOpposite())))) {
                return defaultBlockState().setValue(FACING, dir);
            }
        }
        return null;
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ThrowableOrdnanceItem.THROWABLES)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof DoorBoobyTrapBlockEntity be) || be.isLoaded()) {
            return ItemInteractionResult.CONSUME;
        }
        if (!PlayerActionEvent.allowed(player, ACTION_ARM)) return ItemInteractionResult.FAIL;

        BlockPos doorPos = pos.relative(state.getValue(FACING).getOpposite());
        boolean open = isDoorOpen(level.getBlockState(doorPos));
        be.setPayload(stack, OrdnanceBlast.OrdnanceOwner.of(player), open);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        level.setBlock(pos, state.setValue(LOADED, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.8F, 1.35F);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof DoorBoobyTrapBlockEntity be)) return InteractionResult.PASS;

        if (be.isLoaded()) {
            ItemStack refund = be.clearPayload();
            level.setBlock(pos, state.setValue(LOADED, false), Block.UPDATE_ALL);
            if (!player.addItem(refund)) player.drop(refund, false);
            level.playSound(null, pos, SoundEvents.TRIPWIRE_DETACH, SoundSource.BLOCKS, 0.8F, 1.1F);
            return InteractionResult.CONSUME;
        }
        be.markTriggered();
        level.removeBlock(pos, false);
        ItemStack refund = new ItemStack(Ordnance.DOOR_BOOBY_TRAP.get());
        if (!player.addItem(refund)) player.drop(refund, false);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void neighborChanged(
            BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        BlockPos doorPos = pos.relative(state.getValue(FACING).getOpposite());
        if (!neighborPos.equals(doorPos)) return;
        if (!(level.getBlockEntity(pos) instanceof DoorBoobyTrapBlockEntity be) || !be.isLoaded()) return;

        BlockState doorState = level.getBlockState(doorPos);
        if (!isDoorBlock(doorState)) {
            be.trigger(serverLevel);
            return;
        }
        boolean open = isDoorOpen(doorState);
        if (open && !be.watchedDoorOpen()) {
            be.trigger(serverLevel);
        } else if (open != be.watchedDoorOpen()) {
            be.setWatchedDoorOpen(open);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!newState.is(this) && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof DoorBoobyTrapBlockEntity be && be.isLoaded()) {
            be.trigger(serverLevel);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DoorBoobyTrapBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.DOOR_BOOBY_TRAP_BE.get(), DoorBoobyTrapBlockEntity::serverTick);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
