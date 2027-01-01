package dev.apoc.mobs.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.mobs.ApocMobs;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Pictures of an infected from sixteen sides in each pose of one gait, seen from one height, small, smaller and smallest: what
 * most of a {@link dev.apoc.mobs.horde.HordeSea} are drawn as, four corners each instead of a thousand. They are made from
 * the model, its clothes and its skins themselves as they are first wanted, so they never look other than the infected do:
 * at the size they are made one cannot tell them from it. From far enough one picture is of a few of them together
 * ({@link #KNOTS}): nobody can count them there.
 */
final class SeaSprites {
    static final int SIDES = 16;
    /** How wide and how high a picture of one is, in blocks; its middle is {@link #MIDDLE} over the feet. */
    static final float WIDE = 1.65F, HIGH = 2.2F, MIDDLE = 1.04F;
    static final int LEVELS = 3;
    /** How high those of one are drawn at first, and those of a knot, which are never near. In pixels. */
    private static final int ONE = 64, FEW = 32;
    /** Those of a knot: how far to one side each is and how far back, in blocks, and how many sixteenths of a step ahead of the others. */
    private static final float[][][] KNOTS = {
            {{0, 0, 0}},
            {{-0.4F, 0.3F, 0}, {0.45F, -0.3F, 6}},
            {{-0.8F, 0.2F, 3}, {0, -0.4F, 9}, {0.75F, 0.3F, 0}},
            {{-1.25F, 0.3F, 3}, {-0.65F, -0.5F, 9}, {0.05F, 0.4F, 0}, {0.6F, -0.3F, 12}, {1.2F, 0.1F, 6}}};
    private static final float[] WIDER = {1, 1.5F, 2, 2.5F};
    private static final List<ResourceLocation> MADE = new ArrayList<>();
    private static int made;

    /** What a look of them is made of: the skin, what is worn over it, and what glows in it. */
    record Layers(ResourceLocation skin, ResourceLocation outer, ResourceLocation glow) {}

    private record Drawn(int[] colour, int[] lit, int w, int h) {}

    /** How wide each picture is, in blocks. */
    final float wide;
    /** How far from above it is seen, in radians. */
    final float sin, cos;
    final RenderType[] skin = new RenderType[LEVELS], glow = new RenderType[LEVELS];
    private final int frames;
    private @Nullable CompletableFuture<List<Drawn>> drawing;

    /**
     * @param body  one round of a gait
     * @param outer the same of what is worn over it
     * @param few   how many of them are in a picture: 0 for one, up to 3
     * @param down  how far from above, in radians
     */
    SeaSprites(CrowdMesh[] body, CrowdMesh[] outer, Layers layers, int few, float down) {
        wide = WIDE * WIDER[few];
        sin = Mth.sin(down);
        cos = Mth.cos(down);
        frames = body.length;
        drawing = CompletableFuture.supplyAsync(() -> draw(body, outer, layers, KNOTS[few], few == 0 ? ONE : FEW), Util.backgroundExecutor());
    }

    /** Whether they can be used: they are made off to the side, in a moment. */
    boolean ready() {
        if (drawing == null) return true;
        if (!drawing.isDone()) return false;
        List<Drawn> levels = drawing.join();
        drawing = null;
        for (int i = 0; i < LEVELS; i++) {
            Drawn d = levels.get(i);
            skin[i] = RenderType.entityCutoutNoCull(upload(d.colour, d.w, d.h));
            glow[i] = RenderType.eyes(upload(d.lit, d.w, d.h));
        }
        return true;
    }

    private List<Drawn> draw(CrowdMesh[] body, CrowdMesh[] outer, Layers layers, float[][] who, int H) {
        int W = Math.round(H * wide / HIGH / 4) * 4, w = W * SIDES, h = H * frames;
        int[] colour = new int[w * h], lit = new int[colour.length];
        try (NativeImage skins = read(layers.skin); NativeImage clothes = read(layers.outer); NativeImage glows = read(layers.glow)) {
            float[] depth = new float[W * H];
            for (int f = 0; f < frames; f++) for (int side = 0; side < SIDES; side++) {
                Arrays.fill(depth, Float.NEGATIVE_INFINITY);
                float angle = side * Mth.TWO_PI / SIDES;
                for (float[] one : who) {
                    int pose = (f + Math.round(one[2] * frames / 16)) % frames;
                    picture(body[pose], angle, one[0], -one[1], W, H, skins, glows, colour, lit, depth, side * W, f * H);
                    picture(outer[pose], angle, one[0], -one[1], W, H, clothes, null, colour, lit, depth, side * W, f * H);
                }
            }
        } catch (IOException e) {
            ApocMobs.LOG.error("No pictures of {} for those far off", layers.skin, e);
        }
        List<Drawn> levels = new ArrayList<>();
        for (int level = 0; level < LEVELS; level++) {
            levels.add(new Drawn(colour, lit, w, h));
            colour = half(colour, w, h, false);
            lit = half(lit, w, h, true);
            w /= 2;
            h /= 2;
        }
        return levels;
    }

    /** Lets go of all there are: the resources have been loaded anew. */
    static void clear() {
        MADE.forEach(Minecraft.getInstance().getTextureManager()::release);
        MADE.clear();
    }

    float u(int side, boolean right) {
        return (side + (right ? 1 : 0)) / (float) SIDES;
    }

    /** {@code step} is 0 to 1. */
    int frame(float step) {
        return Math.min(frames - 1, (int) (step * frames));
    }

    float v(int frame, boolean top) {
        return (frame + (top ? 0 : 1)) / (float) frames;
    }

    private static NativeImage read(ResourceLocation texture) throws IOException {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(texture)) {
            return NativeImage.read(in);
        }
    }

    private static ResourceLocation upload(int[] pixels, int w, int h) {
        NativeImage image = new NativeImage(w, h, false);
        for (int i = 0; i < pixels.length; i++) image.setPixelRGBA(i % w, i / w, pixels[i]);
        ResourceLocation id = ApocMobs.id("dynamic/sea/" + made++);
        DynamicTexture texture = new DynamicTexture(image);
        // It is on the graphics card now.
        texture.setPixels(null);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        MADE.add(id);
        return id;
    }

    /** The mesh seen from {@code angle} about it and from as far above as these are, drawn triangle by triangle. */
    private void picture(CrowdMesh mesh, float angle, float aside, float nearer, int W, int H, NativeImage skin, @Nullable NativeImage glow, int[] colour, int[] lit, float[] depth, int ox, int oy) {
        float sa = Mth.sin(angle), ca = Mth.cos(angle);
        float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
        for (int q = 0; q + 4 * CrowdMesh.STRIDE <= mesh.size; q += 4 * CrowdMesh.STRIDE) {
            for (int c = 0; c < 4; c++) {
                int i = q + c * CrowdMesh.STRIDE;
                float mx = mesh.data[i], my = mesh.data[i + 1] - MIDDLE, mz = mesh.data[i + 2], to = mx * sa + mz * ca + nearer;
                x[c] = ((mx * ca - mz * sa + aside) / wide + 0.5F) * W;
                y[c] = (0.5F - (my * cos - to * sin) / HIGH) * H;
                z[c] = my * sin + to * cos;
                u[c] = mesh.data[i + 3];
                v[c] = mesh.data[i + 4];
            }
            // The game's own two lights on a mob, from above and a little to either side.
            float nx = mesh.data[q + 5], ny = mesh.data[q + 6], nz = mesh.data[q + 7];
            float light = Math.min(1, 0.4F + 0.6F * (Math.max(0, 0.16F * nx + 0.81F * ny - 0.57F * nz) + Math.max(0, -0.16F * nx + 0.81F * ny + 0.57F * nz)));
            for (int t = 0; t < 2; t++) fill(x, y, z, u, v, 0, t + 1, t + 2, light, W, H, skin, glow, colour, lit, depth, ox, oy);
        }
    }

    private static void fill(float[] x, float[] y, float[] z, float[] u, float[] v, int a, int b, int c, float light, int W, int H, NativeImage skin, @Nullable NativeImage glow,
                             int[] colour, int[] lit, float[] depth, int ox, int oy) {
        float area = (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a]);
        if (Math.abs(area) < 1e-4F) return;
        int x0 = Math.max(0, Mth.floor(Math.min(x[a], Math.min(x[b], x[c])))), x1 = Math.min(W - 1, Mth.ceil(Math.max(x[a], Math.max(x[b], x[c]))));
        int y0 = Math.max(0, Mth.floor(Math.min(y[a], Math.min(y[b], y[c])))), y1 = Math.min(H - 1, Mth.ceil(Math.max(y[a], Math.max(y[b], y[c]))));
        for (int py = y0; py <= y1; py++) for (int px = x0; px <= x1; px++) {
            float sx = px + 0.5F, sy = py + 0.5F;
            float wb = ((sx - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (sy - y[a])) / area, wc = ((x[b] - x[a]) * (sy - y[a]) - (sx - x[a]) * (y[b] - y[a])) / area, wa = 1 - wb - wc;
            if (wa < -1e-4F || wb < -1e-4F || wc < -1e-4F) continue;
            float d = wa * z[a] + wb * z[b] + wc * z[c];
            if (d <= depth[py * W + px]) continue;
            float tu = wa * u[a] + wb * u[b] + wc * u[c], tv = wa * v[a] + wb * v[b] + wc * v[c];
            int texel = at(skin, tu, tv);
            if (texel >>> 24 < 26) continue;
            depth[py * W + px] = d;
            int i = (oy + py) * W * SIDES + ox + px;
            colour[i] = 0xff000000 | Math.round((texel >> 16 & 255) * light) << 16 | Math.round((texel >> 8 & 255) * light) << 8 | Math.round((texel & 255) * light);
            int shine = glow == null ? 0 : at(glow, tu, tv);
            lit[i] = shine >>> 24 < 128 ? 0 : 0xff000000 | shine;
        }
    }

    private static int at(NativeImage image, float u, float v) {
        return image.getPixelRGBA(Mth.clamp((int) (u * image.getWidth()), 0, image.getWidth() - 1), Mth.clamp((int) (v * image.getHeight()), 0, image.getHeight() - 1));
    }

    /** Half the size. What glows is a little brighter than the four are together, or nothing would be left of it far off. */
    private static int[] half(int[] of, int w, int h, boolean brighter) {
        int[] to = new int[w / 2 * (h / 2)];
        for (int y = 0; y < h / 2; y++) for (int x = 0; x < w / 2; x++) {
            int r = 0, g = 0, b = 0, n = 0;
            for (int k = 0; k < 4; k++) {
                int p = of[(2 * y + (k >> 1)) * w + 2 * x + (k & 1)];
                if (p >>> 24 == 0) continue;
                n++;
                r += p & 255;
                g += p >> 8 & 255;
                b += p >> 16 & 255;
            }
            if (n < (brighter ? 1 : 2)) continue;
            float by = brighter ? 3.6F : n;
            to[y * (w / 2) + x] = 0xff000000 | Math.min(255, (int) (b / by)) << 16 | Math.min(255, (int) (g / by)) << 8 | Math.min(255, (int) (r / by));
        }
        return to;
    }
}
