package dev.apoc.map.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.apoc.map.ApocMap;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainLayer;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.compat.distanthorizons.DhCompat;
import dev.apoc.map.compat.iris.IrisCompat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
import org.slf4j.Logger;

/**
 * Draws what is seen from afar, at its true size and place: a terrain summary (the terrain below the ark, as blocks, out
 * to the horizon: {@link FarMeshes}) and silhouettes (the ark seen from the ground). Design: the "M3a far view" section
 * of the design doc.
 *
 * <p>For a mod showing the ground: {@link #show} a {@link FarView} (or null), and while the place moves (the ark flying)
 * {@link #move} it every tick or frame, with its velocity if known; nothing is made again for a move.
 *
 * <p>It is drawn the way Distant Horizons draws: into a framebuffer of its own, with a projection of its own (the world's
 * field of view, but planes from {@link #NEAR} to well past the view's radius), so vanilla's fog and far plane do not
 * apply and nothing needs scaling. Then it is composited onto the picture, over what is already there, only where it drew
 * and nothing nearer did. Its colour moves towards the pixel underneath (the sky or fog vanilla or a pack drew) with
 * distance. It fades with the sky: fog that closes in on the sky closes in on it, and while blindness or darkness hides
 * the sky it is not drawn.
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

    /**
     * Where tiles come from: by default the client's cache ({@link FarView#of}). {@link FarTerrain#show} keeps the made
     * meshes while the source stays {@code equals} to the one shown before, so a source that stands for the same tiles
     * should compare equal ({@link Summary} does).
     */
    @FunctionalInterface
    public interface TileSource {
        /** The surveyed tile of a shard at a level of detail, or null if there is none (yet). */
        @Nullable
        TerrainTile tile(ShardPos pos, int lod);

        /**
         * The estimated tile of a shard (land worked out from the world generator), drawn where nothing is surveyed; only
         * asked for level 1 and coarser. None by default.
         */
        @Nullable
        default TerrainTile estimate(ShardPos pos, int lod) {
            return null;
        }

        /** Whether a tile of the shard is still on its way (a node waits a little for it before it is drawn without). */
        default boolean waiting(ShardPos pos, int lod, int estimateLod) {
            return false;
        }
    }

    /** A dimension's summary from the client's cache, asking the server for what it does not have; equal by dimension. */
    public record Summary(ResourceKey<Level> dimension) implements TileSource {
        @Override
        @Nullable
        public TerrainTile tile(ShardPos pos, int lod) {
            return TerrainClient.tile(dimension, pos, lod);
        }

        @Override
        @Nullable
        public TerrainTile estimate(ShardPos pos, int lod) {
            return TerrainClient.estimate(dimension, pos, lod);
        }

        @Override
        public boolean waiting(ShardPos pos, int lod, int estimateLod) {
            return waiting(new TerrainClient.Key(dimension, pos, lod, TerrainLayer.SURVEYED))
                    || waiting(new TerrainClient.Key(dimension, pos, estimateLod, TerrainLayer.ESTIMATED));
        }

        private static boolean waiting(TerrainClient.Key key) {
            TerrainClient.Status s = TerrainClient.status(key);
            return s == TerrainClient.Status.WAITING || s == TerrainClient.Status.UNKNOWN;
        }
    }

    /**
     * What to draw and where.
     *
     * @param tiles   the summary to draw
     * @param shownIn the dimension it is drawn in; in any other it is not drawn
     * @param minX    the area of the summary, in its blocks (corners included); {@link #of(ResourceKey, ResourceKey, Vec3)}
     *                draws all of it
     * @param offset  added to a summary position to place it in this world
     * @param radius  blocks from the camera beyond which nothing is drawn; the view fades into the sky towards it
     */
    public record FarView(TileSource tiles, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ, Vec3 offset,
                          double radius) {
        /**
         * Out to where the land meets the sky from the ark's deck: from about 340 blocks up, ground 12 km off lies a degree
         * and a half below the horizon and has faded into the sky by then.
         */
        public static final double DEFAULT_RADIUS = 12_288;
        /** No area: as far as the radius goes, everywhere. */
        static final int UNBOUNDED = 1 << 30;

        /**
         * A view of a dimension's summary from the client's cache, asking the server for what it does not have: surveyed
         * terrain where there is some, estimated terrain beyond, out to {@link #DEFAULT_RADIUS} round the camera.
         *
         * @param offset added to a surface position to place it in {@code shownIn}; move it with {@link FarTerrain#move}
         */
        public static FarView of(ResourceKey<Level> summary, ResourceKey<Level> shownIn, Vec3 offset) {
            return new FarView(new Summary(summary), shownIn, -UNBOUNDED, -UNBOUNDED, UNBOUNDED, UNBOUNDED, offset, DEFAULT_RADIUS);
        }

        /** As {@link #of(ResourceKey, ResourceKey, Vec3)}, only within an area of the summary (blocks, corners included). */
        public static FarView of(ResourceKey<Level> summary, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ, Vec3 offset) {
            return new FarView(new Summary(summary), shownIn, minX, minZ, maxX, maxZ, offset, DEFAULT_RADIUS);
        }

        /** The same view placed elsewhere: shown, it keeps everything made for it. */
        public FarView withOffset(Vec3 offset) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, radius);
        }
    }

    /**
     * A silhouette ({@link dev.apoc.map.Silhouette}, by id) drawn far away: the ark's hull seen from the ground.
     *
     * @param id      what the server stores it under
     * @param shownIn the dimension it is drawn in
     * @param origin  where its source box's north-west bottom corner goes in this world
     * @param radius  blocks from the camera beyond which it is not drawn; it fades into the sky towards it
     */
    public record SilhouetteView(ResourceLocation id, ResourceKey<Level> shownIn, Vec3 origin, double radius) {
        public static final double DEFAULT_RADIUS = 4096;

        public static SilhouetteView of(ResourceLocation id, ResourceKey<Level> shownIn, Vec3 origin) {
            return new SilhouetteView(id, shownIn, origin, DEFAULT_RADIUS);
        }
    }

    /** How the last frame's far view was composited. */
    public enum Timing { NONE, EARLY, EARLY_IN_DH, LATE }

    private enum Pending { NONE, EARLY_IN_DH, LATE }

    @Nullable
    private static FarView view;
    /** The view's offset's rate of change, from {@link #move}; null when not moving. */
    @Nullable
    private static Vec3 velocity;
    /** How fast the offset has been moving, measured when {@link #move} is given no velocity: for making ready ahead. */
    private static Vec3 drift = Vec3.ZERO;
    private static long movedAt;
    private static final FarMeshes MESHES = new FarMeshes();
    /** The tiles {@link #MESHES} were made from; null once they are freed. */
    @Nullable
    private static TileSource madeFrom;
    /** Silhouettes shown, by id (drawn in their own dimension only). */
    private static final Map<ResourceLocation, SilhouetteView> SILHOUETTES = new LinkedHashMap<>();
    private static final FarSilhouettes SILHOUETTE_MESHES = new FarSilhouettes();
    private static final List<SilhouetteView> SILHOUETTES_HERE = new ArrayList<>();
    /**
     * Silhouettes are drawn about this many pixels high whatever the screen's size, and blurred when composited: a haze,
     * not a model, and the same haze on every screen.
     */
    static final int SILHOUETTE_HEIGHT = 270;
    /** The blur, in texels of the silhouettes' target. */
    static final float SILHOUETTE_BLUR = 2f;
    /**
     * How much of the air lies over a silhouette. Without a shader pack it is vanilla's sky colour, laid over it: what is
     * behind (the sun) stays hidden. A pack's sky is another colour, which only the picture knows: there the silhouette
     * lets that much of the picture through instead.
     */
    static final float SILHOUETTE_HAZE = 0.5f;
    private static final Logger LOG = LogUtils.getLogger();
    @Nullable
    private static TextureTarget far, silhouettes;
    /** Late compositing: a copy of the world's depth, depth only. */
    private static final DepthCopy WORLD_DEPTH = new DepthCopy();
    /** Frames in a row a late composite was asked for but the hook after the level never ran ({@code GameRendererMixin}). */
    private static int lateMissed;
    /** The hook after the level is not there (another mod changed that call): no far view while a shader pack is on. */
    private static boolean lateUnavailable;
    private static long frame, dhFrame = Long.MIN_VALUE;
    private static Pending pending = Pending.NONE;
    private static final Matrix4f PROJECTION = new Matrix4f(), MODEL_VIEW = new Matrix4f(), FAR_PROJECTION = new Matrix4f(),
            TERRAIN_PROJECTION = new Matrix4f(), INVERSE = new Matrix4f(), DH_PROJECTION = new Matrix4f();
    /** Where the ground starts fading into what is behind it (the sky, the fog), as a share of the radius. */
    static final double FADE_START = 0.25;
    /** How much each cell's brightness varies, either way: enough to tell blocks apart on a flat field. */
    static final float JITTER = 0.05f;
    private static Vec3 camera = Vec3.ZERO;
    private static final float[] SKY_TINT = {1, 1, 1};
    /** How much of the sky this frame's fog leaves, 0-1 ({@link #throughFog}). */
    private static float visibility = 1;
    private static float partialTick;
    private static final GpuTimer GPU = new GpuTimer();
    // The last frame, for measuring.
    private static Timing lastTiming = Timing.NONE;
    private static long lastNanos;

    private FarTerrain() {}

    /**
     * Shows the terrain of a view (replacing the one shown), or nothing ({@code null}). Showing a view of the same tiles
     * again (a moved one, say) keeps everything made for it: cheap enough for every frame, though {@link #move} says
     * more. So does showing them again within the frame they were taken away in (by a change of dimension, say): what
     * was made is freed only at the end of a frame that ends with nothing shown. Main thread.
     */
    public static void show(@Nullable FarView newView) {
        if (newView == null) {
            view = null;
            velocity = null;
            drift = Vec3.ZERO;
            releaseIfIdle();
            return;
        }
        // Same tiles (by equals: FarView.of gives equal sources for the same summary): keep the meshes made.
        if (!newView.tiles().equals(madeFrom)) {
            RenderSystem.recordRenderCall(MESHES::clear);
            madeFrom = newView.tiles();
        }
        if (view == null || !newView.tiles().equals(view.tiles())) {
            velocity = null;
            drift = Vec3.ZERO;
        }
        view = newView;
        movedAt = System.nanoTime();
    }

    /**
     * Moves the terrain shown to a new offset ({@link FarView#offset}): the ark flying. Cheap: nothing is made again, the
     * ground only slides; call it every tick or every frame. Without a velocity the view stays where it is put between
     * calls; nothing is shown, nothing happens. Main thread.
     */
    public static void move(Vec3 offset) {
        move(offset, null);
    }

    /**
     * As {@link #move(Vec3)}, with how fast the offset is changing, in blocks per second (the offset's own rate: the
     * ground slides that way): between calls the view keeps sliding along it for up to {@link #COAST_SECONDS}, so calling
     * once a tick still moves it smoothly every frame; and the ground it is heading for is made ready a few seconds
     * ahead.
     */
    public static void move(Vec3 offset, @Nullable Vec3 velocity) {
        if (view == null) return;
        long now = System.nanoTime();
        double seconds = (now - movedAt) / 1e9;
        // Without a velocity, how fast the offset has been moving between calls: only to know what to make ready ahead.
        if (velocity == null && seconds > 0 && seconds < 1) {
            Vec3 measured = offset.subtract(view.offset()).scale(1 / seconds);
            drift = drift.scale(0.8).add(measured.scale(0.2));
        } else if (velocity != null) {
            drift = velocity;
        }
        view = view.withOffset(offset);
        FarTerrain.velocity = velocity;
        movedAt = now;
    }

    /** How long a view keeps sliding along its velocity after the last {@link #move}. */
    public static final double COAST_SECONDS = 0.25;

    /** Shows a silhouette (replacing one with the same id): the server is asked for it if the client does not have it. */
    public static void showSilhouette(SilhouetteView silhouette) {
        SILHOUETTES.put(silhouette.id(), silhouette);
    }

    public static void hideSilhouette(ResourceLocation id) {
        if (SILHOUETTES.remove(id) != null) releaseIfIdle();
    }

    public static Collection<SilhouetteView> shownSilhouettes() {
        return Collections.unmodifiableCollection(SILHOUETTES.values());
    }

    /** Whether anything (terrain or a silhouette) is shown, in any dimension. */
    public static boolean anythingShown() {
        return view != null || !SILHOUETTES.isEmpty();
    }

    /**
     * Frees what is no longer needed, on the render thread (checked again there, in case something was shown in between):
     * the terrain's meshes and target once no terrain is shown, the silhouettes' once no silhouette is. Made again, to fit
     * the screen, when next shown.
     */
    private static void releaseIfIdle() {
        RenderSystem.recordRenderCall(() -> {
            if (SILHOUETTES.isEmpty()) {
                SILHOUETTE_MESHES.clear();
                if (silhouettes != null) {
                    silhouettes.destroyBuffers();
                    silhouettes = null;
                }
            }
            if (view == null) {
                MESHES.clear();
                madeFrom = null;
                if (far != null) {
                    far.destroyBuffers();
                    far = null;
                }
            }
            if (!anythingShown()) WORLD_DEPTH.close();
        });
    }

    private static void hideAll() {
        view = null;
        SILHOUETTES.clear();
        releaseIfIdle();
    }

    @Nullable
    public static FarView shown() {
        return view;
    }

    /** Nodes (squares of ground at their level of detail) and quads drawn last frame, for measuring. */
    public static int lastShards() {
        return MESHES.lastNodes;
    }

    public static int lastQuads() {
        return MESHES.lastQuads;
    }

    /** Nodes waiting to be made or being made: none once the terrain shown has settled. For measuring. */
    public static int pendingNodes() {
        return MESHES.pending();
    }

    /** Nodes made and uploaded so far, and uploaded last frame. For measuring. */
    public static long madeNodes() {
        return MESHES.uploadedNodes;
    }

    public static int lastUploads() {
        return MESHES.lastUploads;
    }

    /** Silhouette quads drawn last frame, for measuring. */
    public static int lastSilhouetteQuads() {
        return SILHOUETTE_MESHES.lastQuads;
    }

    private static boolean markEstimated;

    /**
     * Tints the estimated ground reddish, to see where the survey ends and how the two join (development and tests; off
     * by default).
     */
    public static void markEstimated(boolean mark) {
        markEstimated = mark;
    }

    /** For the scenes: points below the deck and round it (within 300 blocks) with no ground drawn last frame, of 17. */
    public static int uncoveredBelow() {
        return view == null ? 0 : MESHES.uncovered(300);
    }

    /** The meshes held per level of detail, for the scenes' log. */
    public static String meshStats() {
        return MESHES.stats();
    }

    /** GPU memory the terrain's meshes take, in bytes. */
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
        hideAll();
    }

    /**
     * A new player object: a change of dimension or a respawn. Whoever showed the view or a silhouette shows it again if
     * it still applies.
     */
    @SubscribeEvent
    static void clone(ClientPlayerNetworkEvent.Clone event) {
        hideAll();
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
        if (!anythingShown()) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (view != null) far = fit(far, main.width, main.height);
        if (!SILHOUETTES.isEmpty()) {
            int scale = silhouetteScale(main), w = Math.max(1, main.width / scale), h = Math.max(1, main.height / scale);
            boolean made = silhouettes == null || silhouettes.width != w || silhouettes.height != h;
            silhouettes = fit(silhouettes, w, h);
            if (made) silhouettes.setFilterMode(GL11.GL_LINEAR);
        }
        main.bindWrite(true);
    }

    /** Screen pixels per pixel of the silhouettes' target. */
    static int silhouetteScale(RenderTarget main) {
        return Math.max(1, Math.round(main.height / (float) SILHOUETTE_HEIGHT));
    }

    /** Right after the sky: note the frame's camera, then composite now, later in DH's event, or after the pack. */
    @SubscribeEvent
    static void afterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        Minecraft mc = Minecraft.getInstance();
        // The stage comes whether or not vanilla drew a sky. Where an effect hides it, it hides what is in it too.
        if (mc.level == null || !shownIn(mc.level.dimension()) || effectHidesSky(event.getCamera().getEntity())) return;
        // Right after the sky the fog is the sky's: it ends at the render distance, or nearer (in water or lava, a boss's
        // fog, a surge's).
        visibility = throughFog(RenderSystem.getShaderFogEnd(), mc.gameRenderer.getRenderDistance());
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

    /** As vanilla's sky decides it ({@code LevelRenderer#doesMobEffectBlockSky}). */
    private static boolean effectHidesSky(Entity eyes) {
        return eyes instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS));
    }

    /** How much of the far view shows through a sky fog that ends at {@code fogEnd}: all of it at the render distance. */
    static float throughFog(float fogEnd, float renderDistance) {
        return Mth.clamp(fogEnd / renderDistance, 0, 1);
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

    /** The view's offset this frame: where {@link #move} put it, slid along its velocity since (for a while). */
    private static Vec3 offsetNow(FarView v) {
        if (velocity == null) return v.offset();
        double seconds = Math.min(COAST_SECONDS, (System.nanoTime() - movedAt) / 1e9);
        return v.offset().add(velocity.scale(seconds));
    }

    /** The view's radius, no more than the player's setting allows. */
    private static double radius(FarView v) {
        return Math.min(v.radius(), MapClientConfig.farRadius());
    }

    /** Whether terrain or a silhouette is shown in this dimension. */
    private static boolean shownIn(ResourceKey<Level> dimension) {
        if (view != null && view.shownIn().equals(dimension)) return true;
        for (SilhouetteView s : SILHOUETTES.values()) if (s.shownIn().equals(dimension)) return true;
        return false;
    }

    /** Whether a shader pack draws the world now. On NeoForge 1.21.1 only Iris runs them: without it, none is on. */
    public static boolean shaderPackInUse() {
        return FarSetup.IRIS && IrisCompat.shaderPackInUse();
    }

    /**
     * Draws what is shown in this dimension (the terrain view, the silhouettes) into their own framebuffers and composites
     * each onto vanilla's main one, leaving that bound with its viewport and the usual state, as the world expects. Both
     * share the frame's projection, the copy of the world's depth (late) and DH's depth.
     */
    private static void drawAndComposite(Timing timing, boolean useWorld, boolean useDh) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || FarSetup.terrain == null || FarSetup.blocks == null || FarSetup.composite == null) return;
        RenderTarget main = mc.getMainRenderTarget();
        FarView v = view;
        if (v != null && (!v.shownIn().equals(level.dimension()) || far == null || far.width != main.width || far.height != main.height)) v = null;
        SILHOUETTES_HERE.clear();
        int scale = silhouetteScale(main);
        if (silhouettes != null && silhouettes.width == Math.max(1, main.width / scale) && silhouettes.height == Math.max(1, main.height / scale)) {
            for (SilhouetteView sv : SILHOUETTES.values()) if (sv.shownIn().equals(level.dimension())) SILHOUETTES_HERE.add(sv);
        }
        if (SILHOUETTES_HERE.isEmpty()) SILHOUETTE_MESHES.lastQuads = 0;
        if (v == null && SILHOUETTES_HERE.isEmpty()) return;
        long start = System.nanoTime();
        if (MEASURE) GPU.begin();
        // A depth format the copy cannot match means no copy, and then no late composite at all (logged by DepthCopy).
        if (useWorld && !WORLD_DEPTH.copyFrom(main)) {
            if (MEASURE) GPU.end();
            return;
        }
        double radius = v == null ? 0 : radius(v), silhouetteRadius = 0;
        for (SilhouetteView sv : SILHOUETTES_HERE) silhouetteRadius = Math.max(silhouetteRadius, sv.radius());
        FarProjection.withDepthRange(PROJECTION, NEAR, (float) Math.max(silhouetteRadius * 1.5, 2 * NEAR), FAR_PROJECTION);
        // The ground's own near plane: half way to the nearest of it drawn last frame, for depth precision far out.
        float terrainNear = MESHES.nearest == Double.MAX_VALUE ? NEAR : (float) Mth.clamp(MESHES.nearest * 0.5, NEAR, 256);
        FarProjection.withDepthRange(PROJECTION, terrainNear, (float) Math.max(radius * 1.5, 2 * terrainNear), TERRAIN_PROJECTION);
        ShaderInstance terrain = FarSetup.terrain, blocks = FarSetup.blocks;
        float sunAngle = level.getTimeOfDay(partialTick) * Mth.TWO_PI;
        terrain.safeGetUniform("SunDir").set(-Mth.sin(sunAngle), Mth.cos(sunAngle), 0f);
        float skyLight = level.getSkyDarken(partialTick);
        terrain.safeGetUniform("SkyLight").set(skyLight);
        blocks.safeGetUniform("SkyLight").set(skyLight);
        // Half white, half the fog's hue, scaled back to the brightness of white so only the hue changes.
        float r = 0.5f + 0.5f * SKY_TINT[0], g = 0.5f + 0.5f * SKY_TINT[1], b = 0.5f + 0.5f * SKY_TINT[2];
        float k = 3f / Math.max(r + g + b, 1e-3f);
        terrain.safeGetUniform("SkyTint").set(r * k, g * k, b * k);
        blocks.safeGetUniform("SkyTint").set(r * k, g * k, b * k);
        blocks.safeGetUniform("Jitter").set(JITTER);
        blocks.safeGetUniform("MarkEstimated").set(markEstimated ? 1 : 0);

        // DH's depth. With a pack, the pack wrote it with Iris's projection, in ordinary OpenGL depth; else DH did, its own
        // way. When that projection is not known (DH has not said its planes yet, or an Iris this was not tested with
        // builds it), DH wins wherever it drew: better the far view missing a little than drawn over DH's nearer terrain.
        int dhDepth = useDh ? DhCompat.depthTexture() : 0;
        boolean byPack = timing == Timing.LATE;
        DhState dh = new DhState(dhDepth, byPack,
                dhDepth != 0 && (byPack ? FarSetup.IRIS_TESTED && DhCompat.shaderPackProjection(PROJECTION, DH_PROJECTION) : DhCompat.projection(DH_PROJECTION)),
                dhDepth != 0 && !byPack && DhCompat.reverseZ(), dhDepth != 0 && !byPack && DhCompat.zeroToOne());

        if (v != null) {
            begin(far);
            Vec3 offset = offsetNow(v), ahead = null;
            // The eye moves over the summary the opposite way to the offset.
            Vec3 slide = velocity != null ? velocity : drift;
            if (slide.lengthSqr() > 0.25) ahead = camera.subtract(offset).subtract(slide.scale(FarMeshes.AHEAD_SECONDS));
            MESHES.draw(v, radius, camera, offset, ahead, MODEL_VIEW, TERRAIN_PROJECTION, blocks, frame);
            composite(main, far, TERRAIN_PROJECTION, 0, visibility, radius * FADE_START, radius, useWorld, dh);
        }
        if (!SILHOUETTES_HERE.isEmpty()) {
            begin(silhouettes);
            Vec3 sky = level.getSkyColor(camera, partialTick);
            terrain.safeGetUniform("Haze").set((float) sky.x, (float) sky.y, (float) sky.z, byPack ? 0 : SILHOUETTE_HAZE);
            // Nothing to lay over until the client has been sent it. Haze from the camera on: it is always far off.
            if (SILHOUETTE_MESHES.draw(SILHOUETTES_HERE, camera, MODEL_VIEW, FAR_PROJECTION, terrain)) {
                composite(main, silhouettes, FAR_PROJECTION, SILHOUETTE_BLUR, byPack ? visibility * (1 - SILHOUETTE_HAZE) : visibility, 0, silhouetteRadius, useWorld, dh);
            } else {
                main.bindWrite(true);
            }
        }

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

    private record DhState(int depth, boolean byPack, boolean known, boolean reverseZ, boolean zeroToOne) {}

    /** Clears a target and binds it for drawing meshes into. The masks first: a clear obeys them, the sky leaves depth off. */
    private static void begin(TextureTarget target) {
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        target.bindWrite(true);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.clearDepth(1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
    }

    /**
     * Lays one of the far view's targets over the picture: vanilla's main target every time (without a pack the world
     * draws into it, DH leaves it bound after its copy, and after the level it holds the final image). No reading back of
     * GL state: on a threaded driver that waits for the GPU.
     *
     * @param blur    texels of {@code source} to blur over (0: none)
     * @param opacity how much of it shows over the picture, at most
     */
    private static void composite(RenderTarget main, TextureTarget source, Matrix4f projection, float blur, float opacity, double fogStart, double fogEnd,
                                  boolean useWorld, DhState dh) {
        main.bindWrite(true);
        ShaderInstance sh = FarSetup.composite;
        boolean useDh = dh.depth() != 0;
        sh.safeGetUniform("InvFarProj").set(projection.invert(INVERSE));
        sh.safeGetUniform("InvDhProj").set(dh.known() ? DH_PROJECTION.invert(INVERSE) : INVERSE.identity());
        sh.safeGetUniform("FogStart").set((float) fogStart);
        sh.safeGetUniform("FogEnd").set((float) fogEnd);
        sh.safeGetUniform("Blur").set(blur);
        sh.safeGetUniform("Opacity").set(opacity);
        sh.safeGetUniform("SourceTexel").set(1f / source.width, 1f / source.height);
        sh.safeGetUniform("UseWorld").set(useWorld ? 1 : 0);
        sh.safeGetUniform("UseDh").set(useDh ? 1 : 0);
        sh.safeGetUniform("DhReverseZ").set(dh.reverseZ() ? 1 : 0);
        sh.safeGetUniform("DhZeroToOne").set(dh.zeroToOne() ? 1 : 0);
        sh.safeGetUniform("DhNearer").set(useDh && !dh.known() ? 1 : 0);
        // The ground's blocks meet edge to edge; a pixel now and then falls between two faces. Not for the blurred haze.
        sh.safeGetUniform("FillCracks").set(blur > 0 ? 0 : 1);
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
        bindSampler(sh, 0, "FarColor", source.getColorTextureId());
        bindSampler(sh, 1, "FarDepth", source.getDepthTextureId());
        bindSampler(sh, 2, "WorldDepth", useWorld ? WORLD_DEPTH.texture() : source.getDepthTextureId());
        bindSampler(sh, 3, "DhDepth", useDh ? dh.depth() : source.getDepthTextureId());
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
