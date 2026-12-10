package dev.apoc.facility.security;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Top housing of an indestructible rolling shutter door. Holds the {@link SecurityLockBlockEntity} and synchronizes
 * up to 4 {@link SecurityShutterBlock} panels directly underneath.
 */
public class SecurityShutterTopBlock extends BaseEntityBlock {
    public static final MapCodec<SecurityShutterTopBlock> CODEC = simpleCodec(SecurityShutterTopBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final int MAX_SLATS = 4;
    private static final ResourceLocation ACTION_USE_SHUTTER = ApocFacility.id("use_security_shutter");
    private static final ResourceLocation NOISE_SHUTTER = ApocFacility.id("security_shutter_open");

    public SecurityShutterTopBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false));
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

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean isKey = stack.getItem() instanceof FacilityKeyItem;
        boolean isKeycard = stack.getItem() instanceof FacilityKeycardItem;
        if (!isKey && !isKeycard) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION_USE_SHUTTER)) {
            return ItemInteractionResult.CONSUME;
        }
        SecurityLockBlockEntity be = level.getBlockEntity(pos) instanceof SecurityLockBlockEntity lockBe ? lockBe : null;
        AccessLock lock = be != null ? be.lock() : AccessLock.unlocked(LockMode.EITHER, FacilityConfig.defaultAutoCloseSeconds());

        if (!lock.isLocked() && !AccessTargetHelper.hasNearbyLockedReader(level, pos)) {
            toggleOpen((ServerLevel) level, pos, state, player);
            return ItemInteractionResult.CONSUME;
        }
        if (lock.matchesStack(stack)) {
            if (isKey && !player.getAbilities().instabuild) {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            openFromDevice((ServerLevel) level, pos, state, lock.autoCloseSeconds(), lock.relockOnSurge(), player);
            player.displayClientMessage(Component.translatable("apoc_facility.security.unlocked"), true);
        } else {
            player.displayClientMessage(Component.translatable("apoc_facility.security.denied"), true);
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION_USE_SHUTTER)) {
            return InteractionResult.CONSUME;
        }
        SecurityLockBlockEntity be = level.getBlockEntity(pos) instanceof SecurityLockBlockEntity lockBe ? lockBe : null;
        if ((be != null && be.lock().isLocked()) || AccessTargetHelper.hasNearbyLockedReader(level, pos)) {
            player.displayClientMessage(Component.translatable("apoc_facility.security.locked"), true);
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.8f, 1.2f);
            return InteractionResult.CONSUME;
        }
        toggleOpen((ServerLevel) level, pos, state, player);
        return InteractionResult.CONSUME;
    }

    public void openFromDevice(
            ServerLevel level, BlockPos pos, BlockState state, int autoCloseSeconds, boolean relockOnSurge, @Nullable Entity actor) {
        if (!state.getValue(OPEN)) {
            setShutterOpen(level, pos, state, true);
            level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.0f, 0.9f);
            AccessTargetHelper.postAccessNoise(level, pos, FacilityConfig.blastDoorNoise(), NOISE_SHUTTER, actor);
        }
        if (autoCloseSeconds > 0) {
            level.scheduleTick(pos, this, autoCloseSeconds * 20);
        } else if (relockOnSurge) {
            SurgeRelockTracker.trackOpened(level, pos);
        }
    }

    public void closeFromSystem(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(OPEN)) {
            setShutterOpen(level, pos, state, false);
            level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.0f, 0.9f);
        }
        SurgeRelockTracker.untrack(level, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(OPEN)) {
            closeFromSystem(level, pos, state);
        }
    }

    private void toggleOpen(ServerLevel level, BlockPos pos, BlockState state, @Nullable Entity actor) {
        boolean next = !state.getValue(OPEN);
        setShutterOpen(level, pos, state, next);
        level.playSound(null, pos, next ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.0f, 0.9f);
        if (next) {
            AccessTargetHelper.postAccessNoise(level, pos, FacilityConfig.keyDoorNoise(), NOISE_SHUTTER, actor);
        }
    }

    private void setShutterOpen(ServerLevel level, BlockPos pos, BlockState state, boolean open) {
        level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_ALL);
        for (int i = 1; i <= MAX_SLATS; i++) {
            BlockPos slatPos = pos.below(i);
            BlockState slat = level.getBlockState(slatPos);
            if (!slat.is(FacilityBlocks.SECURITY_SHUTTER.get())) break;
            level.setBlock(slatPos, slat.setValue(SecurityShutterBlock.OPEN, open), Block.UPDATE_ALL);
        }
    }
}
