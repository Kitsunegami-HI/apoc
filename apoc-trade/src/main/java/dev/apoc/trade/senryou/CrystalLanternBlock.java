package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A brass lantern with a cyan mana crystal floating in it, on the truck's roof: the brightest thing on the street. */
public final class CrystalLanternBlock extends Block {
    public static final MapCodec<CrystalLanternBlock> CODEC = simpleCodec(CrystalLanternBlock::new);
    private static final VoxelShape SHAPE = Block.box(3.5, 0, 3.5, 12.5, 16, 12.5);

    public CrystalLanternBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<CrystalLanternBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
