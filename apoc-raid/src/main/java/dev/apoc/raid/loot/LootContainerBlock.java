package dev.apoc.raid.loot;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The free-standing loot container: whole-block looks and small ones on the floor (a suitcase, a sack, an ammo box),
 * facing the player who placed it, in water or not. See {@link SearchContainerBlock} and {@link LootContainerBlockEntity}.
 */
public class LootContainerBlock extends SearchContainerBlock {
    public static final MapCodec<LootContainerBlock> CODEC = simpleCodec(LootContainerBlock::new);
    public static final EnumProperty<ContainerLook> LOOK = EnumProperty.create("look", ContainerLook.class, ContainerLook.FREE_STANDING);

    public LootContainerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LOOK, ContainerLook.CRATE).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<LootContainerBlock> codec() {
        return CODEC;
    }

    @Override
    public List<ContainerLook> looks() {
        return ContainerLook.FREE_STANDING;
    }

    @Override
    public EnumProperty<ContainerLook> lookProperty() {
        return LOOK;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WATERLOGGED, inWater(context.getLevel(), context.getClickedPos()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOOK, WATERLOGGED);
    }
}
