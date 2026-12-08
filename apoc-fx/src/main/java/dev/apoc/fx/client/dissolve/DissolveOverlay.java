package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The glowing band and the sparks, drawn over the finished picture at apoc-fx's one insertion point (after the world,
 * the hand and any shader pack, before the HUD), so they look the same in vanilla, with Sodium and under any shader
 * pack: added light, not lit or tone-mapped by the pack. They are projected with the world's own matrices and hidden
 * behind what the depth copied before translucent terrain holds; glass and water do not hide them, and the hand in
 * first person does not either.
 */
public final class DissolveOverlay {
    /** The hottest colour a spark starts at. */
    private static final int SPARK_HOT = 0xFFF0D0;

    private DissolveOverlay() {}

    /** Whether there is anything to draw this frame. */
    public static boolean pending() {
        return !DissolveGlow.empty() || !Dissolves.motesInAir().isEmpty();
    }

    /**
     * Adds the glow and the sparks onto {@code main}, which is bound. {@code viewProj} takes camera-relative world
     * coordinates to the screen as the world was drawn; {@code depth} is the depth texture copied before translucent
     * terrain, read back to world distance with {@code invViewProj}.
     */
    public static void draw(ShaderInstance sh, RenderTarget main, int depth, Matrix4f viewProj, Matrix4f invViewProj) {
        if (!pending()) return;
        Minecraft mc = Minecraft.getInstance();
        BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float[] glow = DissolveGlow.data();
        for (int i = 0; i < DissolveGlow.size(); i += DissolveGlow.STRIDE) {
            bb.addVertex(glow[i], glow[i + 1], glow[i + 2]).setUv(0, 0).setColor(Float.floatToRawIntBits(glow[i + 3]));
        }
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        for (Dissolves.Mote m : Dissolves.motesInAir()) sprite(bb, m, eye, left, up, pt);
        MeshData mesh = bb.build();
        if (mesh == null) return;

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        sh.setSampler("DepthSampler", depth);
        sh.safeGetUniform("ViewProjMat").set(viewProj);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.apply();
        BufferUploader.draw(mesh);
        sh.clear();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }

    /** A spark or glow facing the camera; its corners carry -1 to 1, which the shader rounds off. */
    private static void sprite(BufferBuilder bb, Dissolves.Mote m, Vec3 eye, Vector3f left, Vector3f up, float pt) {
        float k = (m.age + pt) / m.life;
        float x = (float) (Mth.lerp(pt, m.lastX, m.x) - eye.x), y = (float) (Mth.lerp(pt, m.lastY, m.y) - eye.y), z = (float) (Mth.lerp(pt, m.lastZ, m.z) - eye.z);
        float size;
        int argb;
        float spin;
        if (m.halo) {
            size = m.size * (1 + k * 0.4f);
            argb = argb((1 - k) * 0.4f, m.color);
            spin = 0;
        } else {
            size = m.size * (1 - k * 0.5f);
            argb = argb(Mth.clamp((1 - k) * 1.5f, 0, 1), DissolveGlow.lerpColor(SPARK_HOT, m.color, Mth.clamp(k * 1.6f, 0, 1)));
            spin = (m.age + pt) * 0.3f;
        }
        if ((argb >>> 24) == 0) return;
        float c = Mth.cos(spin) * size, s = Mth.sin(spin) * size;
        // The two axes of the sprite: left and up, turned by spin.
        float ax = left.x() * c + up.x() * s, ay = left.y() * c + up.y() * s, az = left.z() * c + up.z() * s;
        float bx = up.x() * c - left.x() * s, by = up.y() * c - left.y() * s, bz = up.z() * c - left.z() * s;
        bb.addVertex(x - ax - bx, y - ay - by, z - az - bz).setUv(-1, -1).setColor(argb);
        bb.addVertex(x + ax - bx, y + ay - by, z + az - bz).setUv(1, -1).setColor(argb);
        bb.addVertex(x + ax + bx, y + ay + by, z + az + bz).setUv(1, 1).setColor(argb);
        bb.addVertex(x - ax + bx, y - ay + by, z - az + bz).setUv(-1, 1).setColor(argb);
    }

    private static int argb(float alpha, int rgb) {
        return FastColor.ARGB32.color(Mth.clamp(Math.round(alpha * 255), 0, 255), rgb);
    }
}
