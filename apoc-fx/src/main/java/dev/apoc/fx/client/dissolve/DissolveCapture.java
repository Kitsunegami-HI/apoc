package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Stands in for a real buffer while a dissolving model draws, then cuts what it caught into small cells and passes on
 * the ones still there. Every model goes through here the same way: mob models, armour, held items, block models.
 * Noise is read by texture position, so holes stay on the skin as the model moves.
 *
 * <p>How many cells: up to four a texel close by, fewer with distance ({@code density}), and never more in one frame
 * than {@link #FRAME_CELLS} for the picture and {@link #SHADOW_CELLS} for a shader pack's shadow pass, all dissolving
 * entities together. A capture that does not fit even one cell a face is not cut: it is drawn whole until halfway and
 * not at all after.
 */
final class DissolveCapture implements VertexConsumer {
    /** Per vertex: position, colour, uv, overlay, light, normal. */
    private static final int STRIDE = 11;
    /** Cells along a texel's edge at full density: four per texel. */
    private static final float PER_TEXEL = 2;
    /** Without a known texture, cells per block along an edge at full density: half a model pixel. */
    private static final float CELLS_PER_BLOCK = 32;
    private static final int MAX_CELLS = 64;
    /** Cells all dissolving entities may be cut into in one frame, for the picture and for a shadow pass. */
    static final int FRAME_CELLS = 120_000, SHADOW_CELLS = 40_000;
    /** A face whose fourth corner is further than this (a share of its size) from where a parallelogram's would be. */
    private static final float SKEW = 0.01f;

    private static int frameLeft = FRAME_CELLS, shadowLeft = SHADOW_CELLS;
    private static int cutThisFrame, cutLastFrame;
    /** Cells asked for this frame at the density each entity wanted, for the picture and for the shadow pass. */
    private static long wantedMain, wantedShadow;
    /**
     * What this frame's densities are multiplied by: from what was asked for in the last frame, so that all dissolving
     * entities fit the budget together, each a little coarser, rather than the first ones drawn taking it all.
     */
    private static float shareMain = 1, shareShadow = 1;

    private float[] in = new float[STRIDE * 4 * 64];
    private int vertices;
    private final Vector3f p = new Vector3f();

    /** A new frame: the budgets are full again, shared out by what the last frame asked for. */
    static void newFrame() {
        cutLastFrame = cutThisFrame;
        cutThisFrame = 0;
        frameLeft = FRAME_CELLS;
        shadowLeft = SHADOW_CELLS;
        shareMain = share(wantedMain, FRAME_CELLS);
        shareShadow = share(wantedShadow, SHADOW_CELLS);
        wantedMain = wantedShadow = 0;
    }

    /** The density factor that brings {@code wanted} cells within {@code budget} (cells go with its square). */
    static float share(long wanted, int budget) {
        return wanted <= budget ? 1 : (float) Math.sqrt(0.9 * budget / wanted);
    }

    /** Cells entities were cut into in the last frame (for development scenes). */
    static int cellsLastFrame() {
        return cutLastFrame;
    }

    boolean empty() {
        return vertices < 4;
    }

    void reset() {
        vertices = 0;
    }


    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if ((vertices + 1) * STRIDE > in.length) in = Arrays.copyOf(in, in.length * 2);
        int o = vertices++ * STRIDE;
        in[o] = x;
        in[o + 1] = y;
        in[o + 2] = z;
        in[o + 3] = Float.intBitsToFloat(-1);
        in[o + 4] = 0;
        in[o + 5] = 0;
        in[o + 6] = Float.intBitsToFloat(OverlayTexture.NO_OVERLAY);
        in[o + 7] = Float.intBitsToFloat(LightTexture.FULL_BRIGHT);
        in[o + 8] = 0;
        in[o + 9] = 1;
        in[o + 10] = 0;
        return this;
    }

    private int last() {
        return (vertices - 1) * STRIDE;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        in[last() + 3] = Float.intBitsToFloat(FastColor.ARGB32.color(a, r, g, b));
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        in[last() + 4] = u;
        in[last() + 5] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        in[last() + 6] = Float.intBitsToFloat(u & 0xFFFF | v << 16);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        in[last() + 7] = Float.intBitsToFloat(u & 0xFFFF | v << 16);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        in[last() + 8] = x;
        in[last() + 9] = y;
        in[last() + 10] = z;
        return this;
    }

    /**
     * Cuts what was caught and writes the cells still there to {@code out}, then forgets it. Positions are as drawn;
     * {@code toPattern} takes them to the dissolve's pattern space.
     *
     * @param density 1 for four cells a texel, less for fewer (a far entity), 0 for no cutting at all
     * @param main    the picture (true) or a shader pack's shadow pass; only the picture glows, and when it does the
     *                positions are camera-relative world coordinates, {@code cameraX…} being the camera
     */
    void cut(Dissolve dissolve, @Nullable DissolveSkin skin, Matrix4f toPattern, double now, VertexConsumer out, float density, boolean main,
             double cameraX, double cameraY, double cameraZ, long frame, long tick) {
        try {
            float threshold = dissolve.threshold(now);
            int width = skin != null ? skin.width : 64, height = skin != null ? skin.height : 64;
            float scale = density;
            int left = main ? frameLeft : shadowLeft;
            if (scale > 0) {
                long wanted = planned(skin, scale);
                if (main) wantedMain += wanted;
                else wantedShadow += wanted;
                scale *= main ? shareMain : shareShadow;
                // Should the share still not fit what is left of this frame's budget (more came into sight), fewer yet;
                // not even one cell a face: not cut at all.
                long planned = planned(skin, scale);
                if (planned > left) scale *= (float) Math.sqrt((double) left / planned);
                if (planned(skin, scale) > left) scale = 0;
            }
            if (scale <= 0) {
                whole(dissolve, now, out);
                return;
            }
            float[] v = in;
            int used = 0;
            for (int q = 0; q + 3 < vertices; q += 4) {
                int a = q * STRIDE, b = a + STRIDE, c = b + STRIDE, d = c + STRIDE;
                float ex = v[b] - v[a], ey = v[b + 1] - v[a + 1], ez = v[b + 2] - v[a + 2];
                float fx = v[d] - v[a], fy = v[d + 1] - v[a + 1], fz = v[d + 2] - v[a + 2];
                if (!parallelogram(v, a, b, c, d)) {
                    // A triangle written as a quad (its last corner twice), or a bent face: cutting it as a
                    // parallelogram would draw the wrong shape, so it is drawn as it is.
                    if (dissolve.progress(now) < 0.5f) for (int k = a; k <= d; k += STRIDE) emit(out, v, k);
                    continue;
                }
                float du1 = v[b + 4] - v[a + 4], dv1 = v[b + 5] - v[a + 5], du3 = v[d + 4] - v[a + 4], dv3 = v[d + 5] - v[a + 5];
                int ns = cells(Mth.sqrt(ex * ex + ey * ey + ez * ez), du1, dv1, skin, scale);
                int nt = cells(Mth.sqrt(fx * fx + fy * fy + fz * fz), du3, dv3, skin, scale);
                used += ns * nt;
                float nx = v[a + 8], ny = v[a + 9], nz = v[a + 10];
                boolean even = sameColorAndLight(v, a, b, c, d);
                for (int i = 0; i < ns; i++) {
                    for (int j = 0; j < nt; j++) {
                        float s0 = i / (float) ns, s1 = (i + 1f) / ns, t0 = j / (float) nt, t1 = (j + 1f) / nt;
                        float sc = (s0 + s1) / 2, tc = (t0 + t1) / 2;
                        float uc = v[a + 4] + sc * du1 + tc * du3, vc = v[a + 5] + sc * dv1 + tc * dv3;
                        if (skin != null && !skin.solid(uc, vc)) continue;
                        float cx = v[a] + sc * ex + tc * fx, cy = v[a + 1] + sc * ey + tc * fy, cz = v[a + 2] + sc * ez + tc * fz;
                        toPattern.transformPosition(cx, cy, cz, p);
                        dissolve.include(p.x, p.y, p.z);
                        float noise = skin != null ? skin.noise(uc, vc) : DissolveNoise.uv(uc, vc, width, height);
                        float value = dissolve.value(p.x, p.y, p.z, noise);
                        if (value <= threshold) continue;
                        corner(out, v, a, b, c, d, even, ex, ey, ez, fx, fy, fz, du1, dv1, du3, dv3, s0, t0);
                        corner(out, v, a, b, c, d, even, ex, ey, ez, fx, fy, fz, du1, dv1, du3, dv3, s1, t0);
                        corner(out, v, a, b, c, d, even, ex, ey, ez, fx, fy, fz, du1, dv1, du3, dv3, s1, t1);
                        corner(out, v, a, b, c, d, even, ex, ey, ez, fx, fy, fz, du1, dv1, du3, dv3, s0, t1);
                        float heat = Dissolve.heat(value, threshold);
                        if (!main || heat <= 0) continue;
                        DissolveGlow.cell(
                                v[a] + s0 * ex + t0 * fx, v[a + 1] + s0 * ey + t0 * fy, v[a + 2] + s0 * ez + t0 * fz,
                                v[a] + s1 * ex + t0 * fx, v[a + 1] + s1 * ey + t0 * fy, v[a + 2] + s1 * ez + t0 * fz,
                                v[a] + s1 * ex + t1 * fx, v[a + 1] + s1 * ey + t1 * fy, v[a + 2] + s1 * ez + t1 * fz,
                                v[a] + s0 * ex + t1 * fx, v[a + 1] + s0 * ey + t1 * fy, v[a + 2] + s0 * ez + t1 * fz,
                                nx, ny, nz, DissolveGlow.argb(dissolve.color, heat));
                        dissolve.sample(cameraX + cx, cameraY + cy, cameraZ + cz, nx, ny, nz, frame, tick);
                    }
                }
            }
            if (main) frameLeft -= used;
            else shadowLeft -= used;
            cutThisFrame += used;
        } finally {
            vertices = 0;
        }
    }

    /** Not cut: the faces as they were until halfway, nothing after. */
    private void whole(Dissolve dissolve, double now, VertexConsumer out) {
        if (dissolve.progress(now) >= 0.5f) return;
        for (int q = 0; q + 3 < vertices; q += 4) {
            for (int k = q * STRIDE; k < (q + 4) * STRIDE; k += STRIDE) emit(out, in, k);
        }
    }

    /** How many cells the caught faces come to at {@code scale}. */
    private long planned(@Nullable DissolveSkin skin, float scale) {
        long n = 0;
        float[] v = in;
        for (int q = 0; q + 3 < vertices; q += 4) {
            int a = q * STRIDE, b = a + STRIDE, d = a + 3 * STRIDE;
            float ex = v[b] - v[a], ey = v[b + 1] - v[a + 1], ez = v[b + 2] - v[a + 2];
            float fx = v[d] - v[a], fy = v[d + 1] - v[a + 1], fz = v[d + 2] - v[a + 2];
            n += (long) cells(Mth.sqrt(ex * ex + ey * ey + ez * ez), v[b + 4] - v[a + 4], v[b + 5] - v[a + 5], skin, scale)
                    * cells(Mth.sqrt(fx * fx + fy * fy + fz * fz), v[d + 4] - v[a + 4], v[d + 5] - v[a + 5], skin, scale);
        }
        return n;
    }

    /** Whether a + c = b + d: the face is a parallelogram (a rectangle, as model faces are). */
    private static boolean parallelogram(float[] v, int a, int b, int c, int d) {
        float x = v[a] + v[c] - v[b] - v[d], y = v[a + 1] + v[c + 1] - v[b + 1] - v[d + 1], z = v[a + 2] + v[c + 2] - v[b + 2] - v[d + 2];
        float sx = v[c] - v[a], sy = v[c + 1] - v[a + 1], sz = v[c + 2] - v[a + 2];
        float size = sx * sx + sy * sy + sz * sz;
        return x * x + y * y + z * z <= SKEW * SKEW * Math.max(size, 1e-8f);
    }

    private static boolean sameColorAndLight(float[] v, int a, int b, int c, int d) {
        return v[a + 3] == v[b + 3] && v[a + 3] == v[c + 3] && v[a + 3] == v[d + 3]
                && v[a + 7] == v[b + 7] && v[a + 7] == v[c + 7] && v[a + 7] == v[d + 7];
    }

    /** Cells along one edge: by texels when the texture is known, else by length; {@code scale} 1 is four a texel. */
    private static int cells(float length, float du, float dv, @Nullable DissolveSkin skin, float scale) {
        float n = skin != null ? Math.max(Math.abs(du) * skin.width, Math.abs(dv) * skin.height) * PER_TEXEL : length * CELLS_PER_BLOCK;
        return Mth.clamp(Math.round(n * scale), 1, MAX_CELLS);
    }

    private static void emit(VertexConsumer out, float[] v, int k) {
        out.addVertex(v[k], v[k + 1], v[k + 2], Float.floatToRawIntBits(v[k + 3]), v[k + 4], v[k + 5],
                Float.floatToRawIntBits(v[k + 6]), Float.floatToRawIntBits(v[k + 7]), v[k + 8], v[k + 9], v[k + 10]);
    }

    /**
     * One corner of a cell, at {@code s t} across the face. Colour and light are blended from the face's four corners
     * when they differ (block models carry ambient occlusion in them).
     */
    private static void corner(VertexConsumer out, float[] v, int a, int b, int c, int d, boolean even,
                               float ex, float ey, float ez, float fx, float fy, float fz,
                               float du1, float dv1, float du3, float dv3, float s, float t) {
        int color = Float.floatToRawIntBits(v[a + 3]), light = Float.floatToRawIntBits(v[a + 7]);
        if (!even) {
            color = blendColor(Float.floatToRawIntBits(v[a + 3]), Float.floatToRawIntBits(v[b + 3]),
                    Float.floatToRawIntBits(v[c + 3]), Float.floatToRawIntBits(v[d + 3]), s, t);
            light = blendLight(Float.floatToRawIntBits(v[a + 7]), Float.floatToRawIntBits(v[b + 7]),
                    Float.floatToRawIntBits(v[c + 7]), Float.floatToRawIntBits(v[d + 7]), s, t);
        }
        out.addVertex(v[a] + s * ex + t * fx, v[a + 1] + s * ey + t * fy, v[a + 2] + s * ez + t * fz, color,
                v[a + 4] + s * du1 + t * du3, v[a + 5] + s * dv1 + t * dv3,
                Float.floatToRawIntBits(v[a + 6]), light, v[a + 8], v[a + 9], v[a + 10]);
    }

    /** Bilinear across a face whose corners run a (0,0), b (1,0), c (1,1), d (0,1). */
    private static float bilinear(float a, float b, float c, float d, float s, float t) {
        return Mth.lerp(t, Mth.lerp(s, a, b), Mth.lerp(s, d, c));
    }

    private static int blendColor(int a, int b, int c, int d, float s, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            float x = bilinear(a >>> shift & 0xFF, b >>> shift & 0xFF, c >>> shift & 0xFF, d >>> shift & 0xFF, s, t);
            out |= Mth.clamp(Math.round(x), 0, 255) << shift;
        }
        return out;
    }

    private static int blendLight(int a, int b, int c, int d, float s, float t) {
        int block = Math.round(bilinear(a & 0xFFFF, b & 0xFFFF, c & 0xFFFF, d & 0xFFFF, s, t));
        int sky = Math.round(bilinear(a >>> 16, b >>> 16, c >>> 16, d >>> 16, s, t));
        return block & 0xFFFF | sky << 16;
    }
}
