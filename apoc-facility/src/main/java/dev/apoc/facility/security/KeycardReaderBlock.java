package dev.apoc.facility.security;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Wall-mounted electronic keycard reader. Swiping a matching keycard (reusable, never consumed) switches the status LED
 * to {@code UNLOCKED}, opens nearby/linked security doors or shutters, and posts {@link PlayerActionEvent} first.
 */
public class KeycardReaderBlock extends BaseEntityBlock {
    public enum Status implements StringRepresentable {
        LOCKED("locked"),
        UNLOCKED("unlocked"),
        DENIED("denied");

        private final String name;

        Status(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final MapCodec<KeycardReaderBlock> CODEC = simpleCodec(KeycardReaderBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Status> STATUS = EnumProperty.create("status", Status.class);

    private static final VoxelShape SHAPE_NORTH = Block.box(4.5, 3, 13, 11.5, 13, 16);
    private static final ResourceLocation ACTION_SWIPE = ApocFacility.id("use_keycard_reader");
    private static final ResourceLocation NOISE_SWIPE = ApocFacility.id("keycard_swipe");

    public KeycardReaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(STATUS, Status.LOCKED));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SecurityLockBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VoxelShapes.rotateHorizontal(SHAPE_NORTH, state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clickedFace = context.getClickedFace();
        Direction facing = clickedFace.getAxis().isHorizontal() ? clickedFace : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STATUS);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        handleSwipe((ServerLevel) level, pos, state, player, hand, stack);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        handleSwipe((ServerLevel) level, pos, state, player, InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return InteractionResult.CONSUME;
    }

    private void handleSwipe(ServerLevel level, BlockPos pos, BlockState state, Player player, InteractionHand hand, ItemStack stack) {
        PlayerActionEvent action = PlayerActionEvent.check(player, ACTION_SWIPE);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return;
        }
        SecurityLockBlockEntity be = level.getBlockEntity(pos) instanceof SecurityLockBlockEntity lockBe ? lockBe : null;
        AccessLock lock = be != null ? be.lock() : AccessLock.unlocked(LockMode.KEYCARD_ONLY, FacilityConfig.defaultAutoCloseSeconds());
        BlockPos linked = be != null ? be.linkedDoor() : null;

        if (lock.matchesStack(stack)) {
            if (stack.getItem() instanceof FacilityKeyItem && !player.getAbilities().instabuild) {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            int autoClose = lock.autoCloseSeconds();
            AccessTargetHelper.openTargets(level, pos, linked, autoClose, lock.relockOnSurge(), player);
            level.setBlock(pos, state.setValue(STATUS, Status.UNLOCKED), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.8f, 1.4f);
            AccessTargetHelper.postAccessNoise(level, pos, FacilityConfig.keyDoorNoise(), NOISE_SWIPE, player);
            int resetTicks = Math.max(20, (autoClose > 0 ? autoClose : 3) * 20);
            level.scheduleTick(pos, this, resetTicks);
            player.displayClientMessage(Component.translatable("apoc_facility.security.unlocked"), true);
        } else {
            level.setBlock(pos, state.setValue(STATUS, Status.DENIED), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.9f, 0.8f);
            level.scheduleTick(pos, this, 20);
            player.displayClientMessage(Component.translatable(
                    lock.mode() == LockMode.KEYCARD_ONLY ? "apoc_facility.security.keycard_required" : "apoc_facility.security.denied"), true);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(STATUS) != Status.LOCKED) {
            level.setBlock(pos, state.setValue(STATUS, Status.LOCKED), Block.UPDATE_ALL);
        }
    }
}
