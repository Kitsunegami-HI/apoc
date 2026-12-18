package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A white calico maneki-neko on a red cushion, beckoning, a gold koban in her other paw; she faces {@link #FACING}.
 * {@link #LOW}: she sits half a block lower, on a counter half a block up from the floor of the block under her (the
 * truck's counter is).
 */
public final class ManekiNekoBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ManekiNekoBlock> CODEC = simpleCodec(ManekiNekoBlock::new);
    public static final BooleanProperty LOW = BooleanProperty.create("low");
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 14, 13);
    private static final VoxelShape SHAPE_LOW = Block.box(3, -8, 3, 13, 6, 13);

    public ManekiNekoBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LOW, false));
    }

    @Override
    protected MapCodec<ManekiNekoBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(LOW) ? SHAPE_LOW : SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOW);
    }
}
