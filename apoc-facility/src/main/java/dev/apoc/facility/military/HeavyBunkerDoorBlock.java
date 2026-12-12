package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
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
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Heavy unlocked 1x2 steel door for bunker partitions; two placed side-by-side with opposite hinges open together
 * as a 2x2 double door. Mechanical and unaffected by redstone or floor breaches.
 */
public class HeavyBunkerDoorBlock extends DoorBlock {
    public static final MapCodec<HeavyBunkerDoorBlock> CODEC = simpleCodec(HeavyBunkerDoorBlock::new);
    public static final ResourceLocation ACTION_DOOR = ApocFacility.id("use_bunker_door");

    private static final VoxelShape SOUTH_THICK = Block.box(0, 0, 0, 16, 16, 4);
    private static final VoxelShape NORTH_THICK = Block.box(0, 0, 12, 16, 16, 16);
    private static final VoxelShape EAST_THICK = Block.box(0, 0, 0, 4, 16, 16);
    private static final VoxelShape WEST_THICK = Block.box(12, 0, 0, 16, 16, 16);

    public HeavyBunkerDoorBlock(Properties properties) {
        super(BlockSetType.IRON, properties);
    }

    @Override
    public MapCodec<? extends DoorBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        boolean closed = !state.getValue(OPEN);
        boolean rightHinge = state.getValue(HINGE) == DoorHingeSide.RIGHT;
        return switch (facing) {
            case SOUTH -> closed ? SOUTH_THICK : (rightHinge ? EAST_THICK : WEST_THICK);
            case WEST -> closed ? WEST_THICK : (rightHinge ? SOUTH_THICK : NORTH_THICK);
            case NORTH -> closed ? NORTH_THICK : (rightHinge ? WEST_THICK : EAST_THICK);
            case EAST -> closed ? EAST_THICK : (rightHinge ? NORTH_THICK : SOUTH_THICK);
            default -> SOUTH_THICK;
        };
    }

    /** Put up shut, whatever redstone is about: it pays redstone no heed, so nothing would ever shut it again. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(OPEN, false).setValue(POWERED, false);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {}

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            DoubleBlockHalf half = state.getValue(HALF);
            BlockPos partnerPos = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState partner = level.getBlockState(partnerPos);
            if (partner.is(this) && partner.getValue(HALF) != half) {
                level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION_DOOR)) {
            return InteractionResult.CONSUME;
        }
        boolean nextOpen = !state.getValue(OPEN);
        BlockPos lowerPos = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
        BlockState lowerState = level.getBlockState(lowerPos);
        if (!lowerState.is(this)) return InteractionResult.PASS;
        setOpen(player, level, lowerState, lowerPos, nextOpen);

        Direction facing = lowerState.getValue(FACING);
        DoorHingeSide hinge = lowerState.getValue(HINGE);
        BlockPos beside = lowerPos.relative(hinge == DoorHingeSide.LEFT ? facing.getClockWise() : facing.getCounterClockWise());
        BlockState other = level.getBlockState(beside);
        if (other.is(this)
                && other.getValue(HALF) == DoubleBlockHalf.LOWER
                && other.getValue(FACING) == facing
                && other.getValue(HINGE) != hinge) {
            setOpen(player, level, other, beside, nextOpen);
        }

        level.playSound(null, lowerPos, nextOpen ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 1.0f, 0.65f);
        level.playSound(null, lowerPos, nextOpen ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                SoundSource.BLOCKS, 0.45f, 0.7f);
        return InteractionResult.CONSUME;
    }
}
