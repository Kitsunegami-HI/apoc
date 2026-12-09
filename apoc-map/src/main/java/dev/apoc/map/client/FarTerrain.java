package dev.apoc.map.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.map.ApocMap;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.compat.distanthorizons.DhCompat;
import dev.apoc.map.compat.iris.IrisCompat;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Draws part of a terrain summary far away, at its true size and place: the terrain below the ark (M3a), and later what
 * else is seen from afar. Design: the "M3a far view" section of the design doc.
 *
 * <p>It is drawn the way Distant Horizons draws: into a framebuffer of its own, with a projection of its own (the world's
 * field of view, but planes from {@link #NEAR} to well past the view's radius), so vanilla's fog and far plane do not
 * apply and nothing needs scaling. Then it is composited onto the picture, over what is already there, only where it drew
 * and nothing nearer did. Its colour moves towards the pixel underneath (the sky or fog vanilla or a pack drew) with
 * distance, and it is see-through at the edge of what was surveyed.
 *
 * <p>When it is composited:
 * <ul>
 *     <li><b>no shader pack</b> (vanilla, Sodium, Iris with shaders off): early, right after the sky, as Distant Horizons
 *     does: nothing of the world is drawn yet, and it never writes the world's depth, so the hull, entities, glass, water,
 *     clouds and the hand all cover it as they are drawn after it;</li>
 *     <li><b>no shader pack, Distant Horizons drawing</b>: in DH's after-render event instead, the moment DH has copied
 *     its terrain in, compared per pixel with DH's depth (nearer wins);</li>
 *     <li><b>a shader pack</b>: late, after the pack's final image ({@code GameRendererMixin}), only where a copy of the
 *     world's depth is still sky (and compared with DH's depth when DH drew): a pack redraws sky pixels, so anything put
 *     there earlier is lost.</li>
 * </ul>
 * Whether a pack is on is asked of Iris's public API; without Iris none is (on NeoForge 1.21.1 only Iris runs shader
 * packs). Neither Iris's nor Sodium's nor DH's internal classes are touched.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
public final class FarTerrain {
    /** The near plane of the far view's projection, in blocks. */
    static final float NEAR = 4;
    /** Shows timing in the log (and GPU timer queries) only in the development scenes. */
    private static final boolean MEASURE = System.getProperty("apoc.map.scenes") != null;

    /** Where tiles come from: by default the client's cache ({@link FarView#of}). */
    /**
     * Where tiles come from. {@link FarTerrain#show} keeps the baked meshes while the source stays {@code equals} to the
     * one shown before, so a source that stands for the same tiles should compare equal ({@link Summary} does).
     */
    @FunctionalInterface
    public interface TileSource {
        @Nullable
        TerrainTile tile(ShardPos pos, int lod);
    }

    /** A dimension's summary from the client's cache, asking the server for what it does not have; equal by dimension. */
    public record Summary(ResourceKey<Level> dimension) implements TileSource {
        @Override
        @Nullable
        public TerrainTile tile(ShardPos pos, int lod) {
            return TerrainClient.tile(dimension, pos, lod);
        }
    }

