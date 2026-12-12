package dev.apoc.fx.client.beam;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Beams of light in the air (searchlights). A client feature {@link #register registers} a source; before each frame
 * every source says what beams there are, and the nearest are drawn over the finished picture, between the
 * atmosphere's haze and its grade: the haze covers each by its own distance, and lights up in it.
 *
 * <p>Each is the inside of a cone's hull, so one pixel is drawn once, with the camera outside it or in it; the
 * fragment adds up the light along the line of sight, as far as what the depth copied before translucent terrain
 * holds. The line of sight starts at the {@link #eye eye}, which is off the camera while the view bobs. A beam whose
 * lamp is further than {@link LightBeam#FAR} is not drawn.
 */
public final class LightBeams {
    /** Says what beams there are, each frame, on the render thread. Cheap, please: what is hard to find out, keep. */
    @FunctionalInterface
    public interface Source {
        void collect(float partialTick, Consumer<LightBeam> beams);
    }

    /** The most drawn at once, the nearest first. */
    static final int MOST = 24;
    private static final int SIDES = 10;

    private record Shown(LightBeam beam, float strength, double distance) {}

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Shown> SHOWN = new ArrayList<>();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();

    private LightBeams() {}

    /** For good: once, as the mod loads. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Before each frame (from the passes): finds out what to draw. Returns whether there is anything. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SOURCES.isEmpty()) return false;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float day = Mth.clamp((mc.level.getSkyDarken(pt) - 0.2f) / 0.8f, 0, 1);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (Source source : SOURCES) {
            source.collect(pt, beam -> {
                if (!beam.sound()) return;
                double distance = beam.from().distanceTo(eye);
                float strength = beam.seen(distance, day);
                if (strength > 0) SHOWN.add(new Shown(beam, strength, distance));
            });
        }
        if (SHOWN.size() > MOST) {
            SHOWN.sort(Comparator.comparingDouble(Shown::distance));
            SHOWN.subList(MOST, SHOWN.size()).clear();
        }
        return !SHOWN.isEmpty();
    }

    /** For a development scene: measures the GPU time of the beams. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    /** For a development scene: how many the last frame drew. */
    public static int shown() {
        return SHOWN.size();
    }

    /**
     * Draws over {@code main}, which is bound. {@code depth} is the copy taken before translucent terrain,
     * {@code near} the one taken at the insertion point.
     */
    public static void draw(RenderTarget main, RenderTarget depth, RenderTarget near, Matrix4f viewProj, Matrix4f invViewProj) {
        ShaderInstance sh = LightBeamShaders.beam;
        if (sh == null || SHOWN.isEmpty()) return;
        TIMER.begin();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        // Lightens, and never past white: two beams that cross are brighter than one.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("ViewProjMat").set(viewProj);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        Vector3f seeing = eye(invViewProj);
        sh.safeGetUniform("Eye").set(seeing.x, seeing.y, seeing.z);
        AtmosphereRenderer.hazeUniforms(sh);
        for (Shown shown : SHOWN) {
            LightBeam beam = shown.beam();
            Vector3f from = beam.from().subtract(eye).toVector3f(), axis = beam.to().subtract(beam.from()).toVector3f();
            float length = axis.length();
            axis.div(length);
            int c = beam.color();
            sh.safeGetUniform("BeamFrom").set(from.x, from.y, from.z);
            sh.safeGetUniform("BeamAxis").set(axis.x, axis.y, axis.z);
            sh.safeGetUniform("BeamShape").set(length, beam.startRadius(), beam.endRadius());
            sh.safeGetUniform("BeamColor").set((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, shown.strength());
            sh.apply();
            hull(from, axis, length, beam.startRadius(), beam.endRadius());
            sh.clear();
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        TIMER.end();
    }

    /**
     * Where the eye is, relative to the camera, by the inverse of the view and projection: the point every line of sight
     * goes through. Off the camera by as much as the view bobs (vanilla bobs the projection, Iris with a shader pack
     * the model-view), up to a tenth of a block as the player walks; and a line of sight worked out from the camera
     * instead, through a point as near as the one the shader takes, goes off by tens of degrees.
     */
    static Vector3f eye(Matrix4f invViewProj) {
        // A perspective projection takes the eye, and nothing else, to x = y = w = 0.
        Vector4f eye = invViewProj.transform(new Vector4f(0, 0, 1, 0));
        if (!(Math.abs(eye.w) > 1e-12f)) return new Vector3f();
        Vector3f out = new Vector3f(eye.x / eye.w, eye.y / eye.w, eye.z / eye.w);
        return out.isFinite() ? out : new Vector3f();
    }

    /** The cone's hull, a little outside it, its faces turned inwards: what is drawn is the far side. */
    private static void hull(Vector3f from, Vector3f axis, float length, float startRadius, float endRadius) {
        Vector3f u = new Vector3f(Math.abs(axis.y) < 0.9f ? 0 : 1, Math.abs(axis.y) < 0.9f ? 1 : 0, 0).cross(axis).normalize();
        Vector3f v = new Vector3f(axis).cross(u); // u × v = axis
        Vector3f to = new Vector3f(axis).mul(length).add(from);
        float out = 1 / Mth.cos(Mth.PI / SIDES);
        Vector3f[] a = ring(from, u, v, startRadius * out), b = ring(to, u, v, endRadius * out);
        BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        for (int i = 0; i < SIDES; i++) {
            int j = (i + 1) % SIDES;
            triangle(bb, a[i], b[j], a[j]);
            triangle(bb, a[i], b[i], b[j]);
            if (i == 0 || j == 0) continue;
            triangle(bb, a[0], a[i], a[j]);
            triangle(bb, b[0], b[j], b[i]);
        }
        BufferUploader.draw(bb.buildOrThrow());
    }

    private static Vector3f[] ring(Vector3f middle, Vector3f u, Vector3f v, float radius) {
        Vector3f[] out = new Vector3f[SIDES];
        for (int i = 0; i < SIDES; i++) {
            float angle = Mth.TWO_PI * i / SIDES;
            out[i] = new Vector3f(middle).add(new Vector3f(u).mul(radius * Mth.cos(angle))).add(new Vector3f(v).mul(radius * Mth.sin(angle)));
        }
        return out;
    }

    private static void triangle(BufferBuilder bb, Vector3f a, Vector3f b, Vector3f c) {
        bb.addVertex(a.x, a.y, a.z);
        bb.addVertex(b.x, b.y, b.z);
        bb.addVertex(c.x, c.y, c.z);
    }
}
