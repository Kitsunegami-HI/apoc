package dev.apoc.fx.client.smoke;

import com.mojang.blaze3d.pipeline.RenderTarget;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Localized world-space volumetric smoke and chemical mist clouds, rendered in {@code FxPasses} over the finished scene
 * and depth copies so vanilla, Sodium and Iris shader packs share the same obstruction-aware behaviour.
 */
public final class SmokeClouds {
    @FunctionalInterface
    public interface Source {
        void collect(float partialTick, Consumer<SmokeCloud> clouds);
    }

    /** Maximum clouds drawn per frame, prioritized nearest first and rendered back-to-front. */
    static final int MOST = 16;

    private record Shown(SmokeCloud cloud, float strength, double distance) {}

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Shown> SHOWN = new ArrayList<>();

    private SmokeClouds() {}

    /** Registers a persistent cloud source when the client mod initializes. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Removes a cloud source (for development scenes). */
    public static void unregister(Source source) {
        SOURCES.remove(source);
    }

    /** Before each frame: gathers active clouds within sight range. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SOURCES.isEmpty()) return false;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Source source : SOURCES) {
            source.collect(pt, cloud -> {
                if (!cloud.sound()) return;
                double dist = cloud.center().distanceTo(cam);
                float strength = cloud.seen(dist);
                if (strength > 0f) SHOWN.add(new Shown(cloud, strength, dist));
            });
        }
        if (SHOWN.isEmpty()) return false;
        if (SHOWN.size() > MOST) {
            SHOWN.sort(Comparator.comparingDouble(Shown::distance));
            SHOWN.subList(MOST, SHOWN.size()).clear();
        }
        // Sort back-to-front for alpha compositing.
        SHOWN.sort((a, b) -> Double.compare(b.distance(), a.distance()));
        return true;
    }

    /** Draws every collected smoke cloud over {@code main} using alpha blending. */
    public static void draw(RenderTarget main, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = SmokeShaders.cloud;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (sh == null || level == null || SHOWN.isEmpty()) return;

        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float skyLight = Mth.clamp(level.getSkyDarken(pt), 0f, 1f);
        Vector3f seeing = eye(invViewProj);

        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        sh.safeGetUniform("Eye").set(seeing.x, seeing.y, seeing.z);

        for (Shown shown : SHOWN) {
            SmokeCloud cloud = shown.cloud();
            Vec3 rel = cloud.center().subtract(cam);
            float lit = ambientAt(level, cloud.center(), skyLight);
            int rgb = cloud.color();
            float r = ((rgb >> 16) & 0xFF) / 255f * lit;
            float g = ((rgb >> 8) & 0xFF) / 255f * lit;
            float b = (rgb & 0xFF) / 255f * lit;

            sh.safeGetUniform("CloudCenter").set((float) rel.x, (float) rel.y, (float) rel.z, cloud.ageSeconds());
            sh.safeGetUniform("CloudShape").set(cloud.radius(), cloud.height() * 0.5f, cloud.radius(), cloud.density());
            sh.safeGetUniform("CloudColor").set(r, g, b, shown.strength());
            sh.safeGetUniform("CloudSeed").set(cloud.seed());
            sh.apply();
            BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            bb.addVertex(0f, 0f, 0f);
            bb.addVertex(1f, 0f, 0f);
            bb.addVertex(1f, 1f, 0f);
            bb.addVertex(0f, 1f, 0f);
            BufferUploader.draw(bb.buildOrThrow());
            sh.clear();
        }

        RenderSystem.disableBlend();
    }

    private static float ambientAt(ClientLevel level, Vec3 pos, float skyBright) {
        BlockPos bp = BlockPos.containing(pos);
        float blockLight = level.getBrightness(LightLayer.BLOCK, bp) / 15f;
        float skyFactor = level.getBrightness(LightLayer.SKY, bp) / 15f * skyBright;
        return Mth.clamp(Math.max(skyFactor, blockLight), 0.2f, 1.0f);
    }

    private static Vector3f eye(Matrix4f invViewProj) {
        Vector4f eye = invViewProj.transform(new Vector4f(0, 0, 1, 0));
        if (!(Math.abs(eye.w) > 1.0e-12f)) return new Vector3f();
        Vector3f out = new Vector3f(eye.x / eye.w, eye.y / eye.w, eye.z / eye.w);
        return out.isFinite() ? out : new Vector3f();
    }
}
