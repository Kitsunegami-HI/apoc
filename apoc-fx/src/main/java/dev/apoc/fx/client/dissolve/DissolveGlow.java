package dev.apoc.fx.client.dissolve;

import java.util.Arrays;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/**
 * The glowing band of this frame: one quad over each glowing cell, a little larger and lifted off the surface, in
 * camera-relative world coordinates. Gathered while the world draws, drawn by {@link DissolveOverlay} after it, over
 * the finished picture.
 */
final class DissolveGlow {
    /** Floats per corner: position, then the colour's bits. */
    static final int STRIDE = 4;
    private static final float GROW = 1.15f, LIFT = 0.004f;
    /** Past this many quads in one frame the rest do not glow. */
    private static final int MAX_QUADS = 1 << 16;
    /** The colour the hottest part leans to: a warm white. */
    private static final int HOT = 0xFFF0D0;

    private static float[] data = new float[STRIDE * 4 * 1024];
    private static int size;

    private DissolveGlow() {}

    /** Nothing dissolves any more: let a large array go. */
    static void trim() {
        size = 0;
        if (data.length > STRIDE * 4 * 1024) data = new float[STRIDE * 4 * 1024];
    }

    static void clear() {
        size = 0;
    }

    static boolean empty() {
        return size == 0;
    }

    static float[] data() {
        return data;
    }

    /** Floats in use. */
    static int size() {
        return size;
    }

    /** The colour of the band {@code heat} (0 to 1) of the way to its edge, as ARGB. */
    static int argb(int color, float heat) {
        int rgb = lerpColor(color, lerpColor(color, HOT, 0.7f), heat * heat * heat);
        int alpha = Mth.clamp(Math.round((0.15f + 0.6f * heat * heat) * 255), 0, 255);
        return alpha << 24 | rgb & 0xFFFFFF;
    }

    static int lerpColor(int a, int b, float t) {
        return FastColor.ARGB32.color(0,
                Math.round(Mth.lerp(t, FastColor.ARGB32.red(a), FastColor.ARGB32.red(b))),
                Math.round(Mth.lerp(t, FastColor.ARGB32.green(a), FastColor.ARGB32.green(b))),
                Math.round(Mth.lerp(t, FastColor.ARGB32.blue(a), FastColor.ARGB32.blue(b))));
    }

    /**
     * A glowing cell with corners {@code a b c d} (camera-relative) facing {@code n}: grown a little from its middle so
     * neighbouring cells join up, and lifted off the surface.
     */
    static void cell(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
                     float nx, float ny, float nz, int argb) {
        float mx = (ax + bx + cx + dx) / 4, my = (ay + by + cy + dy) / 4, mz = (az + bz + cz + dz) / 4;
        // A face turned away from the camera is culled on the model: its glow, seen through a hole, would hang in the air.
        if (mx * nx + my * ny + mz * nz > 0) return;
        if (size >= MAX_QUADS * 4 * STRIDE) return;
        if (size + 4 * STRIDE > data.length) data = Arrays.copyOf(data, data.length * 2);
        float c = Float.intBitsToFloat(argb);
        corner(mx, my, mz, ax, ay, az, nx, ny, nz, c);
        corner(mx, my, mz, bx, by, bz, nx, ny, nz, c);
        corner(mx, my, mz, cx, cy, cz, nx, ny, nz, c);
        corner(mx, my, mz, dx, dy, dz, nx, ny, nz, c);
    }

    private static void corner(float mx, float my, float mz, float x, float y, float z, float nx, float ny, float nz, float color) {
        data[size++] = mx + (x - mx) * GROW + nx * LIFT;
        data[size++] = my + (y - my) * GROW + ny * LIFT;
        data[size++] = mz + (z - mz) * GROW + nz * LIFT;
        data[size++] = color;
    }
}
