package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A red paper chōchin, lit from inside, hanging by its cord from the top of its block. */
public final class ChochinBlock extends Block {
    public static final MapCodec<ChochinBlock> CODEC = simpleCodec(ChochinBlock::new);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 12, 12);

    public ChochinBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<ChochinBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
