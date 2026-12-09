package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.landing.PodScreens;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A landing pod in the pod bay: a capsule two blocks tall. Use either half to open the pod screen, where the player
 * picks a site on the map for a standard pod or drops by emergency pod ({@code PodScreens}). Everyone may use it on the
 * hull ({@code #apoc_ark:usable_by_non_builders}); a downed player may not, unless a pack puts it in
 * {@code #apoc:interactable_while_downed}, and both halves are the same block, so that holds for both.
 *
 * <p>The two halves go together, like a door's: placing the pod needs room for the upper half and puts it there; taking
 * away either half takes away the other, and only the lower half drops the pod (one item, none in creative). The pod
 * needs nothing under it; the pod base ({@code landing_pod_base}) that stands under it in the hull is only for looks.
 * {@link #FACING} is where the front (the porthole) faces: towards whoever placed it. Neither half fills its block, so
 * neither stops light, and the capsule is lit like the air round it. {@code noOcclusion} keeps either half from hiding
 * the faces of the blocks next to it: the top of the base round the foot ring is still drawn.
 */
public final class LandingPodBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<LandingPodBlock> CODEC = simpleCodec(LandingPodBlock::new);
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    /**
     * The foot ring and the hull: art's capsule (B, #84) as laid out on #89, the same from every side. No floor plate:
     * the pod stands on its base, whose top shows round the ring.
     */
    private static final VoxelShape LOWER = Shapes.or(box(1, 0, 1, 15, 1, 15), box(2, 1, 2, 14, 16, 14));
    /** The hull's top, the shoulder, the nose and the beacon. */
    private static final VoxelShape UPPER = Shapes.or(box(2, 0, 2, 14, 2, 14), box(3, 2, 3, 13, 8, 13),
            box(5, 8, 5, 11, 11, 11), box(7, 11, 7, 9, 13, 9));

    public LandingPodBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected MapCodec<LandingPodBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    /** Where the pod at {@code pos} stands: its lower half's position, whichever half {@code state} is. */
    public static BlockPos base(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) PodScreens.open(sp, base(state, pos));
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    /** A half whose other half has gone goes too (and drops the pod if it is the lower one). */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        Direction towardsOther = half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
        if (direction != towardsOther) return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
        return neighbour.is(this) && neighbour.getValue(HALF) != half ? neighbour.setValue(HALF, half) : Blocks.AIR.defaultBlockState();
    }

    /**
     * Broken from above by a player who gets no drop (creative): the lower half goes quietly too. Otherwise the lower
     * half, left alone, breaks and drops the pod by itself ({@link #updateShape}).
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && state.getValue(HALF) == DoubleBlockHalf.UPPER
                && (player.isCreative() || !player.hasCorrectToolForDrops(state, level, pos))) {
            BlockPos below = pos.below();
            BlockState lower = level.getBlockState(below);
            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, below, Block.getId(lower));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
