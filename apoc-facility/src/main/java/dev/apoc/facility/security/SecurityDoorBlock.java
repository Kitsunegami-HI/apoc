package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.Optional;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Indestructible security door supporting key/keycard access control, double-door pairing, redstone-bypass blocking,
 * auto-close scheduling, and surge-aftermath relocking.
 */
public class SecurityDoorBlock extends DoorBlock implements EntityBlock {
    public enum Variant implements StringRepresentable {
        ARMORY_GRATE("armory_grate", LockMode.KEY_ONLY, false, false),
        VAULT_STEEL("vault_steel", LockMode.EITHER, false, false),
        BLAST_AIRLOCK("blast_airlock", LockMode.KEYCARD_ONLY, true, true);

        public static final Codec<Variant> CODEC = StringRepresentable.fromEnum(Variant::values);
        private final String serializedName;
        private final LockMode defaultMode;
        private final boolean requiresDevice;
        private final boolean heavyNoise;

        Variant(String serializedName, LockMode defaultMode, boolean requiresDevice, boolean heavyNoise) {
            this.serializedName = serializedName;
            this.defaultMode = defaultMode;
            this.requiresDevice = requiresDevice;
            this.heavyNoise = heavyNoise;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final MapCodec<SecurityDoorBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Variant.CODEC.fieldOf("variant").forGetter(d -> d.variant),
            propertiesCodec()
    ).apply(i, SecurityDoorBlock::new));

    private static final VoxelShape SOUTH_THICK = Block.box(0, 0, 0, 16, 16, 4);
    private static final VoxelShape NORTH_THICK = Block.box(0, 0, 12, 16, 16, 16);
    private static final VoxelShape EAST_THICK = Block.box(0, 0, 0, 4, 16, 16);
    private static final VoxelShape WEST_THICK = Block.box(12, 0, 0, 16, 16, 16);

    private static final ResourceLocation ACTION_USE_DOOR = ApocFacility.id("use_security_door");
    private static final ResourceLocation NOISE_UNLOCK = ApocFacility.id("security_door_open");

    private final Variant variant;

    public SecurityDoorBlock(Variant variant, Properties properties) {
        super(BlockSetType.IRON, properties);
        this.variant = variant;
    }

    @Override
    public MapCodec<? extends DoorBlock> codec() {
        return CODEC;
    }

    public LockMode defaultLockMode() {
        return variant.defaultMode;
    }

