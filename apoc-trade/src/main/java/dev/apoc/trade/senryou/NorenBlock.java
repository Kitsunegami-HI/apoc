package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One panel of the stall's noren: dark teal cloth on a bamboo rod near the block's {@link #FACING} side, its letter
 * ({@link #GLYPH}) dyed white on the side it faces; it hangs two pixels below its block. Side by side, 千 両 屋.
 */
public final class NorenBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<NorenBlock> CODEC = simpleCodec(NorenBlock::new);
    public static final EnumProperty<Glyph> GLYPH = EnumProperty.create("glyph", Glyph.class);
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        VoxelShape north = Block.box(0, -2, 3, 16, 13, 4);
        for (Direction d : Direction.Plane.HORIZONTAL) SHAPES.put(d, FixtureShapes.turned(north, d));
    }

    public NorenBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(GLYPH, Glyph.SEN));
    }

    @Override
    protected MapCodec<NorenBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GLYPH);
    }

    /** The letter on a panel: 千 (sen), 両 (ryō), 屋 (ya). */
    public enum Glyph implements StringRepresentable {
        SEN, RYO, YA;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
