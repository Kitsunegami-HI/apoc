package dev.apoc.facility.light;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.PowerStateBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A lamp that lights what is far from it while it is on, with points of light of its own ({@link LightPointBlock}). It
 * works out where they go when it is switched, broken, taken away or loaded, and looks again now and then (a wall may
 * be gone): by a scheduled tick, so only with players about, and at no cost in between.
 */
public class LampBlock extends PowerStateBlock implements EntityBlock {
    public static final MapCodec<LampBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            LampKind.CODEC.fieldOf("kind").forGetter(b -> b.kind),
            propertiesCodec()
    ).apply(i, LampBlock::new));

    /** Ticks from one look to the next, and to the next while it waits for chunks to load. */
    static final int LOOK_AGAIN = 200, WAITING = 20;

    private final LampKind kind;

    public LampBlock(LampKind kind, Properties properties) {
        super(HorizontalPropBlock.ShapePreset.SEARCHLIGHT, false, true, properties);
        this.kind = kind;
    }

    public LampKind kind() {
        return kind;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LampBlockEntity(pos, state);
    }

    /** Switched, broken or turned: at once. One newly there has no block entity yet, and begins when that loads. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (old.is(this) && level instanceof ServerLevel server) look(state, server, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.tick(state, level, pos, random);
        look(state, level, pos);
    }

    private void look(BlockState state, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof LampBlockEntity lamp)) return;
        int next = lamp.refresh(level, state);
        if (next > 0) level.scheduleTick(pos, this, next);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof LampBlockEntity lamp) lamp.clear(server);
        super.onRemove(state, level, pos, now, moved);
    }
}