    public static BlockPos lowerPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!variant.heavyNoise) {
            return super.getShape(state, level, pos, context);
        }
        Direction facing = state.getValue(FACING);
        boolean closed = !state.getValue(OPEN);
        boolean rightHinge = state.getValue(HINGE) == DoorHingeSide.RIGHT;
        return switch (facing) {
            case SOUTH -> closed ? SOUTH_THICK : (rightHinge ? WEST_THICK : EAST_THICK);
            case WEST -> closed ? WEST_THICK : (rightHinge ? NORTH_THICK : SOUTH_THICK);
            case NORTH -> closed ? NORTH_THICK : (rightHinge ? EAST_THICK : WEST_THICK);
            case EAST -> closed ? EAST_THICK : (rightHinge ? SOUTH_THICK : NORTH_THICK);
            default -> SOUTH_THICK;
        };
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new SecurityLockBlockEntity(pos, state) : null;
    }

    /** Refuse redstone bypassing of security doors. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
        // Intentionally ignored so redstone torches, levers, or buttons cannot bypass access locks.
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

        if (!PlayerActionEvent.allowed(player, ACTION_USE_DOOR)) {
            return ItemInteractionResult.CONSUME;
        }

        BlockPos lower = lowerPos(pos, state);
        BlockState lowerState = level.getBlockState(lower);
        SecurityLockBlockEntity be = level.getBlockEntity(lower) instanceof SecurityLockBlockEntity lockBe ? lockBe : null;
        AccessLock lock = be != null ? be.lock() : AccessLock.unlocked(variant.defaultMode, FacilityConfig.defaultAutoCloseSeconds());

        if (variant.requiresDevice) {
            player.displayClientMessage(Component.translatable("apoc_facility.security.use_reader"), true);
            playDenied(level, lower);
            return ItemInteractionResult.CONSUME;
        }

        if (!lock.isLocked() && !AccessTargetHelper.hasNearbyLockedReader(level, lower)) {
            togglePair((ServerLevel) level, lower, lowerState, player);
            return ItemInteractionResult.CONSUME;
        }

        if (isKeycard && lock.mode() == LockMode.KEYCARD_ONLY) {
            player.displayClientMessage(Component.translatable("apoc_facility.security.use_reader"), true);
            playDenied(level, lower);
            return ItemInteractionResult.CONSUME;
        }

        if (lock.matchesStack(stack)) {
            if (isKey && !player.getAbilities().instabuild) {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            openFromDevice((ServerLevel) level, lower, lowerState, lock.autoCloseSeconds(), lock.relockOnSurge(), player);
            player.displayClientMessage(Component.translatable("apoc_facility.security.unlocked"), true);
        } else {
            player.displayClientMessage(Component.translatable("apoc_facility.security.denied"), true);
            playDenied(level, lower);
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        if (!PlayerActionEvent.allowed(player, ACTION_USE_DOOR)) {
            return InteractionResult.CONSUME;
        }

        BlockPos lower = lowerPos(pos, state);
        BlockState lowerState = level.getBlockState(lower);
        if (variant.requiresDevice) {
            player.displayClientMessage(Component.translatable("apoc_facility.security.use_reader"), true);
            playDenied(level, lower);
            return InteractionResult.CONSUME;
        }

        SecurityLockBlockEntity be = level.getBlockEntity(lower) instanceof SecurityLockBlockEntity lockBe ? lockBe : null;
        if ((be != null && be.lock().isLocked()) || AccessTargetHelper.hasNearbyLockedReader(level, lower)) {
            player.displayClientMessage(Component.translatable("apoc_facility.security.locked"), true);
            playDenied(level, lower);
            return InteractionResult.CONSUME;
        }

        togglePair((ServerLevel) level, lower, lowerState, player);
        return InteractionResult.CONSUME;
    }

    public void openFromDevice(
            ServerLevel level, BlockPos lowerPos, BlockState lowerState, int autoCloseSeconds, boolean relockOnSurge, @Nullable Entity actor) {
        boolean currentlyOpen = isOpen(lowerState);
        if (!currentlyOpen) {
            setPairOpen(level, lowerPos, lowerState, true, actor);
            level.playSound(null, lowerPos, variant.heavyNoise ? SoundEvents.PISTON_EXTEND : SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 1.0f);
            float noise = variant.heavyNoise ? FacilityConfig.blastDoorNoise() : FacilityConfig.keyDoorNoise();
            AccessTargetHelper.postAccessNoise(level, lowerPos, noise, NOISE_UNLOCK, actor);
        }
        if (autoCloseSeconds > 0) {
            level.scheduleTick(lowerPos, this, autoCloseSeconds * 20);
        } else if (relockOnSurge) {
            SurgeRelockTracker.trackOpened(level, lowerPos);
        }
    }

    public void closeFromSystem(ServerLevel level, BlockPos lowerPos, BlockState lowerState) {
        if (isOpen(lowerState)) {
            setPairOpen(level, lowerPos, lowerState, false, null);
            level.playSound(null, lowerPos, variant.heavyNoise ? SoundEvents.PISTON_CONTRACT : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 1.0f);
        }
        SurgeRelockTracker.untrack(level, lowerPos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER) return;
        if (isOpen(state)) {
            closeFromSystem(level, pos, state);
        }
    }

    private void togglePair(ServerLevel level, BlockPos lowerPos, BlockState lowerState, @Nullable Entity actor) {
        boolean nextOpen = !isOpen(lowerState);
        setPairOpen(level, lowerPos, lowerState, nextOpen, actor);
        level.playSound(null, lowerPos, nextOpen ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 1.0f);
    }

    private void setPairOpen(ServerLevel level, BlockPos lowerPos, BlockState lowerState, boolean open, @Nullable Entity actor) {
        setOpen(actor, level, lowerState, lowerPos, open);
        Optional<BlockPos> partner = findDoubleDoorPartner(level, lowerPos, lowerState);
        if (partner.isPresent()) {
            BlockPos pPos = partner.get();
            BlockState pState = level.getBlockState(pPos);
            setOpen(actor, level, pState, pPos, open);
        }
    }

    private Optional<BlockPos> findDoubleDoorPartner(Level level, BlockPos lowerPos, BlockState lowerState) {
        Direction facing = lowerState.getValue(FACING);
        DoorHingeSide hinge = lowerState.getValue(HINGE);
        Direction sideDir = hinge == DoorHingeSide.LEFT ? facing.getClockWise() : facing.getCounterClockWise();
        BlockPos candidate = lowerPos.relative(sideDir);
        BlockState candidateState = level.getBlockState(candidate);
        if (candidateState.is(this)
                && candidateState.getValue(HALF) == DoubleBlockHalf.LOWER
                && candidateState.getValue(FACING) == facing
                && candidateState.getValue(HINGE) != hinge) {
            return Optional.of(candidate);
        }
        return Optional.empty();
    }

    private static void playDenied(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.8f, 1.2f);
    }
}
