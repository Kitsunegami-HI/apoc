package dev.apoc.fx.client.smoke;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Draws the tall columns of smoke the server has lit ({@link dev.apoc.fx.SmokeColumns}) over the finished picture, before
 * the smoke clouds, which are nearer. They stand far past the drawn terrain, against the sky; what terrain and entities
 * there are hides them, by the depth copied before translucent terrain. An atmosphere's haze covers them as it does the
 * ground they stand on, so in an ash storm they are lost from sight like everything else.
 */
public final class ColumnRenderer {
    private record Lit(SmokeColumn column, long since, long until) {}

    private record Shown(SmokeColumn column, SmokeColumn.State state, float strength, double across, float seconds, Box box) {}

    /** The part of the screen one is in, 0–1 both ways from the lower left. */
    record Box(float x0, float y0, float x1, float y1) {
        static final Box ALL = new Box(0, 0, 1, 1);
    }

    /** The most drawn in a frame, the nearest first. */
    private static final int MOST = 4;

    private static final Int2ObjectMap<Lit> LIT = new Int2ObjectOpenHashMap<>();
    private static final List<Shown> SHOWN = new ArrayList<>();
    private static final SteadyTime TIME = new SteadyTime();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();

    private ColumnRenderer() {}

    public static void add(int id, SmokeColumn column, long since, long until) {
        if (column.sound()) LIT.put(id, new Lit(column, since, until));
    }

    public static void end(int id, long until) {
        LIT.computeIfPresent(id, (i, lit) -> new Lit(lit.column, lit.since, until));
    }

    public static void clear() {
        LIT.clear();
        SHOWN.clear();
        TIME.reset();
    }

    /** For a development scene: measures the GPU time of the columns. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    /** For a development scene: how many the last frame drew. */
    public static int shown() {
        return SHOWN.size();
    }

    /** Before each frame: whether there may be any to draw. Forgets those that are over. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || LIT.isEmpty()) return false;
        TIME.read(mc.level.getGameTime(), mc.getTimer().getGameTimeDeltaPartialTick(false));
        LIT.values().removeIf(lit -> TIME.since(lit.until) >= SmokeColumn.END_TICKS);
        return !LIT.isEmpty();
    }

    /** Once the frame's camera is known: finds out which are on the screen. Returns whether any is. */
    public static boolean prepare(Vec3 camera, Matrix4f viewProj) {
        SHOWN.clear();
        if (blind(Minecraft.getInstance())) return false;
        Vector2f lean = lean();
        for (Lit lit : LIT.values()) {
            double age = TIME.since(lit.since);
            SmokeColumn.State state = lit.column.state(age, TIME.since(lit.until));
            double across = lit.column.across(camera);
            float strength = SmokeColumn.seen(across);
            if (!state.any() || strength <= 0) continue;
            Box box = box(lit.column, state, lean, camera, viewProj);
            if (box != null) SHOWN.add(new Shown(lit.column, state, strength, across, (float) (age / 20), box));
        }
        SHOWN.sort(Comparator.comparingDouble(Shown::across));
        if (SHOWN.size() > MOST) SHOWN.subList(MOST, SHOWN.size()).clear();
        return !SHOWN.isEmpty();
    }

