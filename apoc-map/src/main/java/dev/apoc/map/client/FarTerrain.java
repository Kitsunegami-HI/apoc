package dev.apoc.map.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.map.ApocMap;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws part of a terrain summary into the world as a low-poly mesh: the first step towards the distant views of M3a
 * (the terrain below the ark, the bridge's 3D map). Experimental in 0.x: what it shows is one {@link FarView} at a time.
 *
 * <p>It goes through vanilla's own path, as apoc-fx's rules ask: an entity render type ({@code entity_solid} with a white
 * texture, colours per vertex, normals for light) drawn after the entities, so vanilla, Sodium and Iris shader packs
 * each light, fog and shade it as they would an entity. It touches no Iris or Sodium class.
 *
 * <p>A view can be drawn smaller about the camera ({@link FarView#scale()} below 1): a mesh scaled about the eye projects
 * to the same picture, but lies nearer, inside the far clipping plane and the fog. Positions are worked out from the
 * camera every frame, so moving keeps the parallax right.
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

    /**
     * What to draw and where.
     *
     * @param tiles  the summary to draw
     * @param minX   the area of the summary, in its blocks (corners included)
     * @param offset added to a summary position to place it in this world
     * @param scale  1 draws it at its size; below 1 draws it that much smaller about the camera, so it looks the same
     *               but lies nearer
     * @param lod    the level of detail (0 finest)
     */
    public record FarView(TileSource tiles, int minX, int minZ, int maxX, int maxZ, Vec3 offset, double scale, int lod) {
        /** A view of a dimension's summary from the client's cache, asking the server for what it does not have. */
        public static FarView of(ResourceKey<Level> dimension, int minX, int minZ, int maxX, int maxZ, Vec3 offset, double scale, int lod) {
            return new FarView((pos, l) -> TerrainClient.tile(dimension, pos, l), minX, minZ, maxX, maxZ, offset, scale, lod);
        }
    }

    @Nullable
    private static FarView view;
    @Nullable
    private static Mesh mesh;
    private static boolean whiteMade;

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

    private static long lastNanos;

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        show(null);
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || view == null) return;
        FarView v = view;
        if (mesh == null || !mesh.current(v)) mesh = Mesh.build(v);
        if (mesh.quads == 0) return;
        if (!whiteMade) {
            NativeImage white = new NativeImage(1, 1, false);
            white.setPixelRGBA(0, 0, 0xFFFFFFFF);
            Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(white));
            whiteMade = true;
        }
        long start = System.nanoTime();
        Camera camera = event.getCamera();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        RenderType type = RenderType.entitySolid(WHITE);
        mesh.emit(buffers.getBuffer(type), event.getPoseStack().last(), camera.getPosition(), v);
        buffers.endBatch(type);
        lastNanos = System.nanoTime() - start;
    }

    /** The view's samples, gathered once and kept until a tile's version changes. */
    private static final class Mesh {
        final int columns, rows, step;
        final float[] heights;
        final int[] colours;
        final long[] versions;
        final ShardPos from, to;
        int quads;

        private Mesh(int columns, int rows, int step, ShardPos from, ShardPos to) {
            this.columns = columns;
            this.rows = rows;
            this.step = step;
            this.from = from;
            this.to = to;
            heights = new float[columns * rows];
            Arrays.fill(heights, Float.NaN);
            colours = new int[columns * rows];
            versions = new long[(to.x() - from.x() + 1) * (to.z() - from.z() + 1)];
        }

        static Mesh build(FarView v) {
            int step = TerrainTile.step(v.lod());
            int x0 = Math.floorDiv(v.minX(), step), z0 = Math.floorDiv(v.minZ(), step);
            int columns = Math.floorDiv(v.maxX(), step) - x0 + 1, rows = Math.floorDiv(v.maxZ(), step) - z0 + 1;
            ShardPos from = ShardPos.ofBlock(v.minX(), v.minZ()), to = ShardPos.ofBlock(v.maxX(), v.maxZ());
            Mesh m = new Mesh(Math.max(columns, 1), Math.max(rows, 1), step, from, to);
            int i = 0;
            for (int sz = from.z(); sz <= to.z(); sz++) {
                for (int sx = from.x(); sx <= to.x(); sx++, i++) {
                    TerrainTile tile = v.tiles().tile(new ShardPos(sx, sz), v.lod());
                    m.versions[i] = tile == null ? Long.MIN_VALUE : tile.version();
                    if (tile == null) continue;
                    ShardPos pos = tile.pos();
                    for (int tz = 0; tz < tile.side(); tz++) {
                        for (int tx = 0; tx < tile.side(); tx++) {
                            int gx = (pos.minBlockX() + tx * step) / step - x0, gz = (pos.minBlockZ() + tz * step) / step - z0;
                            if (gx < 0 || gz < 0 || gx >= m.columns || gz >= m.rows || !tile.known(tx, tz)) continue;
                            int o = gz * m.columns + gx;
                            m.heights[o] = tile.height(tx, tz);
                            m.colours[o] = colour(tile.colour(tx, tz), tile.depth(tx, tz));
                        }
                    }
                }
            }
            m.count();
            return m;
        }

        /** Whether the tiles are still the ones this mesh was made from. */
        boolean current(FarView v) {
            if (!ShardPos.ofBlock(v.minX(), v.minZ()).equals(from) || !ShardPos.ofBlock(v.maxX(), v.maxZ()).equals(to)) return false;
            int i = 0;
            for (int sz = from.z(); sz <= to.z(); sz++) {
                for (int sx = from.x(); sx <= to.x(); sx++, i++) {
                    TerrainTile tile = v.tiles().tile(new ShardPos(sx, sz), v.lod());
                    if ((tile == null ? Long.MIN_VALUE : tile.version()) != versions[i]) return false;
                }
            }
            return true;
        }

        private void count() {
            quads = 0;
            for (int z = 0; z + 1 < rows; z++) for (int x = 0; x + 1 < columns; x++) if (whole(x, z)) quads++;
        }

        private boolean whole(int x, int z) {
            int o = z * columns + x;
            return !Float.isNaN(heights[o]) && !Float.isNaN(heights[o + 1]) && !Float.isNaN(heights[o + columns]) && !Float.isNaN(heights[o + columns + 1]);
        }

        private float h(int x, int z) {
            x = Math.max(0, Math.min(columns - 1, x));
            z = Math.max(0, Math.min(rows - 1, z));
            float value = heights[z * columns + x];
            return value;
        }

        /** Every whole quad, as camera-relative positions, scaled about the camera. */
        void emit(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, FarView v) {
            double s = v.scale();
            double ox = v.offset().x - camera.x, oy = v.offset().y - camera.y, oz = v.offset().z - camera.z;
            int x0 = Math.floorDiv(v.minX(), step), z0 = Math.floorDiv(v.minZ(), step);
            int light = LightTexture.pack(0, 15);
            for (int z = 0; z + 1 < rows; z++) {
                for (int x = 0; x + 1 < columns; x++) {
                    if (!whole(x, z)) continue;
                    // Counter-clockwise seen from above: north-west, south-west, south-east, north-east.
                    vertex(out, pose, x, z, x0, z0, ox, oy, oz, s, light);
                    vertex(out, pose, x, z + 1, x0, z0, ox, oy, oz, s, light);
                    vertex(out, pose, x + 1, z + 1, x0, z0, ox, oy, oz, s, light);
                    vertex(out, pose, x + 1, z, x0, z0, ox, oy, oz, s, light);
                }
            }
        }

        private void vertex(VertexConsumer out, PoseStack.Pose pose, int x, int z, int x0, int z0,
                            double ox, double oy, double oz, double s, int light) {
            int o = z * columns + x;
            // A sample stands for the middle of its square of columns.
            double wx = (x0 + x) * (double) step + step / 2.0, wz = (z0 + z) * (double) step + step / 2.0;
            float px = (float) ((wx + ox) * s), py = (float) ((heights[o] + oy) * s), pz = (float) ((wz + oz) * s);
            float dx = (h(x + 1, z) - h(x - 1, z)) / (2f * step), dz = (h(x, z + 1) - h(x, z - 1)) / (2f * step);
            float length = (float) Math.sqrt(dx * dx + 1 + dz * dz);
            int c = colours[o];
            out.addVertex(pose, px, py, pz)
                    .setColor(c >> 16 & 0xFF, c >> 8 & 0xFF, c & 0xFF, 0xFF)
                    .setUv(0.5f, 0.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, -dx / length, 1 / length, -dz / length);
        }

        /** The map colour, water darker with depth; no hill shading: the light on the normals does that here. */
        private static int colour(int id, int depth) {
            int rgb = id == MapColor.NONE.id ? 0x101014 : MapColor.byId(id).col;
            if (depth <= 0) return rgb;
            float f = MapShading.water(depth);
            return Math.round((rgb >> 16 & 0xFF) * f) << 16 | Math.round((rgb >> 8 & 0xFF) * f) << 8 | Math.round((rgb & 0xFF) * f);
        }
    }
}
