package dev.apoc.fx.client.atmosphere;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import dev.apoc.fx.atmosphere.AirNoise;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import dev.apoc.fx.atmosphere.GroundMap;
import dev.apoc.fx.atmosphere.MapRefresh;
import dev.apoc.fx.client.FxClock;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.ShaderPacks;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the atmosphere at apoc-fx's one insertion point, after the glow of things dissolving and before depth of field:
 * <ol>
 *     <li>haze, clouds, mist and flashes, one full-screen pass over the picture, by the depth copied before translucent terrain;</li>
 *     <li>the particles, one instanced draw per layer, their places worked out on the GPU from the instance number;</li>
 *     <li>grade, lens surface and vignette, one full-screen pass.</li>
 * </ol>
 * The first-person hand is not in the depth copied before translucent terrain, so a second copy is taken here, at the
 * insertion point: vanilla and Sodium clear the depth before the hand, so it holds the hand alone; under Iris with a
 * shader pack the hand is in it too. Whatever that copy has within {@link #NEAR_HAND} blocks is treated as near: no haze
 * over it, and particles behind it hidden.
 */
public final class AtmosphereRenderer {
    /** Pixels closer than this in the depth at the insertion point are the hand (or a pane against the face). */
    public static final float NEAR_HAND = 1.5f;
    /** Columns of the height map on each side; the particles' box never reaches past it (radius at most 32). */
    static final int MAP = 64;
    /** Ticks between refreshes of the height map, and blocks the camera may move before it is refreshed early. */
    private static final int MAP_TICKS = 20, MAP_MOVE = 8;
    /**
     * The shaders get the time in seconds wrapped to this, so a float holds it to a fraction of a millisecond; whatever
     * moves with time does so a whole number of times per period ({@code atmosphere_time.glsl}), so nothing jumps
     * when it wraps.
     */
    public static final int TIME_PERIOD = 3600;

    private static final float[] HEIGHTS = new float[MAP * MAP];
    private static final MapRefresh REFRESH = new MapRefresh(MAP_TICKS, MAP_MOVE);
    private static int mapX, mapZ;
    private static boolean mapDirty, mapValid;
    private static int heightTexture = -1, vao = -1, vbo = -1;

    private static final GpuTimer TIMER = new GpuTimer();
    /** Particles drawn since {@link #takeParticlesDrawn} last read them, and in the last frame, for development scenes. */
    private static long particlesDrawn;
    private static int particlesLastFrame;

    private AtmosphereRenderer() {}

    /** Whether the haze, the particles or a flash need the world's depth this frame. */
    public static boolean needsDepth() {
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        return m.haze || m.clouds || m.mist || !m.particles.isEmpty() || m.flashRate > 0 || AtmosphereClient.flash() > 0;
    }

    /** Whether the picture is wanted as it is when only the sky has been drawn. */
    public static boolean needsSky() {
        return AtmosphereClient.mixed().clouds;
    }

    /** Whether the depth is wanted with translucent terrain in it as well: under a shader pack water stays as it was. */
    public static boolean needsFace() {
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        return (m.haze || m.mist) && !ShaderPacks.inUse();
    }

    /** Whether a full-screen pass runs this frame. */
    public static boolean active() {
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        return m.any() || lensAny();
    }

    private static boolean lensAny() {
        for (AtmosphereProfile.LensKind k : AtmosphereProfile.LensKind.values()) if (AtmosphereClient.lens(k) > 0) return true;
        return false;
    }

    /** For a development scene: how many particles the last frame drew. */
    public static int particlesLastFrame() {
        return particlesLastFrame;
    }

    /** For a development scene: how many particles were drawn since it last asked. */
    public static long takeParticlesDrawn() {
        long n = particlesDrawn;
        particlesDrawn = 0;
        return n;
    }

    /** For a development scene: measure the GPU time of these passes (null while not measuring). */
    public static GpuTimer timer() {
        return TIMER;
    }

    /**
     * What is in the air: the haze and flashes, the particles. Draws onto {@code main}, which is bound. {@code copy} is
     * a scratch colour target of the same size; {@code depth} is the copy taken before translucent terrain (null if none
     * this frame), {@code near} the copy taken here, {@code face} the one taken after translucent terrain and {@code sky} the
     * picture when only the sky had been drawn (null: not taken).
     */
    public static void drawAir(RenderTarget main, RenderTarget copy, @Nullable RenderTarget depth, @Nullable RenderTarget near, @Nullable RenderTarget face,
                               @Nullable RenderTarget sky, Matrix4f viewProj, Matrix4f invViewProj) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        particlesLastFrame = 0;
        TIMER.begin();
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float[] light = light(mc, m.night);
        float indoor = AtmosphereClient.hazeIndoor(pt), inAir = AtmosphereClient.inAir(pt);
        // Flashes light the sky and the distance: not indoors, underground or under water.
        float flash = AtmosphereClient.flash() * m.flashBrightness * (1 - AtmosphereClient.indoor(pt)) * inAir;
        boolean withDepth = depth != null && near != null;

        if (withDepth && (m.haze || m.clouds || m.mist || flash > 0) && AtmosphereShaders.haze != null) {
            FxPasses.blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = AtmosphereShaders.haze;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            sh.setSampler("DepthSampler", depth.getDepthTextureId());
            sh.setSampler("FaceSampler", (face == null ? depth : face).getDepthTextureId());
            sh.setSampler("NearSampler", near.getDepthTextureId());
            sh.safeGetUniform("InvViewProjMat").set(invViewProj);
            sh.safeGetUniform("NearHand").set(NEAR_HAND);
            hazeUniforms(sh, m, eye, light, indoor, inAir);
            sh.setSampler("SkySampler", (sky == null ? copy : sky).getColorTextureId());
            sh.setSampler("AirSampler", AirTexture.id());
            cloudUniforms(sh, mc, m, pt, inAir);
            sh.setSampler("GroundSampler", MistGround.id());
            mistUniforms(sh, mc, m, eye, light, inAir);
            sh.safeGetUniform("Flash").set(m.flashColor[0] * flash, m.flashColor[1] * flash, m.flashColor[2] * flash);
            FxPasses.quad(sh, main);
        }

        if (withDepth && !m.particles.isEmpty() && inAir > 0 && AtmosphereShaders.particles != null && mapValid) {
            particles(mc, main, m, depth, near, viewProj, invViewProj, camera, eye, light, indoor, inAir);
        }
    }

    /** What is over the picture: the grade, the lens surface and the vignette. After {@link #drawAir}, {@code copy} as there. */
    public static void drawGrade(RenderTarget main, RenderTarget copy) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        float[] light = light(mc, m.night);
        boolean lens = lensAny();
        if ((m.grade || lens) && AtmosphereShaders.grade != null) {
            FxPasses.blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = AtmosphereShaders.grade;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            sh.safeGetUniform("Tint").set(m.tint[0], m.tint[1], m.tint[2]);
            sh.safeGetUniform("Wash").set(m.wash[0], m.wash[1], m.wash[2], m.washAmount);
            sh.safeGetUniform("Saturation").set(m.saturation);
            sh.safeGetUniform("Contrast").set(m.contrast);
            sh.safeGetUniform("Exposure").set((float) Math.pow(2, m.exposure));
            sh.safeGetUniform("Lift").set(m.lift);
            sh.safeGetUniform("Vignette").set(m.vignette);
            lensUniform(sh, "Dust", AtmosphereProfile.LensKind.DUST, light);
            lensUniform(sh, "Frost", AtmosphereProfile.LensKind.FROST, light);
            lensUniform(sh, "Water", AtmosphereProfile.LensKind.WATER, light);
            sh.safeGetUniform("LensTime").set(seconds());
            sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
            FxPasses.quad(sh, main);
        }
        TIMER.end();
    }

    /** The light on the haze and the particles, by the sky: red, green, blue; {@code night}: what is left of it at night. */
    private static float[] light(Minecraft mc, float[] night) {
        float day = day(mc);
        return new float[] {Mth.lerp(day, night[0], 1), Mth.lerp(day, night[1], 1), Mth.lerp(day, night[2], 1)};
    }

    /** The haze's colour as it is lit now: red, green, blue. */
    static float[] hazeColor(Minecraft mc) {
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        float[] light = light(mc, m.night);
        return new float[] {m.hazeColor[0] * light[0], m.hazeColor[1] * light[1], m.hazeColor[2] * light[2]};
    }

    /** How light the sky is, 0 at night to 1 on a clear day. */
    private static float day(Minecraft mc) {
        return Mth.clamp((mc.level.getSkyDarken(mc.getTimer().getGameTimeDeltaPartialTick(false)) - 0.2f) / 0.8f, 0, 1);
    }

    private static void lensUniform(ShaderInstance sh, String name, AtmosphereProfile.LensKind kind, float[] light) {
        int c = AtmosphereClient.lensColor(kind);
        // Vanilla's distortion effects setting scales it: at 0 there is none.
        float amount = AtmosphereClient.lens(kind) * Minecraft.getInstance().options.screenEffectScale().get().floatValue();
        sh.safeGetUniform(name).set((c >> 16 & 255) / 255f * light[0], (c >> 8 & 255) / 255f * light[1], (c & 255) / 255f * light[2], amount);
    }

    /** The haze's uniforms ({@code shaders/include/haze.glsl}) as they are now, for a pass that is hazed by it. */
    public static void hazeUniforms(ShaderInstance sh) {
        Minecraft mc = Minecraft.getInstance();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        hazeUniforms(sh, m, mc.gameRenderer.getMainCamera().getPosition(), light(mc, m.night), AtmosphereClient.hazeIndoor(pt), AtmosphereClient.inAir(pt));
    }

    /** The haze's uniforms ({@code shaders/include/haze.glsl}), shared by the haze pass and the particles. */
    private static void hazeUniforms(ShaderInstance sh, AtmosphereMix.Mixed m, Vec3 eye, float[] light, float indoor, float inAir) {
        float density = !m.haze ? 0 : m.density * (1 + m.hazeGust * m.gust * AtmosphereClient.gust()) * Mth.lerp(indoor, 1, m.indoorDensity) * inAir;
        sh.safeGetUniform("HazeColor").set(m.hazeColor[0] * light[0], m.hazeColor[1] * light[1], m.hazeColor[2] * light[2]);
        sh.safeGetUniform("HazeDensity").set(density);
        sh.safeGetUniform("HazeBase").set((float) (m.base - eye.y));
        sh.safeGetUniform("HazeFalloff").set(m.falloff);
        sh.safeGetUniform("HazeSky").set(m.sky);
        sh.safeGetUniform("HazeClear").set(m.indoor * indoor);
        sh.safeGetUniform("HazeBearing").set(m.bearingX, m.bearingZ);
        sh.safeGetUniform("HazeDirectional").set(m.directionalColor[0] * light[0], m.directionalColor[1] * light[1], m.directionalColor[2] * light[2],
                m.directional * inAir);
    }

    /** The clouds' uniforms ({@code shaders/include/clouds.glsl}). */
    private static void cloudUniforms(ShaderInstance sh, Minecraft mc, AtmosphereMix.Mixed m, float pt, float inAir) {
        float[] light = light(mc, m.cloudNight);
        float amount = m.clouds && AirTexture.ready() ? m.cloudAmount * inAir : 0;
        // Rain comes out of a closed sky: fewer gaps, and duller ones.
        float rain = mc.level.getRainLevel(pt), cover = Mth.lerp(0.5f * rain, m.cloudCover, 1), dull = 0.3f * rain;
        sh.safeGetUniform("CloudDark").set(m.cloudDark[0] * light[0], m.cloudDark[1] * light[1], m.cloudDark[2] * light[2]);
        sh.safeGetUniform("CloudLight").set(Mth.lerp(dull, m.cloudLight[0], m.cloudDark[0]) * light[0], Mth.lerp(dull, m.cloudLight[1], m.cloudDark[1]) * light[1],
                Mth.lerp(dull, m.cloudLight[2], m.cloudDark[2]) * light[2]);
        // No light through the gaps of a closed sky, nor at night.
        sh.safeGetUniform("CloudShape").set(cover, amount, amount * m.cloudShade * day(mc) * (1 - rain), 0f);
        sh.safeGetUniform("CloudOver").set(m.hazeOver, m.skyOver, 0f, 0f);
        double x = AtmosphereClient.cloudX(), z = AtmosphereClient.cloudZ();
        // The billows go a little faster than the masses, so the clouds change as they pass.
        double bx = 1.12 * (0.8 * x - 0.6 * z) / AirNoise.BILLOWS_WIDE, bz = 1.12 * (0.6 * x + 0.8 * z) / AirNoise.BILLOWS_WIDE;
        // The masses' place is wrapped after so many textures that the regions, .37 as wide, have come round too.
        sh.safeGetUniform("CloudOffset").set(wrap(x / AirNoise.MASSES_WIDE, 100), wrap(z / AirNoise.MASSES_WIDE, 100), wrap(bx, 1), wrap(bz, 1));
        // The sun goes up in the east (+X) and down in the west; the moon is across from it. What lies behind the clouds shows most when it is low.
        float turn = mc.level.getSunAngle(pt), up = Mth.cos(turn), day = Mth.clamp(up * 4 + 0.6f, 0, 1);
        float side = day > 0.5f ? 1 : -1, sun = Math.abs(day * 2 - 1);
        float strength = sun * (1 - rain) * (side > 0 ? 0.16f - 0.10f * Math.max(0, up) : 0.10f * mc.level.getMoonBrightness());
        sh.safeGetUniform("CloudGlow").set(-Mth.sin(turn) * side, up * side, 0f, strength);
        // Low, it lights a gap over the horizon, dull red, until it is well down.
        float low = (1 - (float) Mth.smoothstep(Mth.clamp((up - 0.05f) / 0.3f, 0, 1))) * (float) Mth.smoothstep(Mth.clamp((up + 0.25f) / 0.2f, 0, 1)) * (1 - rain);
        sh.safeGetUniform("CloudLow").set(0.30f * low, 0.17f * low, 0.09f * low, -Math.signum(Mth.sin(turn)));
    }

    /** The mist's uniforms ({@code shaders/include/mist.glsl}). */
    private static void mistUniforms(ShaderInstance sh, Minecraft mc, AtmosphereMix.Mixed m, Vec3 eye, float[] light, float inAir) {
        boolean on = m.mist && AirTexture.ready();
        float density = on ? m.mistDensity * Mth.lerp(day(mc), m.mistNight, m.mistDay) * inAir : 0;
        sh.safeGetUniform("MistColor").set(m.mistColor[0] * light[0], m.mistColor[1] * light[1], m.mistColor[2] * light[2]);
        sh.safeGetUniform("MistShape").set(density, (float) (Math.log(2) / Math.max(0.25f, m.mistHeight)), m.mistCover, m.mistFar);
        sh.safeGetUniform("MistPlace").set(wrap(AtmosphereClient.mistX(), 1), wrap(AtmosphereClient.mistZ(), 1),
                1 / (Math.max(10, m.mistPatch) * AirNoise.PATCHES), on ? AtmosphereClient.pools() * inAir : 0);
        sh.safeGetUniform("GroundPlace").set(wrap(eye.x, GroundMap.SPAN) / GroundMap.SPAN, wrap(eye.z, GroundMap.SPAN) / GroundMap.SPAN, 1f / GroundMap.SPAN, (float) eye.y);
        sh.safeGetUniform("MistPieces").set(mc.options.graphicsMode().get() == GraphicsStatus.FAST ? 6f : 10f);
    }

    private static void particles(Minecraft mc, RenderTarget main, AtmosphereMix.Mixed m, RenderTarget depth, RenderTarget near, Matrix4f viewProj,
                                  Matrix4f invViewProj, Camera camera, Vec3 eye, float[] light, float indoor, float inAir) {
        ensureQuad();
        uploadHeights();
        float setting = particleSetting(mc.options.particles().get());
        float[] wanted = new float[m.particles.size()];
        float day = day(mc);
        for (int i = 0; i < wanted.length; i++) {
            AtmosphereProfile.Particles p = m.particles.get(i).particles();
            wanted[i] = m.particles.get(i).count() * setting * Mth.lerp(day, p.night(), p.day()) * share(p.roofed(), indoor);
        }
        float[] counts = AtmosphereMix.share(wanted, AtmosphereMix.PARTICLE_BUDGET * setting);

        ShaderInstance sh = AtmosphereShaders.particles;
        Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
        float gust = 1 + m.gust * AtmosphereClient.gust();
        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.setSampler("HeightSampler", heightTexture);
        sh.safeGetUniform("ViewProjMat").set(viewProj);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(NEAR_HAND);
        sh.safeGetUniform("MapCamera").set((float) (eye.x - mapX), (float) eye.y, (float) (eye.z - mapZ));
        sh.safeGetUniform("MapSize").set((float) MAP);
        sh.safeGetUniform("CamLeft").set(left.x(), left.y(), left.z());
        sh.safeGetUniform("CamUp").set(up.x(), up.y(), up.z());
        sh.safeGetUniform("Time").set(seconds());
        hazeUniforms(sh, m, eye, light, indoor, inAir);
        for (int i = 0; i < counts.length; i++) {
            int n = Mth.ceil(counts[i]);
            if (n <= 0) continue;
            AtmosphereMix.ParticleLayer layer = m.particles.get(i);
            AtmosphereProfile.Particles p = layer.particles();
            double[] drift = AtmosphereClient.drift(layer);
            float bx = 2 * p.radius(), by = 1.5f * p.radius();
            sh.safeGetUniform("Box").set(bx, by, bx);
            sh.safeGetUniform("Shift").set(wrap(drift[0] - eye.x, bx), wrap(drift[1] - eye.y, by), wrap(drift[2] - eye.z, bx));
            sh.safeGetUniform("Velocity").set(m.windX * gust * p.wind(), -p.fall(), m.windZ * gust * p.wind());
            sh.safeGetUniform("SizeRange").set(p.sizeMin(), p.sizeMax());
            sh.safeGetUniform("Seed").set(AtmosphereMix.seed(layer.key(), layer.index()));
            sh.safeGetUniform("Flutter").set(p.flutter());
            sh.safeGetUniform("Count").set(counts[i]);
            sh.safeGetUniform("Streak").set(p.shape() == AtmosphereProfile.Shape.STREAK ? 1f : 0f);
            sh.safeGetUniform("Roofed").set(p.roofed() ? 1f : 0f);
            sh.safeGetUniform("Pulse").set(p.pulse());
            sh.safeGetUniform("Halo").set(p.halo());
            sh.safeGetUniform("Above").set(p.above());
            boolean add = p.blend() == AtmosphereProfile.Blend.ADD;
            int c = p.color();
            sh.safeGetUniform("ParticleColor").set((c >> 16 & 255) / 255f * (add ? 1 : light[0]), (c >> 8 & 255) / 255f * (add ? 1 : light[1]), (c & 255) / 255f * (add ? 1 : light[2]),
                    p.alpha() * inAir);
            sh.safeGetUniform("Additive").set(add ? 1f : 0f);
            if (add) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            else RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            sh.apply();
            GlStateManager._glBindVertexArray(vao);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, n);
            particlesDrawn += n;
            particlesLastFrame += n;
            sh.clear();
        }
        GlStateManager._glBindVertexArray(0);
        BufferUploader.invalidate();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }

    /**
     * How many of a layer's particles there are {@code indoor} (0 to 1; trees are no roof). Those that a roof keeps off are
     * left out column by column, so one sees them through a window; those that are under trees too would shine in a cellar.
     */
    static float share(boolean roofed, float indoor) {
        return roofed ? 1 : 1 - indoor;
    }

    /** The effect clock in seconds, wrapped to {@link #TIME_PERIOD}. */
    private static float seconds() {
        return (float) (FxClock.now() / 20 % TIME_PERIOD);
    }

    /** {@code v} into 0..size. */
    private static float wrap(double v, float size) {
        double r = v % size;
        return (float) (r < 0 ? r + size : r);
    }

    static float particleSetting(ParticleStatus status) {
        return switch (status) {
            case ALL -> 1;
            case DECREASED -> 0.5f;
            case MINIMAL -> 0.2f;
        };
    }

    /**
     * Each tick while particles show: the height map around the camera (vanilla's {@code MOTION_BLOCKING}, the one rain
     * and snow use), refreshed every {@link #MAP_TICKS} ticks or when the camera has moved {@link #MAP_MOVE} blocks.
     */
    static void tickHeights(Minecraft mc, Camera camera, boolean wanted) {
        if (!wanted || mc.level == null) {
            mapValid = false;
            REFRESH.invalidate();
            return;
        }
        BlockPos at = camera.getBlockPosition();
        if (!REFRESH.due(mc.level, at.getX(), at.getZ())) return;
        mapX = at.getX() - MAP / 2;
        mapZ = at.getZ() - MAP / 2;
        for (int z = 0; z < MAP; z++) {
            for (int x = 0; x < MAP; x++) HEIGHTS[z * MAP + x] = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, mapX + x, mapZ + z);
        }
        mapDirty = true;
        mapValid = true;
    }

    private static void uploadHeights() {
        if (heightTexture < 0) {
            heightTexture = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(heightTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL15.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL15.GL_CLAMP_TO_EDGE);
            mapDirty = true;
        }
        if (!mapDirty) return;
        mapDirty = false;
        GlStateManager._bindTexture(heightTexture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        FloatBuffer data = MemoryUtil.memAllocFloat(HEIGHTS.length);
        try {
            data.put(HEIGHTS).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, MAP, MAP, 0, GL11.GL_RED, GL11.GL_FLOAT, data);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    /** One quad, corners at ±1, drawn once per particle. */
    private static void ensureQuad() {
        if (vao >= 0) return;
        vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
        vbo = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        ByteBuffer corners = MemoryUtil.memAlloc(4 * 3 * Float.BYTES);
        try {
            corners.asFloatBuffer().put(new float[] {-1, -1, 0, 1, -1, 0, -1, 1, 0, 1, 1, 0});
            GlStateManager._glBufferData(GL15.GL_ARRAY_BUFFER, corners, GL15.GL_STATIC_DRAW);
        } finally {
            MemoryUtil.memFree(corners);
        }
        GlStateManager._enableVertexAttribArray(0);
        GlStateManager._vertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 3 * Float.BYTES, 0);
        GlStateManager._glBindVertexArray(0);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        BufferUploader.invalidate();
    }

    /**
     * The height map no longer stands: leaving the world or the dimension. No particles are drawn until it is read
     * again, at the next tick that wants them.
     */
    static void forgetHeights() {
        mapValid = false;
        REFRESH.invalidate();
    }

    /** Frees the GL objects (a new world reuses them otherwise; this is for when the atmosphere is done for good). */
    static void release() {
        if (heightTexture >= 0) TextureUtil.releaseTextureId(heightTexture);
        if (vao >= 0) GlStateManager._glDeleteVertexArrays(vao);
        if (vbo >= 0) GlStateManager._glDeleteBuffers(vbo);
        heightTexture = vao = vbo = -1;
        AirTexture.release();
        MistGround.release();
        mapValid = false;
        REFRESH.invalidate();
    }

    /**
     * Development only: the GPU time of the atmosphere's passes, by timer queries read a few frames late (so the CPU
     * never waits for them). Off unless a scene turns it on.
     */
    public static final class GpuTimer {
        private static final int RING = 4;
        private final int[] queries = new int[RING];
        private final boolean[] pending = new boolean[RING];
        private final List<Long> results = new ArrayList<>();
        private boolean on, supported, checked, running;
        private int next;

        public void start() {
            results.clear();
            on = true;
        }

        public List<Long> stop() {
            on = false;
            return List.copyOf(results);
        }

        public void begin() {
            if (!on) return;
            if (!checked) {
                checked = true;
                supported = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_timer_query;
                if (supported) for (int i = 0; i < RING; i++) queries[i] = GL15.glGenQueries();
            }
            if (!supported) return;
            collect();
            if (pending[next]) return; // still waiting on this slot: skip measuring this frame
            GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, queries[next]);
            running = true;
        }

        public void end() {
            if (!running) return;
            GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
            pending[next] = true;
            next = (next + 1) % RING;
            running = false;
        }

        private void collect() {
            for (int i = 0; i < RING; i++) {
                if (!pending[i] || GL15.glGetQueryObjecti(queries[i], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) continue;
                results.add(GL33.glGetQueryObjecti64(queries[i], GL15.GL_QUERY_RESULT));
                pending[i] = false;
            }
        }
    }
}
