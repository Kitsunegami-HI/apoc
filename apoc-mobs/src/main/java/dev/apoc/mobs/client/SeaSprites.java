package dev.apoc.mobs.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.mobs.ApocMobs;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Pictures of an infected from eight sides in each pose, small, smaller and smallest: what those of a
 * {@link dev.apoc.mobs.horde.HordeSea} far off are drawn as, four corners each instead of hundreds. They are made from the
 * model and its skin themselves as they are first wanted, so they never look other than the infected do. From far enough one
 * picture is of a whole knot of them ({@link #knots}): nobody can count them there, and there look to be thousands more.
 */
final class SeaSprites {
    static final int SIDES = 8;
    /** How wide and how high a picture of one is, in blocks, and how far below the feet it begins. */
    static final float WIDE = 1.65F, HIGH = 2.2F, BELOW = 0.06F;
    static final int LEVELS = 3;
    /** How high those of one are drawn at first, and those of a knot, which are never near. In pixels. */
    private static final int ONE = 64, FEW = 32;
    /** Those of a knot: how far to one side each is and how far back, in blocks, and how many steps ahead of the others. */
    private static final float[][] KNOT = {{-1.25F, 0.3F, 3}, {-0.65F, -0.5F, 9}, {0.05F, 0.4F, 0}, {0.6F, -0.3F, 12}, {1.2F, 0.1F, 6}};
    private static final float[][] ALONE = {{0, 0, 0}};
    private static final List<ResourceLocation> MADE = new ArrayList<>();
    private static int made;

    final RenderType[] skin = new RenderType[LEVELS], glow = new RenderType[LEVELS];
    /** How wide each picture is, in blocks. */
    final float wide;
    private final int frames;

    /** @param gait how many of the {@code poses} make one round of a gait */
    static SeaSprites one(CrowdMesh[] poses, int gait, InfectedRenderer.Textures look) {
        return new SeaSprites(poses, gait, look, ALONE, WIDE, ONE);
    }

    static SeaSprites knots(CrowdMesh[] poses, int gait, InfectedRenderer.Textures look) {
        return new SeaSprites(poses, gait, look, KNOT, WIDE * 2.5F, FEW);
    }

    private SeaSprites(CrowdMesh[] poses, int gait, InfectedRenderer.Textures look, float[][] who, float wide, int H) {
        this.wide = wide;
        int W = Math.round(H * wide / HIGH / 4) * 4;
        frames = poses.length;
        int[] colour = new int[W * SIDES * H * frames], lit = new int[colour.length];
        try (NativeImage skins = read(look.skin()); NativeImage glows = read(look.glow())) {
            float[] depth = new float[W * H];
            for (int f = 0; f < frames; f++) for (int side = 0; side < SIDES; side++) {
                Arrays.fill(depth, Float.NEGATIVE_INFINITY);
                for (float[] one : who) {
                    CrowdMesh pose = poses[f / gait * gait + (f + (int) one[2]) % gait];
                    picture(pose, side * Mth.TWO_PI / SIDES, one[0], -one[1], wide, W, H, skins, glows, colour, lit, depth, side * W, f * H);
                }
            }
        } catch (IOException e) {
            ApocMobs.LOG.error("No pictures of {} for those far off", look.skin(), e);
        }
        int w = W * SIDES, h = H * frames;
        for (int level = 0; level < LEVELS; level++) {
            skin[level] = RenderType.entityCutoutNoCull(upload(colour, w, h));
            glow[level] = RenderType.eyes(upload(lit, w, h));
            if (level == LEVELS - 1) break;
            colour = half(colour, w, h, false);
            lit = half(lit, w, h, true);
            w /= 2;
            h /= 2;
        }
    }

    /** Lets go of all there are: the resources have been loaded anew. */
    static void clear() {
        MADE.forEach(Minecraft.getInstance().getTextureManager()::release);
        MADE.clear();
    }

    float u(int side, boolean right) {
        return (side + (right ? 1 : 0)) / (float) SIDES;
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

    /** The mesh seen level from {@code angle} about it, drawn triangle by triangle. */
    private static void picture(CrowdMesh mesh, float angle, float aside, float nearer, float wide, int W, int H, NativeImage skin, NativeImage glow, int[] colour, int[] lit, float[] depth, int ox, int oy) {
        float sin = Mth.sin(angle), cos = Mth.cos(angle);
        float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
        for (int q = 0; q + 4 * CrowdMesh.STRIDE <= mesh.size; q += 4 * CrowdMesh.STRIDE) {
            for (int c = 0; c < 4; c++) {
                int i = q + c * CrowdMesh.STRIDE;
                float mx = mesh.data[i], mz = mesh.data[i + 2];
                x[c] = ((mx * cos - mz * sin + aside) / wide + 0.5F) * W;
                y[c] = (1 - (mesh.data[i + 1] + BELOW) / HIGH) * H;
                z[c] = mx * sin + mz * cos + nearer;
                u[c] = mesh.data[i + 3];
                v[c] = mesh.data[i + 4];
            }
            // The game's own two lights on a mob, from above and a little to either side.
            float nx = mesh.data[q + 5], ny = mesh.data[q + 6], nz = mesh.data[q + 7];
            float light = Math.min(1, 0.4F + 0.6F * (Math.max(0, 0.16F * nx + 0.81F * ny - 0.57F * nz) + Math.max(0, -0.16F * nx + 0.81F * ny + 0.57F * nz)));
            for (int t = 0; t < 2; t++) fill(x, y, z, u, v, 0, t + 1, t + 2, light, W, H, skin, glow, colour, lit, depth, ox, oy);
        }
    }

    private static void fill(float[] x, float[] y, float[] z, float[] u, float[] v, int a, int b, int c, float light, int W, int H, NativeImage skin, NativeImage glow,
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
            int shine = at(glow, tu, tv);
            // What is drawn faintly in the skin's own light is fainter still from afar.
            float strong = (shine >>> 24) / 255F;
            lit[i] = strong < 0.5F ? 0 : 0xff000000 | Math.round((shine >> 16 & 255) * strong) << 16 | Math.round((shine >> 8 & 255) * strong) << 8 | Math.round((shine & 255) * strong);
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
                int pr = p & 255, pg = p >> 8 & 255, pb = p >> 16 & 255;
                r += pr;
                g += pg;
                b += pb;
            }
            if (n < (brighter ? 1 : 2)) continue;
            float by = brighter ? 3.6F : n;
            to[y * (w / 2) + x] = 0xff000000 | Math.min(255, (int) (b / by)) << 16 | Math.min(255, (int) (g / by)) << 8 | Math.min(255, (int) (r / by));
        }
        return to;
    }
}
