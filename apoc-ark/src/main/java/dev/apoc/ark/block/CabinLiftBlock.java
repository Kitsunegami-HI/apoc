package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.cabin.CabinLifts;
import dev.apoc.ark.cabin.Cabins;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Open-front lift. The lower block is the address for both the controls and the return trip. */
public final class CabinLiftBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CabinLiftBlock> CODEC = simpleCodec(CabinLiftBlock::new);
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    public static final BooleanProperty WIDE = BooleanProperty.create("wide");
    private static final Map<Direction, VoxelShape> LOWER = shapes(false);
    private static final Map<Direction, VoxelShape> UPPER = shapes(true);

    private static Map<Direction, VoxelShape> shapes(boolean upper) {
        Map<Direction, VoxelShape> result = new EnumMap<>(Direction.class);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            VoxelShape shell = Shapes.or(upper ? box(0, 15, 0, 16, 16, 16) : box(0, 0, 0, 16, 1, 16),
                    wall(front, 2, 0, 16, 0), wall(front.getClockWise(), 2, 0, 16, 0),
                    wall(front.getCounterClockWise(), 2, 0, 16, 0));
            result.put(front, upper ? Shapes.or(shell, wall(front, 3, 2, 12, 4)) : shell);
        }
        return result;
    }

    static VoxelShape wall(Direction normal, int depth, int bottom, int top, int inset) {
        return switch (normal) {
            case NORTH -> box(inset, bottom, 16 - depth, 16 - inset, top, 16);
            case SOUTH -> box(inset, bottom, 0, 16 - inset, top, depth);
            case WEST -> box(16 - depth, bottom, inset, 16, top, 16 - inset);
            case EAST -> box(0, bottom, inset, depth, top, 16 - inset);
            default -> throw new IllegalArgumentException("Vertical lift wall");
        };
    }

    public CabinLiftBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(WIDE, false));
    }

    @Override
    protected MapCodec<CabinLiftBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, WIDE);
    }

    public static boolean inside(Player player, BlockPos base) {
        BlockState lower = player.level().getBlockState(base);
        if (!lower.is(ArkBlocks.CABIN_LIFT.get()) || lower.getValue(HALF) != DoubleBlockHalf.LOWER
                || player.level().getBlockState(base.above()) != lower.setValue(HALF, DoubleBlockHalf.UPPER)) return false;
        // Check the player's centre too. A ray from outside can reach the panel through the open doorway.
        Vec3 offset = player.position().subtract(Vec3.atBottomCenterOf(base));
        if (lower.getValue(WIDE)) {
            Direction f = lower.getValue(FACING);
            double depth = offset.dot(Vec3.atLowerCornerOf(f.getNormal()));
            double side = offset.dot(Vec3.atLowerCornerOf(f.getClockWise().getNormal()));
            return offset.y >= 0 && offset.y < .5 && depth >= -.25 && depth <= 2.25 && Math.abs(side) <= 1.04;
        }
        return offset.y >= 0 && offset.y < 0.5 && Math.abs(offset.x) <= 0.25 && Math.abs(offset.z) <= 0.25;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            // Old saves have only a facing. A click can finish the old lift without replacing another fixture.
            if (level.getBlockState(pos.above()) != state.cycle(HALF)) {
                if (player instanceof ServerPlayer sp) retrofit(sp, pos);
                return InteractionResult.sidedSuccess(level.isClientSide());
            }
            return InteractionResult.PASS;
        }
        Direction front = state.getValue(FACING);
        Vec3 offset = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos)).scale(16);
        double side = front.getAxis() == Direction.Axis.X ? offset.z : offset.x;
        if (hit.getDirection() != front || Math.abs(offset.dot(Vec3.atLowerCornerOf(front.getNormal())) + 5) > 0.01
                || Math.abs(side) > 4 || offset.y < 2 || offset.y > 12) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) CabinLifts.panel(sp, pos.below(), offset.y < 5);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void retrofit(ServerPlayer player, BlockPos pos) {
        Level level = player.level();
        if (Cabins.inCabins(level)) {
            Cabins.plotAt(level, pos).filter(c -> c.plot().lift(c.tier()).above().equals(pos))
                    .ifPresent(c -> restoreRoomLift(level, pos.below()));
        } else {
            upgradeDeck(level, pos);
        }
    }

    public static void upgradeDeck(Level level, BlockPos pos) {
        restoreDeckLift(level, pos);
        var state = level.getBlockState(pos);
        if (state.is(ArkBlocks.CABIN_LIFT.get()) && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && !state.getValue(WIDE) && LiftFrame.fits(level, pos, state.getValue(FACING), true))
            LiftFrame.install(level, pos, state.getValue(FACING));
    }

    public static void restoreDeckLift(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(ArkBlocks.CABIN_LIFT.get()) && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && pos.getY() < level.getMaxBuildHeight() - 1 && level.getBlockState(pos.above()).isAir()) {
            level.setBlockAndUpdate(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER));
        }
    }

    /** Old room lifts were embedded one block above the floor, directly above a boundary block. */
    public static void restoreRoomLift(Level level, BlockPos base) {
        BlockState old = level.getBlockState(base.above());
        if (level.getBlockState(base).is(ArkBlocks.CABIN_WALL.get()) && old.is(ArkBlocks.CABIN_LIFT.get())
                && old.getValue(HALF) == DoubleBlockHalf.LOWER) {
            level.setBlockAndUpdate(base, old);
            level.setBlockAndUpdate(base.above(), old.setValue(HALF, DoubleBlockHalf.UPPER));
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(WIDE)) return LiftFrame.shape(state.getValue(FACING),
                state.getValue(HALF) == DoubleBlockHalf.LOWER ? LiftFrame.BASE : LiftFrame.KEYS);
        return (state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER).get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) return null;
        Direction front = context.getHorizontalDirection().getOpposite();
        boolean wide = !context.isSecondaryUseActive();
        if (wide && !LiftFrame.fits(level, pos, front, false)) return null;
        return defaultBlockState().setValue(FACING, front).setValue(WIDE, wide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (state.getValue(WIDE)) LiftFrame.install(level, pos, state.getValue(FACING));
        else level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (next.is(this)) return;
        if (state.getValue(WIDE)) {
            LiftFrame.clear(level, state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below(), state.getValue(FACING), pos);
            return;
        }
        BlockPos other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        if (level.getBlockState(other) == state.cycle(HALF)) {
            level.setBlock(other, Blocks.AIR.defaultBlockState(), UPDATE_ALL);
        }
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
