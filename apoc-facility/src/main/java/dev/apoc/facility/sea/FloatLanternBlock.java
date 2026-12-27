package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.kit.Ice;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PropBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/**
 * A paper lantern that was let go on the water: it floats there and is in nobody's way, or it is {@code frozen} into black ice,
 * which then fills its block as {@link ClearIceBlock} does, and no water gets in.
 */
public class FloatLanternBlock extends PropBlock {
    public static final Look<SeaLooks.Lantern> SAYS = SeaLooks.LANTERN;
    public static final BooleanProperty FROZEN = BooleanProperty.create("frozen");

    public FloatLanternBlock(String id, Properties properties) {
        super(id, false, SAYS, properties);
        registerDefaultState(defaultBlockState().setValue(FROZEN, true));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    /** Let go on water it floats; anywhere else it is as it was found. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FROZEN, context.getLevel().getFluidState(context.getClickedPos()).isEmpty());
    }

    @Override
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return !state.getValue(FROZEN) && super.canPlaceLiquid(player, level, pos, state, fluid);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return !state.getValue(FROZEN) && super.placeLiquid(level, pos, state, fluid);
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, entity, tool);
        if (state.getValue(FROZEN)) Ice.dugOut(level, pos);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return state.getValue(FROZEN) && ClearIceBlock.fills(neighbor);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FROZEN);
    }
}
