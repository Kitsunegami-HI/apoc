package dev.apoc.fx.client.dissolve;

import java.util.Arrays;
import net.minecraft.util.Mth;

/**
 * The noise a dissolve opens holes by. {@link #uv} reads a tiling table whose values are spread evenly over 0 to 1, so
 * about the same area goes every tick; it sticks to a model's texture, so holes move with the skin as the model
 * animates. {@link #at} is the same kind of cloud in space, so holes run through a block and on into the next.
 */
public final class DissolveNoise {
    private static final int SIZE = 256, MASK = SIZE - 1;
    /** Table cells per texel: one blob of noise is about four texels across. */
    private static final int PER_TEXEL = 4;
    private static final float[] TABLE = table();

    private DissolveNoise() {}

    /** The value at a point of a texture {@code width} by {@code height} pixels, {@code u v} from 0 to 1. */
    public static float uv(float u, float v, int width, int height) {
        return TABLE[(Mth.floor(v * height * PER_TEXEL) & MASK) << 8 | Mth.floor(u * width * PER_TEXEL) & MASK];
    }

    /** The value at a point in space, in blocks: 0 to 1, rarely at either end. */
    public static float at(float x, float y, float z) {
        float n = lattice(x * 3.5f, y * 3.5f, z * 3.5f) * 0.6f
                + lattice(x * 8 + 11, y * 8 + 5, z * 8 + 3) * 0.3f
                + lattice(x * 16 + 7, y * 16 + 13, z * 16 + 1) * 0.1f;
        return Mth.clamp((n - 0.5f) * 2.2f + 0.5f, 0, 1);
    }

    private static float lattice(float x, float y, float z) {
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        float fx = fade(x - ix), fy = fade(y - iy), fz = fade(z - iz);
        return Mth.lerp(fz,
                Mth.lerp(fy, Mth.lerp(fx, hash(ix, iy, iz), hash(ix + 1, iy, iz)), Mth.lerp(fx, hash(ix, iy + 1, iz), hash(ix + 1, iy + 1, iz))),
                Mth.lerp(fy, Mth.lerp(fx, hash(ix, iy, iz + 1), hash(ix + 1, iy, iz + 1)), Mth.lerp(fx, hash(ix, iy + 1, iz + 1), hash(ix + 1, iy + 1, iz + 1))));
    }

    private static float fade(float t) {
        return t * t * (3 - 2 * t);
    }

    private static float hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
    }

    private static float tiled(int x, int y, int cells) {
        float cx = x * cells / (float) SIZE, cy = y * cells / (float) SIZE;
        int ix = Mth.floor(cx), iy = Mth.floor(cy);
        float fx = fade(cx - ix), fy = fade(cy - iy);
        int nx = (ix + 1) % cells, ny = (iy + 1) % cells;
        return Mth.lerp(fy, Mth.lerp(fx, hash(ix, iy, cells), hash(nx, iy, cells)), Mth.lerp(fx, hash(ix, ny, cells), hash(nx, ny, cells)));
    }

    /** Three layers of tiling noise, each value then replaced by its rank, so the values spread evenly. */
    private static float[] table() {
        float[] raw = new float[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) raw[y * SIZE + x] = tiled(x, y, 16) * 0.6f + tiled(x, y, 32) * 0.3f + tiled(x, y, 64) * 0.1f;
        }
        return ranks(raw);
    }

    /** Each value's rank among all of them, from 0 to 1. */
    public static float[] ranks(float[] values) {
        float[] sorted = values.clone();
        Arrays.sort(sorted);
        float[] out = new float[values.length];
        float last = Math.max(1, values.length - 1);
        for (int i = 0; i < values.length; i++) out[i] = Arrays.binarySearch(sorted, values[i]) / last;
        return out;
    }
}