    /** In water, lava or powder snow, or blinded, the world is seen a few blocks deep: no column shows through that. */
    private static boolean blind(Minecraft mc) {
        Camera camera = mc.gameRenderer.getMainCamera();
        return camera.getFluidInCamera() != FogType.NONE
                || mc.player != null && (mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS));
    }

    private static Vector2f lean() {
        double wind = SmokeColumn.wind(TIME.now());
        return new Vector2f((float) Math.cos(wind), (float) Math.sin(wind)).mul(SmokeColumn.LEAN);
    }

    /** How wide its hull is at {@code up} blocks above the ground: room for its billows and for how it sways. */
    static float hull(SmokeColumn column, float up) {
        return column.foot() * 1.25f + up * ((column.radius() - column.foot()) / column.height() * 1.15f + SWAY);
    }

    /** How far it sways, in blocks for each block up. The shader has the same. */
    static final float SWAY = 0.03f;
    private static final int RINGS = 6;

    /** What part of the screen it is in; null if none. */
    static @Nullable Box box(SmokeColumn column, SmokeColumn.State state, Vector2f lean, Vec3 camera, Matrix4f viewProj) {
        Vector3f base = column.base().subtract(camera).toVector3f();
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        int behind = 0, points = 0;
        for (int ring = 0; ring <= RINGS; ring++) {
            float up = Mth.lerp((float) ring / RINGS, state.bottom(), state.top());
            float reach = hull(column, up);
            for (int corner = 0; corner < 4; corner++) {
                float x = base.x + lean.x * up + ((corner & 1) == 0 ? -reach : reach), z = base.z + lean.y * up + ((corner & 2) == 0 ? -reach : reach);
                Vector4f clip = viewProj.transform(new Vector4f(x, base.y + up, z, 1));
                points++;
                if (clip.w < 0.05f) {
                    behind++;
                    continue;
                }
                x0 = Math.min(x0, clip.x / clip.w);
                x1 = Math.max(x1, clip.x / clip.w);
                y0 = Math.min(y0, clip.y / clip.w);
                y1 = Math.max(y1, clip.y / clip.w);
            }
        }
        if (behind == points) return null;
        if (behind > 0) return Box.ALL;
        if (x0 > 1 || x1 < -1 || y0 > 1 || y1 < -1) return null;
        return new Box(share(x0), share(y0), share(x1), share(y1));
    }

    private static float share(float ndc) {
        return Mth.clamp(ndc * 0.5f + 0.5f, 0, 1);
    }

    /** Draws over {@code main}: the farthest first. {@code depth} and {@code near} as for {@link SmokeClouds#draw}. */
    public static void draw(RenderTarget main, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = SmokeShaders.column;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (sh == null || level == null || SHOWN.isEmpty()) return;
        TIMER.begin();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float day = Mth.clamp((level.getSkyDarken(pt) - 0.2f) / 0.8f, 0, 1);
        Vector2f lean = lean();
        Vector3f eye = FxPasses.eye(invViewProj);

        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        sh.safeGetUniform("Eye").set(eye.x, eye.y, eye.z);
        sh.safeGetUniform("ColumnLean").set(lean.x, lean.y);
        // Lit from one side by the sun, or the moon; evenly while either is on the horizon, so nothing jumps when they change.
        float angle = level.getSunAngle(pt), height = Mth.cos(angle);
        float side = Math.signum(height) * Mth.clamp(Math.abs(height) * 4, 0, 1);
        sh.safeGetUniform("SunSide").set(-Mth.sin(angle) * side, height * side, 0f);
        AtmosphereRenderer.hazeUniforms(sh);
        for (int i = SHOWN.size() - 1; i >= 0; i--) {
            Shown shown = SHOWN.get(i);
            SmokeColumn column = shown.column;
            Vec3 base = column.base().subtract(camera);
            float red = (column.color() >> 16 & 255) / 255f, green = (column.color() >> 8 & 255) / 255f, blue = (column.color() & 255) / 255f;
            // Seen at night too: it is a mark. Dimmed, and lit from below by what burns at its foot.
            float light = 0.3f + 0.7f * day, glow = 0.75f * (1 - day);
            sh.safeGetUniform("ColumnBase").set((float) base.x, (float) base.y, (float) base.z);
            sh.safeGetUniform("ColumnShape").set(column.height(), column.foot(), column.radius(), column.seed());
            sh.safeGetUniform("ColumnSpan").set(shown.state.bottom(), shown.state.top(), shown.state.thick(), shown.seconds);
            sh.safeGetUniform("ColumnColor").set(red * light, green * light, blue * light, shown.strength);
            sh.safeGetUniform("ColumnGlow").set(red * glow, green * glow, blue * glow);
            sh.apply();
            Box box = shown.box;
            BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            bb.addVertex(box.x0, box.y0, 0);
            bb.addVertex(box.x1, box.y0, 0);
            bb.addVertex(box.x1, box.y1, 0);
            bb.addVertex(box.x0, box.y1, 0);
            BufferUploader.draw(bb.buildOrThrow());
            sh.clear();
        }
        RenderSystem.disableBlend();
        TIMER.end();
    }
}
