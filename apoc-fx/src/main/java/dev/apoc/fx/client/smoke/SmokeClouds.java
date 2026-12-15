package dev.apoc.fx.client.smoke;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.client.FxClock;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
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

    /** Normalized radius &amp; density multiplier along a synced smoke cloud's grow-hold-fade envelope. */
    public record EnvelopeSample(float radiusScale, float densityScale) {}

    private record Synced(
            int id, Vec3 center, float radius, float height, int color,
            float density, float seed, double startTick, int durationTicks) {}

    private record Shown(SmokeCloud cloud, float strength, double distance) {}

    /** Maximum clouds drawn per frame, prioritized nearest first and rendered back-to-front. */
    static final int MOST = 16;

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final Int2ObjectMap<Synced> SYNCED = new Int2ObjectOpenHashMap<>();
    private static final List<SmokeCloud> CANDIDATES = new ArrayList<>();
    private static final List<Shown> SHOWN = new ArrayList<>();
    private static boolean prepared;

    private SmokeClouds() {}

    /** Registers a persistent client cloud source when the mod initializes. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Removes a client cloud source (for development scenes). */
    public static void unregister(Source source) {
        SOURCES.remove(source);
    }

    /** Adds or updates a server-synced smoke cloud timeline. */
    public static void addSynced(
            int id, Vec3 center, float radius, float height, int color,
            float density, float seed, int durationTicks, int elapsedTicks) {
        if (durationTicks <= 0 || !new SmokeCloud(center, radius, height, color & 0xFFFFFF, density, 0f, seed).sound()) {
            return;
        }
        double start = FxClock.now() - Math.max(0, elapsedTicks);
        SYNCED.put(id, new Synced(id, center, radius, height, color & 0xFFFFFF, density, seed, start, durationTicks));
    }

    /** Removes a server-synced smoke cloud early. */
    public static void removeSynced(int id) {
        SYNCED.remove(id);
    }

    /** Drops expired synced clouds on client tick. */
    public static void tick() {
        if (SYNCED.isEmpty()) return;
        double now = FxClock.now();
        SYNCED.values().removeIf(s -> (now - s.startTick) >= s.durationTicks);
    }

    /** Clears all server-synced smoke clouds (e.g. dimension change or logout). */
    public static void clear() {
        SYNCED.clear();
        CANDIDATES.clear();
        SHOWN.clear();
        prepared = false;
    }

    /** Smooth grow-and-fade curve for synced smoke timelines without sudden pop-in/out. */
    public static EnvelopeSample envelope(double ageTicks, int durationTicks) {
        if (durationTicks <= 0 || ageTicks < 0.0 || ageTicks >= durationTicks) {
            return new EnvelopeSample(0f, 0f);
        }
        double growTicks = Math.max(1.0, Math.min(16.0, durationTicks * 0.2));
        double fadeTicks = Math.max(1.0, Math.min(50.0, durationTicks * 0.3));
        float grow = smoothstep((float) (ageTicks / growTicks));
        float fade = smoothstep((float) ((durationTicks - ageTicks) / fadeTicks));
        return new EnvelopeSample(0.35f + 0.65f * grow, grow * fade);
    }

    private static float smoothstep(float x) {
        float c = Mth.clamp(x, 0f, 1f);
        return c * c * (3f - 2f * c);
    }

    /** Before each frame (prior to Camera.setup): gathers all sound candidate clouds for this frame. */
    public static boolean frame() {
        CANDIDATES.clear();
        SHOWN.clear();
        prepared = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (SOURCES.isEmpty() && SYNCED.isEmpty())) return false;
        double now = FxClock.now();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        for (Synced s : SYNCED.values()) {
            double age = Math.max(0.0, now - s.startTick);
            EnvelopeSample env = envelope(age, s.durationTicks);
            if (env.densityScale() <= 1.0e-4f) continue;
            SmokeCloud cloud = new SmokeCloud(
                    s.center, s.radius * env.radiusScale(), s.height * (0.5f + 0.5f * env.radiusScale()),
                    s.color, s.density * env.densityScale(), (float) (age / 20.0), s.seed);
            if (cloud.sound()) CANDIDATES.add(cloud);
        }
        for (Source source : SOURCES) {
            source.collect(pt, cloud -> {
                if (cloud.sound()) CANDIDATES.add(cloud);
            });
        }
        return !CANDIDATES.isEmpty();
    }

    /** Once the current frame's camera is ready: filters by distance, prioritizes nearest {@link #MOST}, and sorts back-to-front. */
    public static boolean prepare(Vec3 cam) {
        if (prepared) return !SHOWN.isEmpty();
        prepared = true;
        SHOWN.clear();
        if (CANDIDATES.isEmpty()) return false;
        for (SmokeCloud cloud : CANDIDATES) {
            double dist = cloud.center().distanceTo(cam);
            float strength = cloud.seen(dist);
            if (strength > 0f) SHOWN.add(new Shown(cloud, strength, dist));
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
        if (sh == null || level == null) return;

        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        if (!prepare(cam)) return;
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
