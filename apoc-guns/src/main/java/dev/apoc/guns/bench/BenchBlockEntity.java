package dev.apoc.guns.bench;

import dev.apoc.guns.ApocGuns;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A bench's lever, for all to see: down and up again, while someone pulls it. It keeps nothing. */
public final class BenchBlockEntity extends BlockEntity {
    /** The block event: 1 as it is pulled, 0 as it is let go. */
    static final int PULLED = 0;
    /** How far it springs back in a tick, of all the way. */
    private static final float BACK = 0.25F;

    private boolean pulled;
    private int ticks;
    private float down, was;

    public BenchBlockEntity(BlockPos at, BlockState state) {
        super(ApocGuns.BENCH_ENTITY.get(), at, state);
    }

    @Override
    public boolean triggerEvent(int event, int is) {
        if (event != PULLED) return super.triggerEvent(event, is);
        pulled = is == 1;
        ticks = 0;
        return true;
    }

    public boolean pulled() {
        return pulled;
    }

    /** A tick, on a client. */
    void tick() {
        if (ticks >= Lever.LENGTH * Lever.STROKES) pulled = false; // it is never held for longer: whoever it is of is too far to hear
        was = down;
        down = Math.max(pulled ? (ticks++ % Lever.LENGTH + 1) / (float) Lever.LENGTH : 0, down - BACK);
    }

    /** How far down it is, from 0 to 1. */
    public float down(float partialTick) {
        return Mth.lerp(partialTick, was, down);
    }
}
