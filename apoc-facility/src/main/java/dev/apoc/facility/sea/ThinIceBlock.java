package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A sheet of ice on the water, too thin to stand on. Whoever walks or stands on it upright cracks it: {@link #GIVES} after a
 * step it has gone by one of its three stages, and where it was at the last of them there is water. Whoever crouches or
 * lies does not, whether a player, a companion or a monster. Its cracks stay.
 */
public class ThinIceBlock extends HalfTransparentBlock implements SimpleWaterloggedBlock {
    /** How far it has given way. */
    public static final IntegerProperty CRACKS = IntegerProperty.create("cracks", 0, 3);
    /** The water it lies on; without it, it is put down dry, over a hole. */
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** Ticks from a step to a crack, and from one crack to the next under somebody who stays: 0.7 s. */
    public static final int GIVES = 14;

    private static final VoxelShape SHEET = Block.box(0, 14, 0, 16, 16, 16);

    public ThinIceBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CRACKS, 0).setValue(WATERLOGGED, true));
    }

    @Override
    protected MapCodec<? extends HalfTransparentBlock> codec() {
        return MapCodec.unit(this);
    }

    /** The game asks this each tick of whatever is on it, also of what stands still. All of it that is under them gives together, or one that stands across two blocks would fall through neither. */
    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (!level.isClientSide && entity instanceof LivingEntity && !spares(entity)) {
            AABB box = entity.getBoundingBox().deflate(1e-5);
            for (BlockPos under : BlockPos.betweenClosed(Mth.floor(box.minX), pos.getY(), Mth.floor(box.minZ), Mth.floor(box.maxX), pos.getY(), Mth.floor(box.maxZ))) {
                if (level.getBlockState(under).is(this) && !level.getBlockTicks().hasScheduledTick(under, this)) level.scheduleTick(under.immutable(), this, GIVES);
            }
        }
        super.stepOn(level, pos, state, entity);
    }

    /** Whoever crouches, a player by the key, a companion only by how she holds herself; and whoever lies: to shoot, because he is down, or senseless. */
    private static boolean spares(Entity entity) {
        Pose pose = entity.getPose();
        return entity.isSteppingCarefully() || pose == Pose.CROUCHING || pose == Pose.SWIMMING || pose == Pose.SLEEPING;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int cracks = state.getValue(CRACKS);
        if (cracks == 3) {
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
            level.removeBlock(pos, false);
            return;
        }
        level.setBlock(pos, state.setValue(CRACKS, cracks + 1), Block.UPDATE_CLIENTS);
        level.playSound(null, pos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.45f, 0.5f + 0.12f * cracks + 0.1f * random.nextFloat());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHEET;
    }

    /** One walks over it, not through the water under it: to those who look for a way it is ground like any other. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CRACKS, WATERLOGGED);
    }
}
