package dev.apoc.facility.kit;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.military.SurfaceDecalBlock;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A mark on a floor, a wall or a ceiling ({@link SurfaceDecalBlock}) that may come in several looks. */
public class DecalBlock extends SurfaceDecalBlock {
    public DecalBlock(@Nullable Look<?> look, Properties properties) {
        super(Look.give(look == null ? null : look.property(), properties));
        if (look != null) registerDefaultState(look.usual(defaultBlockState()));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        if (Look.given() != null) builder.add(Look.given());
    }
}
