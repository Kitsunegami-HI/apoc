package dev.apoc.facility.light;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A spot of light in the air where a lamp shines: nothing to see, touch or pick, and anything may take its place. The
 * lamps put them and take them away ({@link LampBlockEntity}); one whose lamp is gone goes by itself, in time.
 *
 * <p>Not air, as vanilla does not put air into a section that has nothing else in it.
 */
public class LightPointBlock extends Block {
    public static final MapCodec<LightPointBlock> CODEC = simpleCodec(LightPointBlock::new);

    public LightPointBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (LampBlockEntity.lit(level, pos, null) == LampBlockEntity.Lit.NO) LampBlockEntity.remove(level, pos);
    }
}
