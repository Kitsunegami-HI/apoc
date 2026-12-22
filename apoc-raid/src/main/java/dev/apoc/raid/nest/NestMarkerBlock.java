package dev.apoc.raid.nest;

import com.mojang.serialization.MapCodec;
import dev.apoc.raid.director.SpawnMarkerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A nest marker, for building templates: a nest's core may come here ({@link NestMarkerBlockEntity}). Seen and hit as a spawn marker is: by who holds one. */
public class NestMarkerBlock extends SpawnMarkerBlock {
    public static final MapCodec<NestMarkerBlock> CODEC = simpleCodec(NestMarkerBlock::new);

    public NestMarkerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<NestMarkerBlock> codec() {
        return CODEC;
    }

    @Override
    protected Item held() {
        return Nesting.MARKER_ITEM.get();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NestMarkerBlockEntity(pos, state);
    }
}
