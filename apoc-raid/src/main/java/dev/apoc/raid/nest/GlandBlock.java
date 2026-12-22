package dev.apoc.raid.nest;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A gland that lights a wild nest for as long as its core lives ({@link Nests} puts them out). {@code facing} is away from what it sits on. */
public class GlandBlock extends DirectionalBlock {
    public static final MapCodec<GlandBlock> CODEC = simpleCodec(GlandBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final int LIGHT = 12;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Map.of(
            Direction.UP, Block.box(2, 0, 2, 14, 8, 14), Direction.DOWN, Block.box(2, 8, 2, 14, 16, 14),
            Direction.NORTH, Block.box(2, 2, 8, 14, 14, 16), Direction.SOUTH, Block.box(2, 2, 0, 14, 14, 8),
            Direction.WEST, Block.box(8, 2, 2, 16, 14, 14), Direction.EAST, Block.box(0, 2, 2, 8, 14, 14)));

    public GlandBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(LIT, true));
    }

    @Override
    protected MapCodec<GlandBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }
}
