package dev.apoc.mobs.client;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

/**
 * What a {@link dev.apoc.mobs.horde.HordeSea} goes over, as far as this client has the land: for each block square how high
 * they are there. Over low things they pour, heaped against the walls as steep as bodies lie; what is too high for that
 * they go round, or through: from outside there is no telling. It is read a little each tick, all of it in about two seconds.
 */
final class SeaGround {
    /** How far about its middle it reads, in blocks. */
    private static final int OUT = 192, ACROSS = 2 * OUT + 1;
    private static final int A_TICK = 5000;
    /** How steep they heap against a wall, and how steep the land may be, in blocks a block; and how high a wall they get over. */
    private static final float HEAP = 2.5F, SLOPE = 1.2F, HIGHEST = 16;

    private static final class Field {
        final int x, z;
        final float[] top = new float[ACROSS * ACROSS];
        final int[] light = new int[ACROSS * ACROSS];

        Field(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private @Nullable Field reading, ready;
    private @Nullable CompletableFuture<Field> heaping;
    private int next;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    /** Once a tick. */
    void tick(ClientLevel level, double x, double z) {
        if (heaping != null) {
            if (!heaping.isDone()) return;
            ready = heaping.join();
            heaping = null;
        }
        if (reading == null) {
            reading = new Field(Mth.floor(x) - OUT, Mth.floor(z) - OUT);
            next = 0;
        }
        LevelChunk chunk = null;
        // All of it at once the first time: they are in sight already.
        int until = ready == null ? ACROSS * ACROSS : Math.min(ACROSS * ACROSS, next + A_TICK);
        for (; next < until; next++) {
            int cx = reading.x + next % ACROSS, cz = reading.z + next / ACROSS;
            if (chunk == null || chunk.getPos().x != cx >> 4 || chunk.getPos().z != cz >> 4) chunk = level.getChunkSource().getChunkNow(cx >> 4, cz >> 4);
            reading.top[next] = chunk == null ? Float.NaN : ground(chunk, cx, cz);
            if (chunk == null) continue;
            at.set(cx, Mth.ceil(reading.top[next]) + 1, cz);
            reading.light[next] = LightTexture.pack(level.getBrightness(LightLayer.BLOCK, at), level.getBrightness(LightLayer.SKY, at));
        }
        if (next < ACROSS * ACROSS) return;
        Field read = reading;
        reading = null;
        heaping = CompletableFuture.supplyAsync(() -> heap(read), Util.backgroundExecutor());
        if (ready == null) {
            ready = heaping.join();
            heaping = null;
        }
    }

    /** The top of what bears them there: not a tree, and in water up to the neck. */
    private float ground(LevelChunk chunk, int x, int z) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        for (int i = 0; i < 40 && y > chunk.getMinBuildHeight(); i++, y--) {
            BlockState state = chunk.getBlockState(at.set(x, y, z));
            if (!state.getFluidState().isEmpty()) return y + 1 - 1.3F;
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || !state.blocksMotion()) continue;
            return y + 1;
        }
        return y + 1;
    }

    /** Spreads each height out as a cone, twice over: first to tell walls from hills, then to heap them at the walls. */
    private static Field heap(Field f) {
        float[] low = f.top.clone();
        for (int i = 0; i < low.length; i++) if (Float.isNaN(low[i])) low[i] = Float.POSITIVE_INFINITY;
        spread(low, SLOPE, false);
        float[] top = f.top;
        for (int i = 0; i < top.length; i++) {
            if (Float.isNaN(top[i])) top[i] = Float.NEGATIVE_INFINITY;
            else if (top[i] - low[i] > HIGHEST) top[i] = low[i];
        }
        spread(top, HEAP, true);
        return f;
    }

    private static void spread(float[] h, float slope, boolean up) {
        for (int pass = 0; pass < 2; pass++) {
            int from = pass == 0 ? 0 : h.length - 1, step = pass == 0 ? 1 : -1;
            for (int n = 0, i = from; n < h.length; n++, i += step) {
                int x = i % ACROSS, z = i / ACROSS;
                float best = h[i];
                int px = x - step, pz = z - step;
                if (px >= 0 && px < ACROSS) best = pick(best, h[i - step], slope, up);
                if (pz >= 0 && pz < ACROSS) {
                    best = pick(best, h[i - step * ACROSS], slope, up);
                    if (px >= 0 && px < ACROSS) best = pick(best, h[i - step * ACROSS - step], slope * 1.4F, up);
                    if (x + step >= 0 && x + step < ACROSS) best = pick(best, h[i - step * ACROSS + step], slope * 1.4F, up);
                }
                h[i] = best;
            }
        }
    }

    private static float pick(float here, float there, float slope, boolean up) {
        return up ? Math.max(here, there - slope) : Math.min(here, there + slope);
    }

    boolean ready() {
        return ready != null;
    }

    /** How high one there is; NaN where there is no land to see. */
    float height(double x, double z) {
        double fx = x - ready.x - 0.5, fz = z - ready.z - 0.5;
        int cx = Mth.floor(fx), cz = Mth.floor(fz);
        if (cx < 0 || cz < 0 || cx >= ACROSS - 1 || cz >= ACROSS - 1) return Float.NaN;
        int i = cz * ACROSS + cx;
        float[] t = ready.top;
        float a = (float) (fx - cx), b = (float) (fz - cz);
        float h = Mth.lerp(b, Mth.lerp(a, t[i], t[i + 1]), Mth.lerp(a, t[i + ACROSS], t[i + ACROSS + 1]));
        return Float.isInfinite(h) ? Float.NaN : h;
    }

    int light(double x, double z) {
        int cx = Mth.clamp(Mth.floor(x) - ready.x, 0, ACROSS - 1), cz = Mth.clamp(Mth.floor(z) - ready.z, 0, ACROSS - 1);
        return ready.light[cz * ACROSS + cx];
    }
}
