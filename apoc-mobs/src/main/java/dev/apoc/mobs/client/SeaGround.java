package dev.apoc.mobs.client;

import dev.apoc.mobs.horde.Footing;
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
    /** How steep they heap against a wall, and how steep the land may be, in blocks a block; and how high a wall they get over. So many of them there are where the heaps are
     * no steeper: with fewer there is less to climb on. */
    private static final float HEAP = 2.5F, MANY = 1500, SLOPE = 1.2F, HIGHEST = 16, STEP = 1.3F;

    private static final class Field {
        final int x, z;
        final float[] top = new float[ACROSS * ACROSS];
        /** The land itself, before they heap up on it; and the same but for what is too high for them. */
        float[] land, bare;
        final int[] light = new int[ACROSS * ACROSS];
        Footing footing;

        Field(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private @Nullable Field reading, ready;
    private @Nullable CompletableFuture<Field> heaping;
    private int next;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    /** Once a tick; {@code many} is how many there are of them. */
    void tick(ClientLevel level, double x, double z, int many) {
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
        heaping = CompletableFuture.supplyAsync(() -> heap(read, HEAP / Mth.clamp(many / MANY, 0.05F, 1)), Util.backgroundExecutor());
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
    private static Field heap(Field f, float steep) {
        f.land = f.top.clone();
        f.footing = new Footing(f.x + OUT, f.z + OUT, (x, z) -> f.top[(z - f.z) * ACROSS + x - f.x]);
        float[] low = f.top.clone();
        for (int i = 0; i < low.length; i++) if (Float.isNaN(low[i])) low[i] = Float.POSITIVE_INFINITY;
        spread(low, SLOPE, false);
        float[] top = f.top;
        for (int i = 0; i < top.length; i++) {
            if (Float.isNaN(top[i])) top[i] = Float.NEGATIVE_INFINITY;
            else if (top[i] - low[i] > HIGHEST) top[i] = low[i];
        }
        f.bare = top.clone();
        spread(top, steep, true);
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

    /** How high one stands who came there on foot, where that can be told ({@link Footing}): on the ground, and nobody hangs on a wall; NaN where none can have come. */
    float walked(double x, double z) {
        if (!ready.footing.has(x, z)) return Float.NaN;
        if (!ready.footing.looked(x, z)) return height(x, z);
        int cx = Mth.floor(x) - ready.x, cz = Mth.floor(z) - ready.z;
        if (cx < 1 || cz < 1 || cx >= ACROSS - 1 || cz >= ACROSS - 1) return Float.NaN;
        float here = ready.land[cz * ACROSS + cx];
        // Up and down a slope it does not go by jerks.
        float fx = (float) (x - Math.floor(x)) - 0.5F, fz = (float) (z - Math.floor(z)) - 0.5F;
        float beside = ready.land[cz * ACROSS + cx + (fx > 0 ? 1 : -1)], before = ready.land[(cz + (fz > 0 ? 1 : -1)) * ACROSS + cx];
        float h = here;
        if (Math.abs(beside - here) <= STEP) h += (beside - here) * Math.abs(fx);
        if (Math.abs(before - here) <= STEP) h += (before - here) * Math.abs(fz);
        return h;
    }

    /** How high one stands who is not one of many: near by as {@link #walked}, further off on the land or a roof; NaN where that is not known. */
    float bare(double x, double z) {
        if (ready.footing.looked(x, z)) return walked(x, z);
        return known(x, z) ? ready.bare[(Mth.floor(z) - ready.z) * ACROSS + Mth.floor(x) - ready.x] : Float.NaN;
    }

    /** Whether this client has the land there. */
    boolean known(double x, double z) {
        int cx = Mth.floor(x) - ready.x, cz = Mth.floor(z) - ready.z;
        return cx >= 1 && cz >= 1 && cx < ACROSS - 1 && cz < ACROSS - 1 && !Float.isNaN(ready.land[cz * ACROSS + cx]);
    }

    Footing footing() {
        return ready.footing;
    }

    int light(double x, double z) {
        int cx = Mth.clamp(Mth.floor(x) - ready.x, 0, ACROSS - 1), cz = Mth.clamp(Mth.floor(z) - ready.z, 0, ACROSS - 1);
        return ready.light[cz * ACROSS + cx];
    }
}
