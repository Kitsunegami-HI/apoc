package dev.apoc.fx.client.veil;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.ApocFx;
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

/**
 * Lays what is thin or shines over the finished picture ({@link Veil}), so that it is the same under any shader pack: they
 * do as they like with what an entity draws half seen through (Photon has it solid, others only add it to what is behind).
 * It is hidden by what stands before it, but not by water and glass, and does not hide anything itself; haze covers it by
 * how far off it is. A client feature {@link #register registers} what knows of them, which is asked anew before each
 * frame. With none in sight nothing is drawn.
 */
public final class Veils {
    /** What knows of the veils there are now. */
    @FunctionalInterface
    public interface Source {
        void collect(float partialTick, Consumer<Veil> veils);
    }

    /** None further off than this is drawn, in blocks. */
    static final double FARTHEST = 128;

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Veil> SHOWN = new ArrayList<>();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();
    private static @Nullable ByteBufferBuilder thinBytes, lightBytes;
    private static @Nullable ShaderInstance shader;

    private Veils() {}

    /** For good: once, as the mod loads. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Before a frame: asks for them; whether there is anything to draw. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SOURCES.isEmpty()) return false;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        // The last frame's, as this one's is not known yet: with room for how far the view turns between the two.
        Frustum view = mc.levelRenderer.getFrustum();
        for (Source source : SOURCES) source.collect(partial, v -> {
            if (v.sound() && (view == null || view.isVisible(AABB.ofSize(v.centre(), 2, 2, 2).inflate(v.radius())))) SHOWN.add(v);
        });
        if (SHOWN.isEmpty()) return false;
        List<Veil> kept = inOrder(SHOWN, mc.gameRenderer.getMainCamera().getPosition());
        SHOWN.clear();
        SHOWN.addAll(kept);
        return !SHOWN.isEmpty();
    }

    /** Those of {@code veils} near enough to {@code eye} to be drawn, the furthest first: a nearer one goes over it. */
    static List<Veil> inOrder(List<Veil> veils, Vec3 eye) {
        return veils.stream().filter(v -> v.centre().distanceTo(eye) - v.radius() < FARTHEST)
                .sorted(Comparator.comparingDouble((Veil v) -> v.centre().distanceToSqr(eye)).reversed()).toList();
    }

    /** Over the picture in {@code main}; {@code depth} is the world's without the hand, {@code near} with it. */
    public static void draw(RenderTarget main, RenderTarget depth, RenderTarget near, Matrix4f viewProj, Matrix4f invViewProj) {
        ShaderInstance sh = shader;
        if (sh == null || SHOWN.isEmpty()) return;
        if (thinBytes == null) thinBytes = new ByteBufferBuilder(1 << 16);
        if (lightBytes == null) lightBytes = new ByteBufferBuilder(1 << 16);
        BufferBuilder thin = new BufferBuilder(thinBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        BufferBuilder light = new BufferBuilder(lightBytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (Veil v : SHOWN) v.painter().paint(eye, thin, light);
        MeshData skins = thin.build(), glows = light.build();
        if (skins == null && glows == null) return;
        TIMER.begin();
        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("ViewProjMat").set(viewProj);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        AtmosphereRenderer.hazeUniforms(sh);
        sh.apply();
        if (skins != null) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            BufferUploader.draw(skins);
        }
        if (glows != null) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            BufferUploader.draw(glows);
        }
        sh.clear();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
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
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("veil"), DefaultVertexFormat.POSITION_COLOR), s -> shader = s);
        }
    }
}
