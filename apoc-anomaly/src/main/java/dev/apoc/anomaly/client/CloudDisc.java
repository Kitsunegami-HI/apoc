package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.field.AnomalyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * What both black clouds are made of: a round of quads that always faces the eye, drawn in towards its middle like a
 * funnel, each corner of a colour of its own. From any side one looks into it.
 *
 * <p>It is drawn twice over: all of it as a thing like any other, then what is bright on it once more as shining by
 * itself. Shader packs only ever add what shines to what is behind it, so that black which shines is nothing at all.
 */
final class CloudDisc {
    static final int RINGS = 20, ROUND = 72;

    /** A corner, as it is given: {@code out} its distance from the middle and {@code deep} how far behind it, in blocks. */
    static final class Corner {
        float out, deep;
        int color;
    }

    @FunctionalInterface
    interface Paint {
        /** @param r 0 at the middle to 1 at the edge; @param way round it, in radians */
        void at(float r, float way, Corner to);
    }

    private final Corner corner = new Corner();
    private final Vector3f[] at = new Vector3f[(RINGS + 1) * ROUND];
    private final int[] color = new int[(RINGS + 1) * ROUND];
    /** How much nearer the eye what is bright is drawn, in blocks. */
    private static final float OVER = 0.01f;

    CloudDisc() {
        for (int i = 0; i < at.length; i++) at[i] = new Vector3f();
    }

    /** From nearer than its edge it would be all there is to see: how much of it there is, by where the eye is, 0–1. */
    static float shown(AnomalyEntity one, float partialTick) {
        double off = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(one.middle(partialTick));
        float r = one.shape().radius();
        return (float) Mth.smoothstep(Mth.clamp((off - r * 0.35) / (r * 0.75), 0, 1));
    }

    /** Draws it about the middle of {@code one}, the pose at its position. */
    void draw(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, Paint paint) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 middle = one.middle(partialTick);
        Vector3f n = camera.getPosition().subtract(middle).toVector3f();
        if (n.lengthSquared() < 1.0e-6f) return;
        n.normalize();
        // By the camera's own up, which it is never seen along: there is no side from which it would spin round.
        Vector3f right = new Vector3f(camera.getUpVector()).cross(n).normalize(), up = new Vector3f(n).cross(right);
        Vec3 from = middle.subtract(one.getPosition(partialTick));
        for (int i = 0; i <= RINGS; i++) {
            for (int j = 0; j < ROUND; j++) {
                float way = j * Mth.TWO_PI / ROUND;
                paint.at(i / (float) RINGS, way, corner);
                float x = Mth.cos(way) * corner.out, y = Mth.sin(way) * corner.out;
                at[i * ROUND + j].set((float) from.x + right.x * x + up.x * y - n.x * corner.deep, (float) from.y + right.y * x + up.y * y - n.y * corner.deep,
                        (float) from.z + right.z * x + up.z * y - n.z * corner.deep);
                color[i * ROUND + j] = corner.color;
            }
        }
        PoseStack.Pose last = pose.last();
        round(buffers.getBuffer(Solids.GLASS), last, n);
        for (int i = 0; i < at.length; i++) {
            at[i].add(n.x * OVER, n.y * OVER, n.z * OVER);
            color[i] = FastColor.ARGB32.color((int) (FastColor.ARGB32.alpha(color[i]) * bright(color[i])), color[i]);
        }
        round(buffers.getBuffer(Solids.GLOW), last, n);
    }

    /** How much of a colour shines: nothing of what is as good as black. */
    private static float bright(int color) {
        return smooth(0.03f, 0.2f, Math.max(FastColor.ARGB32.red(color), Math.max(FastColor.ARGB32.green(color), FastColor.ARGB32.blue(color))) / 255f);
    }

    private void round(VertexConsumer into, PoseStack.Pose last, Vector3f n) {
        for (int i = 0; i < RINGS; i++) {
            for (int j = 0; j < ROUND; j++) {
                int a = i * ROUND + j, b = i * ROUND + (j + 1) % ROUND;
                if ((color[a] >>> 24 | color[b] >>> 24 | color[a + ROUND] >>> 24 | color[b + ROUND] >>> 24) == 0) continue;
                put(into, last, a, n);
                put(into, last, b, n);
                put(into, last, b + ROUND, n);
                put(into, last, a + ROUND, n);
            }
        }
    }

    private void put(VertexConsumer into, PoseStack.Pose pose, int i, Vector3f normal) {
        Vector3f p = at[i];
        into.addVertex(pose, p.x, p.y, p.z).setColor(color[i]).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, normal.x, normal.y, normal.z);
    }

    // ---- What they are painted with.

    static int argb(float alpha, float red, float green, float blue) {
        return FastColor.ARGB32.color(part(alpha), part(red), part(green), part(blue));
    }

    private static int part(float of) {
        return Mth.clamp((int) (of * 255 + 0.5f), 0, 255);
    }

    /** Smooth noise, 0–1, that goes round after {@code round} steps of {@code x}. */
    static float noise(float x, float y, int round, int seed) {
        int xi = Mth.floor(x), yi = Mth.floor(y);
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        return Mth.lerp(fy, Mth.lerp(fx, hash(xi, yi, round, seed), hash(xi + 1, yi, round, seed)), Mth.lerp(fx, hash(xi, yi + 1, round, seed), hash(xi + 1, yi + 1, round, seed)));
    }

    private static float hash(int x, int y, int round, int seed) {
        int h = Math.floorMod(x, round) * 374761393 + y * 668265263 + seed * 974634777;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
    }

    static float smooth(float from, float to, float x) {
        float t = Mth.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