    /**
     * What to draw and where.
     *
     * @param tiles   the summary to draw
     * @param shownIn the dimension it is drawn in; in any other it is not drawn
     * @param minX    the area of the summary, in its blocks (corners included)
     * @param offset  added to a summary position to place it in this world
     * @param radius  blocks from the camera beyond which nothing is drawn; the view fades into the sky towards it
     */
    public record FarView(TileSource tiles, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ, Vec3 offset,
                          double radius) {
        public static final double DEFAULT_RADIUS = 2048;

        /** A view of a dimension's summary from the client's cache, asking the server for what it does not have. */
        public static FarView of(ResourceKey<Level> summary, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ, Vec3 offset) {
            return new FarView(new Summary(summary), shownIn, minX, minZ, maxX, maxZ, offset, DEFAULT_RADIUS);
        }

        /**
         * The same view placed elsewhere (the ark moving over the ground): the meshes are kept, they are in the summary's
         * own coordinates and only the matrix moves.
         */
        public FarView offset(Vec3 offset) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, radius);
        }

        /** The same view over another area of the summary, placed by the same offset. */
        public FarView area(int minX, int minZ, int maxX, int maxZ) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, radius);
        }

        public FarView radius(double radius) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, radius);
        }
    }

    /** How the last frame's far view was composited. */
    public enum Timing { NONE, EARLY, EARLY_IN_DH, LATE }

    private enum Pending { NONE, EARLY_IN_DH, LATE }

    @Nullable
    private static FarView view;
    private static final FarMeshes MESHES = new FarMeshes();
    private static final Logger LOG = LogUtils.getLogger();
    @Nullable
    private static TextureTarget far;
    /** Late compositing: a copy of the world's depth, depth only. */
    private static final DepthCopy WORLD_DEPTH = new DepthCopy();
    /** Frames in a row a late composite was asked for but the hook after the level never ran ({@code GameRendererMixin}). */
    private static int lateMissed;
    /** The hook after the level is not there (another mod changed that call): no far view while a shader pack is on. */
    private static boolean lateUnavailable;
    private static long frame, dhFrame = Long.MIN_VALUE;
    private static Pending pending = Pending.NONE;
    private static final Matrix4f PROJECTION = new Matrix4f(), MODEL_VIEW = new Matrix4f(), FAR_PROJECTION = new Matrix4f(),
            INVERSE = new Matrix4f(), DH_PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static final float[] SKY_TINT = {1, 1, 1};
    private static float partialTick;
    private static final GpuTimer GPU = new GpuTimer();
    // The last frame, for measuring.
    private static Timing lastTiming = Timing.NONE;
    private static long lastNanos;

    private FarTerrain() {}

    public static void show(@Nullable FarView newView) {
        if (newView == null) {
            view = null;
            release();
            return;
        }
        // Same tiles (by equals: FarView.of gives equal sources for the same summary): keep the baked meshes.
        if (view == null || !newView.tiles().equals(view.tiles())) RenderSystem.recordRenderCall(MESHES::clear);
        view = newView;
    }

    /**
     * Frees the meshes and the framebuffers once nothing is shown (on the render thread, unless something was shown again
     * in between): they are made again, to fit the screen, when a view is next shown.
     */
    private static void release() {
        RenderSystem.recordRenderCall(() -> {
            if (view != null) return;
            MESHES.clear();
            if (far != null) {
                far.destroyBuffers();
                far = null;
            }
            WORLD_DEPTH.close();
        });
    }

    @Nullable
    public static FarView shown() {
        return view;
    }

    /** Shards and quads drawn last frame, for measuring. */
    public static int lastShards() {
        return MESHES.lastShards;
    }

    public static int lastQuads() {
        return MESHES.lastQuads;
    }

    /** GPU memory the baked meshes take, in bytes. */
    public static long meshBytes() {
        return MESHES.bytes();
    }

    /** Render-thread time the last frame's far view took (drawing and compositing), in microseconds. */
    public static long lastMicros() {
        return lastNanos / 1000;
    }

    /** GPU time of a recent frame's far view, in microseconds; -1 when not measured (only in the development scenes). */
    public static long lastGpuMicros() {
        return GPU.lastNanos() < 0 ? -1 : GPU.lastNanos() / 1000;
    }

    public static Timing lastTiming() {
        return lastTiming;
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        show(null);
    }

    /** A new player object: a change of dimension or a respawn. Whoever showed the view shows it again if it still applies. */
    @SubscribeEvent
    static void clone(ClientPlayerNetworkEvent.Clone event) {
        show(null);
    }

    /** Before the frame: targets made to fit the screen before the world draws, never during it. */
    @SubscribeEvent
    static void framePre(RenderFrameEvent.Pre event) {
        frame++;
        if (pending != Pending.NONE) lastTiming = Timing.NONE;
        if (pending == Pending.LATE && ++lateMissed >= 3 && !lateUnavailable) {
            lateUnavailable = true;
            LOG.warn("apoc-map: the hook after the level never ran (another mod changed GameRenderer.render); no far view while a shader pack is on");
        }
        pending = Pending.NONE;
        if (view == null) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        far = fit(far, main.width, main.height);
        main.bindWrite(true);
    }

    /** Right after the sky: note the frame's camera, then composite now, later in DH's event, or after the pack. */
    @SubscribeEvent
    static void afterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        FarView v = view;
        Minecraft mc = Minecraft.getInstance();
        if (v == null || far == null || mc.level == null || !mc.level.dimension().equals(v.shownIn())) return;
        PROJECTION.set(event.getProjectionMatrix());
        MODEL_VIEW.set(event.getModelViewMatrix());
        camera = event.getCamera().getPosition();
        partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Vanilla works the fog colour out before the sky, shader pack or not: the far view takes its hue from it.
        float[] fog = RenderSystem.getShaderFogColor();
        SKY_TINT[0] = fog[0];
        SKY_TINT[1] = fog[1];
        SKY_TINT[2] = fog[2];
        if (shaderPackInUse()) {
            if (!lateUnavailable) pending = Pending.LATE;
        } else if (FarSetup.distantHorizons() && dhFrame == frame - 1) {
            pending = Pending.EARLY_IN_DH;
        } else {
            drawAndComposite(Timing.EARLY, false, false);
        }
    }

    /** Distant Horizons has drawn this frame and copied its terrain into the picture (called from its event). */
    public static void afterDistantHorizons() {
        dhFrame = frame;
        if (pending != Pending.EARLY_IN_DH) return;
        pending = Pending.NONE;
        drawAndComposite(Timing.EARLY_IN_DH, false, true);
    }

    /** The level is drawn (with a pack, its final image too): called from {@code GameRendererMixin}. */
    public static void afterLevel() {
        if (pending != Pending.LATE) return;
        pending = Pending.NONE;
        lateMissed = 0;
        drawAndComposite(Timing.LATE, true, FarSetup.distantHorizons() && dhFrame == frame);
    }

    /** On NeoForge 1.21.1 only Iris runs shader packs: without it, none is on. */
    private static boolean shaderPackInUse() {
        return FarSetup.IRIS && IrisCompat.shaderPackInUse();
    }

    /**
     * Draws the view into its own framebuffer and composites it onto vanilla's main one, leaving that bound with its
     * viewport and the usual state, as the world expects.
     */
    private static void drawAndComposite(Timing timing, boolean useWorld, boolean useDh) {
        FarView v = view;
        Minecraft mc = Minecraft.getInstance();
        TextureTarget target = far;
        ClientLevel level = mc.level;
        if (v == null || target == null || level == null || FarSetup.terrain == null || FarSetup.composite == null) return;
        RenderTarget main = mc.getMainRenderTarget();
        if (target.width != main.width || target.height != main.height) return;
        long start = System.nanoTime();
        if (MEASURE) GPU.begin();
        // A depth format the copy cannot match means no copy, and then no late composite at all (logged by DepthCopy).
        if (useWorld && !WORLD_DEPTH.copyFrom(main)) {
            if (MEASURE) GPU.end();
            return;
        }

        // The terrain, into the far view's own framebuffer. The masks first: a clear obeys them, and the sky leaves the
        // depth mask off.
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        target.bindWrite(true);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.clearDepth(1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        FarProjection.withDepthRange(PROJECTION, NEAR, (float) (v.radius() * 1.5), FAR_PROJECTION);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        ShaderInstance terrain = FarSetup.terrain;
        float sunAngle = level.getTimeOfDay(partialTick) * Mth.TWO_PI;
        terrain.safeGetUniform("SunDir").set(-Mth.sin(sunAngle), Mth.cos(sunAngle), 0f);
        terrain.safeGetUniform("SkyLight").set(level.getSkyDarken(partialTick));
        // Half white, half the fog's hue, scaled back to the brightness of white so only the hue changes.
        float r = 0.5f + 0.5f * SKY_TINT[0], g = 0.5f + 0.5f * SKY_TINT[1], b = 0.5f + 0.5f * SKY_TINT[2];
        float k = 3f / Math.max(r + g + b, 1e-3f);
        terrain.safeGetUniform("SkyTint").set(r * k, g * k, b * k);
        MESHES.draw(v, camera, MODEL_VIEW, FAR_PROJECTION, terrain, frame);

        // Onto the picture: vanilla's main target every time. Without a pack the world draws into it, DH leaves it bound
        // after its copy, and after the level it holds the final image. No reading back of GL state: on a threaded driver
        // that waits for the GPU.
        main.bindWrite(true);
        ShaderInstance sh = FarSetup.composite;
        // With a pack, the pack wrote DH's depth with Iris's projection, in ordinary OpenGL depth; else DH did, its own way.
        // When that projection is not known (DH has not said its planes yet, or an Iris this was not tested with builds it),
        // DH wins wherever it drew: better the far view missing a little than drawn over DH's nearer terrain.
        int dhDepth = useDh ? DhCompat.depthTexture() : 0;
        boolean byPack = timing == Timing.LATE;
        boolean dh = dhDepth != 0;
        boolean known = dh && (byPack ? FarSetup.IRIS_TESTED && DhCompat.shaderPackProjection(PROJECTION, DH_PROJECTION)
                : DhCompat.projection(DH_PROJECTION));
        sh.safeGetUniform("InvFarProj").set(FAR_PROJECTION.invert(INVERSE));
        sh.safeGetUniform("InvDhProj").set(known ? DH_PROJECTION.invert(INVERSE) : INVERSE.identity());
        sh.safeGetUniform("FogStart").set((float) (v.radius() * 0.2));
        sh.safeGetUniform("FogEnd").set((float) v.radius());
        sh.safeGetUniform("UseWorld").set(useWorld ? 1 : 0);
        sh.safeGetUniform("UseDh").set(dh ? 1 : 0);
        sh.safeGetUniform("DhReverseZ").set(dh && !byPack && DhCompat.reverseZ() ? 1 : 0);
        sh.safeGetUniform("DhZeroToOne").set(dh && !byPack && DhCompat.zeroToOne() ? 1 : 0);
        sh.safeGetUniform("DhNearer").set(dh && !known ? 1 : 0);
        sh.apply();
        // The blending after the program: whatever applying a program may set (vanilla's does not, but a mod may hook it),
        // the composite blends over the picture by its alpha.
        RenderSystem.enableBlend();
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        int active = GlStateManager._getActiveTexture();
        bindSampler(sh, 0, "FarColor", target.getColorTextureId());
        bindSampler(sh, 1, "FarDepth", target.getDepthTextureId());
        bindSampler(sh, 2, "WorldDepth", useWorld ? WORLD_DEPTH.texture() : target.getDepthTextureId());
        bindSampler(sh, 3, "DhDepth", dh ? dhDepth : target.getDepthTextureId());
        GlStateManager._activeTexture(active);
        BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bb.addVertex(0f, 0f, 0f);
        bb.addVertex(1f, 0f, 0f);
        bb.addVertex(1f, 1f, 0f);
        bb.addVertex(0f, 1f, 0f);
        BufferUploader.draw(bb.buildOrThrow());
        sh.clear();
        for (int i = 0; i < SAMPLERS; i++) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + FIRST_UNIT + i);
            GlStateManager._bindTexture(0);
        }
        GlStateManager._activeTexture(active);

        // As the world expects it.
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        if (MEASURE) GPU.end();
        lastNanos = System.nanoTime() - start;
        lastTiming = timing;
    }

    /**
     * The composite's textures go on units {@link #FIRST_UNIT} and up, bound here by hand, not through
     * {@link ShaderInstance#setSampler}: that would bind them on units 0 to 3 and unbind those afterwards, taking away the
     * block atlas and light map the world has bound there and still draws with (Iris without a pack showed blocks black).
     */
    private static final int FIRST_UNIT = 4, SAMPLERS = 4;
    private static final String[] SAMPLER_NAMES = {"FarColor", "FarDepth", "WorldDepth", "DhDepth"};
    @Nullable
    private static ShaderInstance samplersOf;
    private static final int[] SAMPLER_LOCATIONS = new int[SAMPLERS];

    private static void bindSampler(ShaderInstance sh, int slot, String name, int texture) {
        if (samplersOf != sh) {
            for (int i = 0; i < SAMPLERS; i++) SAMPLER_LOCATIONS[i] = Uniform.glGetUniformLocation(sh.getId(), SAMPLER_NAMES[i]);
            samplersOf = sh;
        }
        Uniform.uploadInteger(SAMPLER_LOCATIONS[slot], FIRST_UNIT + slot);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0 + FIRST_UNIT + slot);
        GlStateManager._bindTexture(texture);
    }

    /** A colour and depth target of the given size. */
    private static TextureTarget fit(@Nullable TextureTarget t, int width, int height) {
        if (t == null) return new TextureTarget(width, height, true, Minecraft.ON_OSX);
        if (t.width != width || t.height != height) t.resize(width, height, Minecraft.ON_OSX);
        return t;
    }
}
