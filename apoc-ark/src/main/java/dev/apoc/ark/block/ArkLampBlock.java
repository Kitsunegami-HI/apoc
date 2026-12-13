package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A freestanding lamp with the same support rules as a floor torch. */
public final class ArkLampBlock extends BaseTorchBlock {
    private static final MapCodec<ArkLampBlock> CODEC = simpleCodec(ArkLampBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(Block.box(5, 0, 5, 11, 2, 11),
            Block.box(7, 2, 7, 9, 8, 9), Block.box(6, 8, 6, 10, 13, 10), Block.box(5, 13, 5, 11, 14, 11));

    public ArkLampBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<ArkLampBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
