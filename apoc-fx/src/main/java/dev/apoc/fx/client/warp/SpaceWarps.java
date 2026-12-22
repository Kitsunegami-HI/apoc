package dev.apoc.fx.client.warp;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * Bends the finished picture where space is bent ({@link SpaceWarp}), one pass for all of them, so it is the same with
 * Sodium and under a shader pack. A client feature {@link #register registers} what knows of them, which is asked anew
 * before each frame. With none in sight nothing is drawn.
 */
public final class SpaceWarps {
    /** What knows where space is bent now. */
    @FunctionalInterface
    public interface Source {
        void collect(float partialTick, Consumer<SpaceWarp> warps);
    }

    /** At most so many are drawn in a frame, those nearest the camera for their size first; and none further off than this. */
    static final int MOST = 8;
    static final double FARTHEST = 128;
    private static final int FLOATS = 8;

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<SpaceWarp> SHOWN = new ArrayList<>();
    private static final float[] DATA = new float[MOST * FLOATS];
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();
    private static @Nullable ShaderInstance shader;

    private SpaceWarps() {}

    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** For development scenes. */
    public static void unregister(Source source) {
        SOURCES.remove(source);
    }

    /** Before a frame: asks for them; whether there is anything to draw. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SOURCES.isEmpty()) return false;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        // The last frame's, as this one's is not known yet: with room for how far the view turns between the two.
        Frustum view = mc.levelRenderer.getFrustum();
        for (Source source : SOURCES) source.collect(partial, w -> {
            if (w.sound() && (view == null || view.isVisible(AABB.ofSize(w.centre(), 2, 2, 2).inflate(w.radius())))) SHOWN.add(w);
        });
        if (SHOWN.isEmpty()) return false;
        List<SpaceWarp> kept = foremost(SHOWN, mc.gameRenderer.getMainCamera().getPosition());
        SHOWN.clear();
        SHOWN.addAll(kept);
        return !SHOWN.isEmpty();
    }

    /** Those of {@code warps} near enough to {@code eye} to be drawn: the {@link #MOST} that look largest from there. */
    static List<SpaceWarp> foremost(List<SpaceWarp> warps, Vec3 eye) {
        return warps.stream().filter(w -> w.centre().distanceTo(eye) - w.radius() < FARTHEST)
                .sorted(Comparator.comparingDouble(w -> w.centre().distanceTo(eye) / w.radius())).limit(MOST).toList();
    }

    /** Over the picture in {@code main}; {@code depth} is the world's without the hand, {@code near} with it. */
    public static void draw(RenderTarget main, RenderTarget copy, RenderTarget depth, RenderTarget near, Matrix4f viewProj, Matrix4f invViewProj) {
        ShaderInstance sh = shader;
        Minecraft mc = Minecraft.getInstance();
        if (sh == null || mc.level == null || SHOWN.isEmpty()) return;
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        for (int i = 0; i < SHOWN.size(); i++) {
            SpaceWarp w = SHOWN.get(i);
            float[] each = {(float) (w.centre().x - camera.x), (float) (w.centre().y - camera.y), (float) (w.centre().z - camera.z), w.radius(), w.pull(), w.twist(), w.ripple(), w.dim()};
            System.arraycopy(each, 0, DATA, i * FLOATS, FLOATS);
        }
        TIMER.begin();
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("ViewProjMat").set(viewProj);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        Vector3f seeing = FxPasses.eye(invViewProj);
        sh.safeGetUniform("Eye").set(seeing.x, seeing.y, seeing.z);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        sh.safeGetUniform("WarpCount").set((float) SHOWN.size());
        sh.safeGetUniform("Warps").set(DATA);
        double seconds = (mc.level.getGameTime() % 72000 + (double) mc.getTimer().getGameTimeDeltaPartialTick(false)) / 20;
        sh.safeGetUniform("Time").set((float) seconds);
        FxPasses.quad(sh, main);
        TIMER.end();
    }

    /** For a development scene. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    /** For a development scene: how many are drawn. */
    public static int shown() {
        return SHOWN.size();
    }

    @EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    static final class Shaders {
        private Shaders() {}

        @SubscribeEvent
        static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("space_warp"), DefaultVertexFormat.POSITION), s -> shader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("pressure"), DefaultVertexFormat.POSITION), s -> Pressure.shader = s);
        }
    }
}
