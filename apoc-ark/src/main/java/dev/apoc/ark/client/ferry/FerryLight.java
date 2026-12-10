package dev.apoc.ark.client.ferry;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.FerryFlight;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;

/**
 * The light that carries the ferry: a jet under each thruster, and a magic circle on the pad under it. Plain additive
 * triangles, with no texture, as vanilla draws lightning, so Sodium and shader packs draw them too. Nothing flickers.
 */
final class FerryLight {
    private static final RenderType LIGHT = RenderType.create(ApocArk.MODID + ":ferry_light", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));
    private static final int CORE = 0xD8E4FF, FLAME = 0x6C7CFF, TAIL = 0x7A3CE0, CIRCLE = 0x8C7CFF;
    private static final int SIDES = 16, ROUND = 64;
    /** How low over the pad the circle starts to show, and how far over the floor it lies. */
    private static final double SHOWS_BELOW = 16;
    private static final float LIES = 0.04f;

    private FerryLight() {}

    /** A jet from here towards +y (which is down, in a model), burning at {@code thrust}. */
    static void jet(PoseStack stack, MultiBufferSource buffers, float thrust, double time) {
        VertexConsumer out = buffers.getBuffer(LIGHT);
        PoseStack.Pose pose = stack.last();
        float length = (0.5f + 2.3f * thrust) * (1 + 0.05f * Mth.sin((float) (time * 0.35 % (2 * Math.PI))));
        float bright = 0.25f + 0.75f * thrust;
        cone(pose, out, 0.62f, 0.12f, length, FLAME, TAIL, 0.45f * bright);
        cone(pose, out, 0.34f, 0.04f, length * 0.6f, CORE, FLAME, 0.6f * bright);
    }

    /** An open cone down from here, fading to nothing. */
    private static void cone(PoseStack.Pose pose, VertexConsumer out, float top, float bottom, float length, int from, int to, float alpha) {
        for (int i = 0; i < SIDES; i++) {
            float a = Mth.TWO_PI * i / SIDES, b = Mth.TWO_PI * (i + 1) / SIDES;
            float ax = Mth.cos(a), az = Mth.sin(a), bx = Mth.cos(b), bz = Mth.sin(b);
            vertex(pose, out, ax * top, 0, az * top, from, alpha);
            vertex(pose, out, bx * top, 0, bz * top, from, alpha);
            vertex(pose, out, bx * bottom, length, bz * bottom, to, 0);
            vertex(pose, out, ax * bottom, length, az * bottom, to, 0);
        }
    }

    /** The circle on the pad's floor, for a ferry over it: the brighter the lower it is. */
    static void circle(PoseStack stack, MultiBufferSource buffers, FerryFlight.Pose ferry, double time) {
        float near = (float) (1 - Mth.clamp(ferry.up() / SHOWS_BELOW, 0, 1));
        float alpha = near * near * (0.3f + 0.4f * ferry.thrust());
        if (alpha <= 0.01f) return;
        VertexConsumer out = buffers.getBuffer(LIGHT);
        stack.pushPose();
        stack.translate(0, LIES, 0);
        stack.mulPose(Axis.YP.rotationDegrees((float) (time * 0.6 % 360)));
        PoseStack.Pose pose = stack.last();
        band(pose, out, 3.2f, 3.35f, alpha);
        band(pose, out, 2.75f, 2.8f, alpha);
        for (int i = 0; i < 24; i++) spoke(pose, out, Mth.TWO_PI * i / 24, 2.8f, i % 2 == 0 ? 3.2f : 2.98f, 0.05f, alpha);
        star(pose, out, 2.75f, 0, alpha);
        star(pose, out, 2.75f, Mth.PI / 3, alpha);
        stack.popPose();
        stack.pushPose();
        stack.translate(0, LIES, 0);
        stack.mulPose(Axis.YP.rotationDegrees((float) (-time * 1.1 % 360)));
        pose = stack.last();
        band(pose, out, 1.2f, 1.27f, alpha);
        for (int i = 0; i < 8; i++) spoke(pose, out, Mth.TWO_PI * i / 8, 0.7f, 1.2f, 0.05f, alpha);
        stack.popPose();
    }

    /** A flat ring. */
    private static void band(PoseStack.Pose pose, VertexConsumer out, float inner, float outer, float alpha) {
        for (int i = 0; i < ROUND; i++) {
            float a = Mth.TWO_PI * i / ROUND, b = Mth.TWO_PI * (i + 1) / ROUND;
            vertex(pose, out, Mth.cos(a) * inner, 0, Mth.sin(a) * inner, CIRCLE, alpha);
            vertex(pose, out, Mth.cos(a) * outer, 0, Mth.sin(a) * outer, CIRCLE, alpha);
            vertex(pose, out, Mth.cos(b) * outer, 0, Mth.sin(b) * outer, CIRCLE, alpha);
            vertex(pose, out, Mth.cos(b) * inner, 0, Mth.sin(b) * inner, CIRCLE, alpha);
        }
    }

    /** A flat stroke from {@code inner} out to {@code outer}. */
    private static void spoke(PoseStack.Pose pose, VertexConsumer out, float angle, float inner, float outer, float width, float alpha) {
        float x = Mth.cos(angle), z = Mth.sin(angle);
        stroke(pose, out, x * inner, z * inner, x * outer, z * outer, width, alpha);
    }

    /** A triangle in strokes, its corners {@code radius} out. */
    private static void star(PoseStack.Pose pose, VertexConsumer out, float radius, float turn, float alpha) {
        for (int i = 0; i < 3; i++) {
            float a = turn + Mth.TWO_PI * i / 3, b = turn + Mth.TWO_PI * (i + 1) / 3;
            stroke(pose, out, Mth.cos(a) * radius, Mth.sin(a) * radius, Mth.cos(b) * radius, Mth.sin(b) * radius, 0.06f, alpha);
        }
    }

    private static void stroke(PoseStack.Pose pose, VertexConsumer out, float x0, float z0, float x1, float z1, float width, float alpha) {
        float length = Mth.sqrt(Mth.square(x1 - x0) + Mth.square(z1 - z0));
        float nx = -(z1 - z0) / length * width / 2, nz = (x1 - x0) / length * width / 2;
        vertex(pose, out, x0 - nx, 0, z0 - nz, CIRCLE, alpha);
        vertex(pose, out, x0 + nx, 0, z0 + nz, CIRCLE, alpha);
        vertex(pose, out, x1 + nx, 0, z1 + nz, CIRCLE, alpha);
        vertex(pose, out, x1 - nx, 0, z1 - nz, CIRCLE, alpha);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, int color, float alpha) {
        out.addVertex(pose, x, y, z).setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, (int) (255 * Mth.clamp(alpha, 0, 1)));
    }
}
