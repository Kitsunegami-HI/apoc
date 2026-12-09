package dev.apoc.map.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.map.ApocMap;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/**
 * Draws part of a terrain summary into the world as a low-poly mesh: the first step towards the distant views of M3a
 * (the terrain below the ark, the bridge's 3D map). Experimental in 0.x: one {@link FarView} at a time, and the way it
 * is drawn will change.
 *
 * <p>It goes through vanilla's own path, as apoc-fx's rules ask: an entity render type ({@code entity_solid} with a white
 * texture, colours per vertex, normals for light), set up the way vanilla sets up entities, so vanilla, Sodium and Iris
 * shader packs light, fog and shade it as they would an entity. It touches no Iris or Sodium class.
 *
 * <p>A view can be drawn smaller about the camera ({@link FarView#scale()} below 1): a mesh scaled about the eye projects
 * to the same picture but lies nearer, inside the fog and the far clipping plane. Positions are worked out from the
 * camera every frame, so moving keeps the parallax right. Nearer also means it would hide whatever really lies between
 * the scaled and the true distance, so where it goes in the frame is the view's {@link Layer}.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
public final class FarTerrain {
    /** A white texture: the colour is all in the vertices. */
    private static final ResourceLocation WHITE = ApocMap.id("far_white");

    /** Where tiles come from: by default the client's cache ({@link FarView#of}). */
    @FunctionalInterface
    public interface TileSource {
        @Nullable
        TerrainTile tile(ShardPos pos, int lod);
    }

    /** Where in the frame the mesh goes. */
    public enum Layer {
        /**
         * Right after the sky, before anything else, and its depth cleared again afterwards: everything the world draws
         * covers it, as a backdrop. For a mesh scaled about the eye, which must not hide what is really nearer than it.
         * Checked right in vanilla, Sodium, Iris without shaders and Complementary; <b>Photon draws sky over it</b> (it
         * takes pixels with no depth for sky), so it vanishes there.
         */
        BACKDROP,
        /**
         * After the entities, with its depth kept: it hides and is hidden by the world like any other geometry. Right in
         * all five environments at true size; scaled about the eye, it hides whatever really lies between its drawn and
         * its true distance.
         */
        IN_WORLD
    }

    /**
     * What to draw and where.
     *
     * @param tiles   the summary to draw
     * @param shownIn the dimension it is drawn in; in any other it is not drawn
     * @param minX    the area of the summary, in its blocks (corners included)
     * @param offset  added to a summary position to place it in this world
     * @param scale   1 draws it at its size; below 1 draws it that much smaller about the camera, so it looks the same
     *                but lies nearer
     * @param lod     the level of detail (0 finest)
     * @param layer   where in the frame it goes
     */
    public record FarView(TileSource tiles, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ, Vec3 offset,
                          double scale, int lod, Layer layer) {
        /** A view of a dimension's summary from the client's cache, asking the server for what it does not have. */
        public static FarView of(ResourceKey<Level> summary, ResourceKey<Level> shownIn, int minX, int minZ, int maxX, int maxZ,
                                 Vec3 offset, double scale, int lod, Layer layer) {
            return new FarView((pos, l) -> TerrainClient.tile(summary, pos, l), shownIn, minX, minZ, maxX, maxZ, offset, scale, lod, layer);
        }

        /** The same view over another area of the summary, placed by the same offset. */
        public FarView area(int minX, int minZ, int maxX, int maxZ) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, scale, lod, layer);
        }

        public FarView with(double scale, int lod, Layer layer) {
            return new FarView(tiles, shownIn, minX, minZ, maxX, maxZ, offset, scale, lod, layer);
        }
    }

    @Nullable
    private static FarView view;
    @Nullable
    private static FarMesh mesh;
    private static boolean whiteMade;
    @Nullable
    private static MultiBufferSource.BufferSource buffers;
    private static long lastNanos;

    private FarTerrain() {}

    public static void show(@Nullable FarView newView) {
        view = newView;
        mesh = null;
    }

    @Nullable
    public static FarView shown() {
        return view;
    }

    /** Quads drawn last frame, for measuring. */
    public static int lastQuads() {
        return mesh == null ? 0 : mesh.quads;
    }

    /** Main-thread time the last frame's mesh took to send and draw, in microseconds, for measuring. */
    public static long lastMicros() {
        return lastNanos / 1000;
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

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        FarView v = view;
        if (v == null) return;
        Layer layer = event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY ? Layer.BACKDROP
                : event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES ? Layer.IN_WORLD : null;
        if (layer != v.layer()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().equals(v.shownIn())) return;
        if (mesh == null || !mesh.current(v.tiles(), v.minX(), v.minZ(), v.maxX(), v.maxZ(), v.lod())) {
            mesh = FarMesh.build(v.tiles(), v.minX(), v.minZ(), v.maxX(), v.maxZ(), v.lod());
        }
        if (mesh.quads == 0) return;
        if (!whiteMade) {
            NativeImage white = new NativeImage(1, 1, false);
            white.setPixelRGBA(0, 0, 0xFFFFFFFF);
            mc.getTextureManager().register(WHITE, new DynamicTexture(white));
            whiteMade = true;
        }
        long start = System.nanoTime();
        if (layer == Layer.BACKDROP) drawBackdrop(event, mc, v, mesh);
        else draw(mc, event.getPoseStack(), event.getCamera(), v, mesh);
        lastNanos = System.nanoTime() - start;
    }

    /**
     * Right after the sky: set up as vanilla sets up the world's entities a moment later (the camera's rotation on the
     * model-view stack, the level's lights, terrain fog), drawn, and then the depth cleared, so the world covers it.
     */
    private static void drawBackdrop(RenderLevelStageEvent event, Minecraft mc, FarView v, FarMesh m) {
        Camera camera = event.getCamera();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean foggy = mc.level.effects().isFoggyAt(Mth.floor(camera.getPosition().x), Mth.floor(camera.getPosition().y))
                || mc.gui.getBossOverlay().shouldCreateWorldFog();
        FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_TERRAIN, Math.max(mc.gameRenderer.getRenderDistance(), 32f), foggy, partialTick);
        Lighting.setupLevel();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        draw(mc, new PoseStack(), camera, v, m);
        modelView.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /**
     * Sends and draws the mesh at once, through its own buffer: the game's shared entity buffers may hold a batch back
     * for later (Iris batches entities, even with shaders off), which would move a backdrop after the depth clear.
     */
    private static void draw(Minecraft mc, PoseStack poseStack, Camera camera, FarView v, FarMesh m) {
        if (buffers == null) buffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 20));
        RenderType type = RenderType.entitySolid(WHITE);
        emit(buffers.getBuffer(type), poseStack.last(), camera.getPosition(), v, m);
        buffers.endBatch(type);
    }

    /** Every whole quad, as camera-relative positions, scaled about the camera. */
    private static void emit(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, FarView v, FarMesh m) {
        double s = v.scale();
        double ox = v.offset().x - camera.x, oy = v.offset().y - camera.y, oz = v.offset().z - camera.z;
        int light = LightTexture.pack(0, 15);
        float[] normal = new float[3];
        for (int z = 0; z + 1 < m.rows; z++) {
            for (int x = 0; x + 1 < m.columns; x++) {
                if (!m.whole(x, z)) continue;
                // Counter-clockwise seen from above: north-west, south-west, south-east, north-east.
                vertex(out, pose, m, x, z, ox, oy, oz, s, light, normal);
                vertex(out, pose, m, x, z + 1, ox, oy, oz, s, light, normal);
                vertex(out, pose, m, x + 1, z + 1, ox, oy, oz, s, light, normal);
                vertex(out, pose, m, x + 1, z, ox, oy, oz, s, light, normal);
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, FarMesh m, int x, int z,
                               double ox, double oy, double oz, double s, int light, float[] normal) {
        float px = (float) ((m.blockX(x) + ox) * s), py = (float) ((m.height(x, z) + oy) * s), pz = (float) ((m.blockZ(z) + oz) * s);
        m.normal(x, z, normal);
        int c = m.colour(x, z);
        out.addVertex(pose, px, py, pz)
                .setColor(c >> 16 & 0xFF, c >> 8 & 0xFF, c & 0xFF, 0xFF)
                .setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, normal[0], normal[1], normal[2]);
    }
}
