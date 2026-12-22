package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Electric light, drawn: jagged arcs and round glows, always turned to the eye. Two passes, as two kinds of buffer cannot
 * be filled at once: what is bright itself into {@link Solids#GLOW} ({@link #arc}, {@link #disc}), then the light round it
 * into {@link #HALO} ({@link #halo}, {@link #shine}). An arc is the same in both for the same seed. Places are from where
 * the pose is; the pose is not to be turned. On the render thread only: it has but one set of points.
 */
final class Arcs {
    /** Adds to what is behind it, and hides nothing: its shape is by the corners' colours. */
    static final RenderType HALO = RenderType.dragonRays();
    private static final int MOST = 24, ROUND = 20;
    /** How much nearer the eye than what it is round a light is drawn: in one plane the two would show through each other in stripes. */
    private static final float BEFORE = 0.06f;
    private static final float[] X = new float[MOST + 1], Y = new float[MOST + 1], Z = new float[MOST + 1];
    /** Of each point, to its side, as seen from the eye. */
    private static final float[] SX = new float[MOST + 1], SY = new float[MOST + 1], SZ = new float[MOST + 1];

    private Arcs() {}

    /** A number of 0–1 out of a seed, always the same. */
    static float roll(long seed) {
        long h = seed * 0x9E3779B97F4A7C15L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) & 0xFFFFFF) / (float) 0x1000000;
    }

    private static int line(Vec3 from, Vec3 to, float jag, int pieces, long seed, Vec3 eye) {
        int n = Math.min(pieces, MOST);
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, off = i == 0 || i == n ? 0 : jag;
            X[i] = (float) Mth.lerp(t, from.x, to.x) + (roll(seed + i * 3L) - 0.5f) * 2 * off;
            Y[i] = (float) Mth.lerp(t, from.y, to.y) + (roll(seed + i * 3L + 1) - 0.5f) * 2 * off;
            Z[i] = (float) Mth.lerp(t, from.z, to.z) + (roll(seed + i * 3L + 2) - 0.5f) * 2 * off;
        }
        for (int i = 0; i <= n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n, i + 1);
            float dx = X[b] - X[a], dy = Y[b] - Y[a], dz = Z[b] - Z[a], ex = (float) eye.x - X[i], ey = (float) eye.y - Y[i], ez = (float) eye.z - Z[i];
            float x = dy * ez - dz * ey, y = dz * ex - dx * ez, z = dx * ey - dy * ex, l = Mth.sqrt(x * x + y * y + z * z);
            if (l < 1.0e-5f) l = 1;
            SX[i] = x / l;
            SY[i] = y / l;
            SZ[i] = z / l;
        }
        return n;
    }

    /** How wide it is at a point: whole in its middle, and to a tip at its end if it {@code tapers}. */
    private static float wide(int i, int n, boolean tapers) {
        return tapers ? 1 - i / (float) n : 1;
    }

    /** An arc from {@code from} to {@code to}, {@code wide} across, straying up to {@code jag}: white within {@code argb}. */
    static void arc(PoseStack.Pose pose, VertexConsumer glow, Vec3 from, Vec3 to, float jag, int pieces, float wide, boolean tapers, long seed, int argb, Vec3 eye) {
        int n = line(from, to, jag, pieces, seed, eye);
        int white = FastColor.ARGB32.color(FastColor.ARGB32.alpha(argb), 255, 255, 255);
        for (int i = 0; i < n; i++) {
            strip(pose, glow, i, wide(i, n, tapers) * wide / 2, wide(i + 1, n, tapers) * wide / 2, argb, 0, eye);
            // A hair nearer the eye, or the two would be in each other.
            strip(pose, glow, i, wide(i, n, tapers) * wide * 0.22f, wide(i + 1, n, tapers) * wide * 0.22f, white, 0.02f, eye);
        }
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer glow, int i, float here, float next, int argb, float nearer, Vec3 eye) {
        float ex = (float) eye.x - X[i], ey = (float) eye.y - Y[i], ez = (float) eye.z - Z[i], l = nearer / Math.max(Mth.sqrt(ex * ex + ey * ey + ez * ez), 0.1f);
        int j = i + 1;
        corner(pose, glow, X[i] - SX[i] * here + ex * l, Y[i] - SY[i] * here + ey * l, Z[i] - SZ[i] * here + ez * l, argb);
        corner(pose, glow, X[i] + SX[i] * here + ex * l, Y[i] + SY[i] * here + ey * l, Z[i] + SZ[i] * here + ez * l, argb);
        corner(pose, glow, X[j] + SX[j] * next + ex * l, Y[j] + SY[j] * next + ey * l, Z[j] + SZ[j] * next + ez * l, argb);
        corner(pose, glow, X[j] - SX[j] * next + ex * l, Y[j] - SY[j] * next + ey * l, Z[j] - SZ[j] * next + ez * l, argb);
    }

    /** The light round that arc, {@code wide} to either side of it. */
    static void halo(PoseStack.Pose pose, VertexConsumer halo, Vec3 from, Vec3 to, float jag, int pieces, float wide, boolean tapers, long seed, int argb, Vec3 eye) {
        int n = line(from, to, jag, pieces, seed, eye), none = argb & 0xFFFFFF;
        for (int i = 0; i <= n; i++) {
            float ex = (float) eye.x - X[i], ey = (float) eye.y - Y[i], ez = (float) eye.z - Z[i], l = BEFORE / Math.max(Mth.sqrt(ex * ex + ey * ey + ez * ez), 0.1f);
            X[i] += ex * l;
            Y[i] += ey * l;
            Z[i] += ez * l;
        }
        for (int i = 0; i < n; i++) {
            int j = i + 1;
            float here = wide(i, n, tapers) * wide, next = wide(j, n, tapers) * wide;
            for (int side = -1; side <= 1; side += 2) {
                halo.addVertex(pose, X[i], Y[i], Z[i]).setColor(argb);
                halo.addVertex(pose, X[i] + SX[i] * here * side, Y[i] + SY[i] * here * side, Z[i] + SZ[i] * here * side).setColor(none);
                halo.addVertex(pose, X[j], Y[j], Z[j]).setColor(argb);
                halo.addVertex(pose, X[j], Y[j], Z[j]).setColor(argb);
                halo.addVertex(pose, X[i] + SX[i] * here * side, Y[i] + SY[i] * here * side, Z[i] + SZ[i] * here * side).setColor(none);
                halo.addVertex(pose, X[j] + SX[j] * next * side, Y[j] + SY[j] * next * side, Z[j] + SZ[j] * next * side).setColor(none);
            }
        }
    }

    /** Two ways at right angles to each other and to the line from {@code at} to the eye. */
    private static Vec3[] across(Vec3 at, Vec3 eye) {
        Vec3 way = eye.subtract(at).normalize(), side = way.cross(Math.abs(way.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        return new Vec3[] {side, side.cross(way)};
    }

    /** A round of light, from {@code inner} in its middle to {@code outer} at {@code radius}; a ring of it from {@code hole} on, if that is more than 0. */
    static void disc(PoseStack.Pose pose, VertexConsumer glow, Vec3 at, float hole, float radius, int inner, int outer, Vec3 eye) {
        Vec3[] way = across(at, eye);
        for (int i = 0; i < ROUND; i++) {
            float a = i * Mth.TWO_PI / ROUND, b = (i + 1) * Mth.TWO_PI / ROUND;
            on(pose, glow, at, way, a, hole, inner);
            on(pose, glow, at, way, b, hole, inner);
            on(pose, glow, at, way, b, radius, outer);
            on(pose, glow, at, way, a, radius, outer);
        }
    }

    private static void on(PoseStack.Pose pose, VertexConsumer glow, Vec3 at, Vec3[] way, float turned, float out, int argb) {
        float c = Mth.cos(turned) * out, s = Mth.sin(turned) * out;
        corner(pose, glow, (float) (at.x + way[0].x * c + way[1].x * s), (float) (at.y + way[0].y * c + way[1].y * s), (float) (at.z + way[0].z * c + way[1].z * s), argb);
    }

    /** Light spreading round {@code round} to nothing at {@code radius}. */
    static void shine(PoseStack.Pose pose, VertexConsumer halo, Vec3 round, float radius, int argb, Vec3 eye) {
        Vec3 at = round.add(eye.subtract(round).normalize().scale(BEFORE));
        Vec3[] way = across(at, eye);
        int none = argb & 0xFFFFFF, some = argb & 0xFFFFFF | (int) ((argb >>> 24) * 0.35f) << 24;
        for (int i = 0; i < ROUND; i++) {
            float a = i * Mth.TWO_PI / ROUND, b = (i + 1) * Mth.TWO_PI / ROUND;
            lit(pose, halo, at, way, a, 0, argb);
            lit(pose, halo, at, way, b, radius * 0.4f, some);
            lit(pose, halo, at, way, a, radius * 0.4f, some);
            lit(pose, halo, at, way, a, radius * 0.4f, some);
            lit(pose, halo, at, way, b, radius * 0.4f, some);
            lit(pose, halo, at, way, b, radius, none);
            lit(pose, halo, at, way, a, radius * 0.4f, some);
            lit(pose, halo, at, way, b, radius, none);
            lit(pose, halo, at, way, a, radius, none);
        }
    }

    private static void lit(PoseStack.Pose pose, VertexConsumer halo, Vec3 at, Vec3[] way, float turned, float out, int argb) {
        float c = Mth.cos(turned) * out, s = Mth.sin(turned) * out;
        halo.addVertex(pose, (float) (at.x + way[0].x * c + way[1].x * s), (float) (at.y + way[0].y * c + way[1].y * s), (float) (at.z + way[0].z * c + way[1].z * s)).setColor(argb);
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer glow, float x, float y, float z, int argb) {
        glow.addVertex(pose, x, y, z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
