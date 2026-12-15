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
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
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
            float density, float seed, long startGameTime, int durationTicks) {}

    record Shown(SmokeCloud cloud, float strength, double distance) {}

    private record Candidate(Shown shown, int tier) {}

    /** Maximum clouds drawn per frame, prioritized by camera/sightline impact and rendered back-to-front. */
    static final int MOST = 16;

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final Int2ObjectMap<Synced> SYNCED = new Int2ObjectOpenHashMap<>();
    private static @Nullable ResourceKey<Level> syncedDimension;
    private static final List<SmokeCloud> CANDIDATES = new ArrayList<>();
    private static final List<Shown> SHOWN = new ArrayList<>();
    private static boolean prepared;
    /**
     * The world time the clouds were last drawn at. The client counts world time on by itself and the server sets it back
     * when it runs slow (each second): clouds then stand still until it catches up, instead of jumping back.
     */
    private static long shownTick = Long.MIN_VALUE;
    private static float shownPartial;
    /** A set-back longer than this is not lag (a new world): the clouds go by the new time at once. */
    private static final long LONGEST_HOLD = 60;

    private SmokeClouds() {}

    /** Registers a persistent client cloud source when the mod initializes. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Removes a client cloud source (for development scenes). */
    public static void unregister(Source source) {
        SOURCES.remove(source);
    }

    /** Adds or updates a server-synced smoke cloud timeline anchored to shared world {@code gameTime}. */
    public static void addSynced(
            int id, Vec3 center, float radius, float height, int color,
            float density, float seed, long startGameTime, int durationTicks, @Nullable ResourceKey<Level> dimension) {
        if (durationTicks <= 0 || !new SmokeCloud(center, radius, height, color & 0xFFFFFF, density, 0f, seed).sound()) {
            return;
        }
        if (syncedDimension != null && dimension != null && !syncedDimension.equals(dimension)) {
            SYNCED.clear();
        }
        if (dimension != null) syncedDimension = dimension;
        SYNCED.put(id, new Synced(id, center, radius, height, color & 0xFFFFFF, density, seed, startGameTime, durationTicks));
    }

    /** Removes a server-synced smoke cloud early. */
    public static void removeSynced(int id) {
        SYNCED.remove(id);
    }

    /** Drops dimension-mismatched or long-expired synced clouds on client tick (server also sends {@code RemoveSmoke}). */
    public static void tick() {
        if (SYNCED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (syncedDimension != null && !syncedDimension.equals(mc.level.dimension())) {
            clear();
            return;
        }
        long gameTime = mc.level.getGameTime();
        SYNCED.values().removeIf(s -> (gameTime - s.startGameTime) >= s.durationTicks + 100L);
    }

    /** Clears all server-synced smoke clouds (e.g. dimension change or logout). */
    public static void clear() {
        SYNCED.clear();
        syncedDimension = null;
        CANDIDATES.clear();
        SHOWN.clear();
        prepared = false;
        shownTick = Long.MIN_VALUE;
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
        if (mc.level == null) return false;
        if (syncedDimension != null && !syncedDimension.equals(mc.level.dimension())) {
            SYNCED.clear();
            syncedDimension = null;
        }
        if (SOURCES.isEmpty() && SYNCED.isEmpty()) return false;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        long tick = mc.level.getGameTime();
        if (shownTick != Long.MIN_VALUE && (tick < shownTick || tick == shownTick && pt < shownPartial)
                && shownTick - tick <= LONGEST_HOLD) {
            tick = shownTick;
            pt = shownPartial;
        }
        shownTick = tick;
        shownPartial = pt;
        for (Synced s : SYNCED.values()) {
            double age = age(tick, pt, s.startGameTime);
            if (age < 0.0 || age >= s.durationTicks) continue;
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

    /** Once the current frame's camera is ready: frustum-culls, prioritizes enveloping/sightline clouds up to {@link #MOST}, and sorts back-to-front. */
    public static boolean prepare(Vec3 cam, Matrix4f viewProj, Matrix4f invViewProj) {
        if (prepared) return !SHOWN.isEmpty();
        prepared = true;
        SHOWN.clear();
        if (CANDIDATES.isEmpty()) return false;
        SHOWN.addAll(selectShown(CANDIDATES, cam, forward(invViewProj), viewProj));
        return !SHOWN.isEmpty();
    }

    /** Ticks since {@code start}, in whole ticks first: a long plus a float is worked out in floats, 8 ticks apart by day 39. */
    static double age(long tick, float partial, long start) {
        return (tick - start) + (double) partial;
    }

    /**
     * Where the middle of the screen looks, as the shader sees it: view bobbing and the tilt on being hurt are in the
     * matrices, not in the camera's look vector.
     */
    static Vec3 forward(Matrix4f invViewProj) {
        Vector3f near = invViewProj.transformProject(new Vector3f(0, 0, -1));
        Vector3f far = invViewProj.transformProject(new Vector3f(0, 0, 1));
        Vector3f dir = far.sub(near);
        if (!dir.isFinite() || dir.lengthSquared() < 1.0e-12f) {
            Vector3f look = Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector();
            return new Vec3(look.x(), look.y(), look.z());
        }
        dir.normalize();
        return new Vec3(dir.x, dir.y, dir.z);
    }

    static List<Shown> selectShown(List<SmokeCloud> candidates, Vec3 cam, Vec3 forward, Matrix4f viewProj) {
        if (candidates.isEmpty()) return List.of();
        FrustumIntersection frustum = new FrustumIntersection(viewProj);
        Vec3 fwd = forward.lengthSqr() > 1.0e-8 ? forward.normalize() : new Vec3(0, 0, 1);
        List<Candidate> visible = new ArrayList<>(candidates.size());
        for (SmokeCloud cloud : candidates) {
            double dist = cloud.center().distanceTo(cam);
            float strength = cloud.seen(dist);
            if (strength <= 0f) continue;

            Vec3 rel = cloud.center().subtract(cam);
            double rx = cloud.radius();
            double ry = cloud.height() * 0.5;
            double rz = cloud.radius();
            double normDistSq = (rel.x * rel.x) / (rx * rx) + (rel.y * rel.y) / (ry * ry) + (rel.z * rel.z) / (rz * rz);
            boolean envelops = normDistSq <= 1.0;

            float boundR = (float) (Math.max(rx, ry) * 1.15);
            if (!envelops && !frustum.testSphere((float) rel.x, (float) rel.y, (float) rel.z, boundR)) {
                continue;
            }

            double ox = -rel.x / rx, oy = -rel.y / ry, oz = -rel.z / rz;
            double dx = fwd.x / rx, dy = fwd.y / ry, dz = fwd.z / rz;
            double denom = dx * dx + dy * dy + dz * dz;
            double t = denom > 1.0e-12 ? Math.max(0.0, -(ox * dx + oy * dy + oz * dz) / denom) : 0.0;
            double ex = ox + t * dx, ey = oy + t * dy, ez = oz + t * dz;
            double missSq = ex * ex + ey * ey + ez * ez;
            int tier = envelops ? 0 : (missSq <= 1.0 ? 1 : 2);
            visible.add(new Candidate(new Shown(cloud, strength, dist), tier));
        }
        if (visible.isEmpty()) return List.of();
        if (visible.size() > MOST) {
            visible.sort(Comparator.comparingInt(Candidate::tier)
                    .thenComparingDouble(c -> c.shown().distance()));
            visible.subList(MOST, visible.size()).clear();
        }
        List<Shown> out = new ArrayList<>(visible.size());
        for (Candidate c : visible) out.add(c.shown());
        // Sort back-to-front for alpha compositing.
        out.sort((a, b) -> Double.compare(b.distance(), a.distance()));
        return out;
    }

    /** Draws every collected smoke cloud over {@code main} using alpha blending. */
    public static void draw(RenderTarget main, RenderTarget depth, RenderTarget near, Matrix4f viewProj, Matrix4f invViewProj) {
        ShaderInstance sh = SmokeShaders.cloud;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (sh == null || level == null) return;

        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        if (!prepare(cam, viewProj, invViewProj)) return;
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
