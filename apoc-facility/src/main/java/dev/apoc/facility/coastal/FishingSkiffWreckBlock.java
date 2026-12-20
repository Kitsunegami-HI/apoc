package dev.apoc.facility.coastal;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

/**
 * Small weathered coastal fishing skiff wreck, 2 cells wide, 2 high and 4 long (16 cells):
 * wooden plank hull, bow gunwale, rowing benches, and stern outboard motor.
 * Waterloggable so ocean water laps directly against the raised hull with no air gap.
 */
public final class FishingSkiffWreckBlock extends WreckVehicleBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<FishingSkiffWreckBlock> CODEC = simpleCodec(FishingSkiffWreckBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 15);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final List<AABB> BODY = List.of(
            new AABB(4, 0, 2, 28, 27, 18),
            new AABB(2, 0, 18, 30, 26, 55),
            new AABB(2, 0, 55, 30, 31.9, 63.5));

    public FishingSkiffWreckBlock(Properties properties) {
        super(2, 2, 4, BODY, properties);
        registerDefaultState(defaultBlockState().setValue(WATERLOGGED, false));
    }

    @Override
    protected IntegerProperty part() {
        return PART;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WATERLOGGED);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighborState,
            LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, dir, neighborState, level, pos, neighborPos);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        boolean wet = context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER;
        return state.setValue(WATERLOGGED, wet);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int part = 1; part < cells(); part++) {
            BlockPos cellPos = cell(pos, facing, part);
            boolean wet = level.getFluidState(cellPos).getType() == Fluids.WATER;
            level.setBlock(cellPos, state.setValue(part(), part).setValue(WATERLOGGED, wet), Block.UPDATE_ALL);
        }
    }
}
