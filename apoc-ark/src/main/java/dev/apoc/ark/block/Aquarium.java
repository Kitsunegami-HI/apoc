package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** One non-ticking display at the foot of the aquarium. No living entities, inventory or packets. */
public final class Aquarium extends Block implements EntityBlock {
    private static final MapCodec<Aquarium> CODEC = simpleCodec(Aquarium::new);

    Aquarium(Properties props) { super(props); }

    @Override protected MapCodec<Aquarium> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Display(pos, state); }

    public static final class Display extends BlockEntity {
        public Display(BlockPos pos, BlockState state) {
            super(ArkBlocks.AQUARIUM_DISPLAY.get(), pos, state);
        }
    }
}
