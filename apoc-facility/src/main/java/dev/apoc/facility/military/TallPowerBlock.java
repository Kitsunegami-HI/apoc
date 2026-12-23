package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;

/** A machine two blocks high ({@link PowerStateBlock}), its halves lit, dark or broken together. */
public class TallPowerBlock extends PowerStateBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    protected TallPowerBlock(HorizontalPropBlock.ShapePreset preset, boolean defaultOn, Properties properties) {
        super(preset, false, defaultOn, properties);
        registerDefaultState(defaultBlockState().setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos above = context.getClickedPos().above();
        Player player = context.getPlayer();
        BlockState lower = super.getStateForPlacement(context);
        if (!level.isInWorldBounds(above) || !level.getWorldBorder().isWithinBounds(above)
                || (player != null && !level.mayInteract(player, above))
                || !level.getBlockState(above).canBeReplaced(context)
                || !level.isUnobstructed(lower.setValue(HALF, DoubleBlockHalf.UPPER), above,
                        player == null ? CollisionContext.empty() : CollisionContext.of(player))) {
            return null;
        }
        return lower;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        BlockPos above = pos.above();
        level.setBlock(above, state.setValue(HALF, DoubleBlockHalf.UPPER)
                .setValue(WATERLOGGED, level.getFluidState(above).getType() == Fluids.WATER), Block.UPDATE_ALL);
    }

    /** Each half goes with the other, and is lit, dark or broken as it is: what is done to one is done to both. */
    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockState updated = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        if (direction != (state.getValue(HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN)) return updated;
        if (!neighborState.is(this) || neighborState.getValue(HALF) == state.getValue(HALF)) return Blocks.AIR.defaultBlockState();
        return updated.setValue(STATE, neighborState.getValue(STATE));
    }

    /** Of the looks a machine is drawn with at random, both halves have the same. */
    @Override
    protected long getSeed(BlockState state, BlockPos pos) {
        return Mth.getSeed(pos.getX(), state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.getY() : pos.getY() - 1, pos.getZ());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }
}
