package dev.apoc.ark.client.voyage;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.client.ArkSights;
import dev.apoc.ark.ship.ArkPlace;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Cloud under the deck while the ark sails, streaming past the way the ground below does, faster ({@link #STREAM}
 * times: they are much nearer). It comes in as the ark is about to set off and thins out as it slows to moor
 * ({@link VoyageClient#clouds}), so moored the sky is as before.
 *
 * <p>How much there is follows the weather on the surface below and the place ({@link CloudCover}): two layers of soft
 * puffs, thicker or thinner corner by corner of the grid, and between them a sheet without gaps that closes over them
 * where it is overcast; all greyer in rain and darker in a storm.
 *
 * <p>Vanilla's clouds, just under the deck, stream past the same way ({@code LevelRendererCloudsMixin}).
 *
 * <p>Each layer is a flat grid round the camera, fading out towards the render distance (beyond it vanilla's fog would
 * turn it into patches of sky over the ground far below), textured with soft cloud made here (tiling noise). It is drawn
 * as translucent entities are, into vanilla's buffers right after the entities (as apoc-fx draws its ghosts, so a shader
 * pack draws it with its entities), and sent at once, before the translucent blocks: the hull hides it, and the stained
 * glass round the deck lies over it. apoc-map's ground far below is composited before the world without a pack, so the
 * clouds lie over it; with a pack it is composited after, only where nothing nearer was drawn, so it shows between the
 * clouds.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class VoyageClouds {
    /** How much faster than the ground below the clouds stream past. */
    static final double STREAM = 3;
    /** Grid cells along each side of a layer. */
    private static final int CELLS = 24;
    private static final int TEXTURE_SIZE = 512;

    /**
     * A cloud layer.
     *
     * @param sheet  whether it is the sheet without gaps that closes over the puffs when it is overcast; else puffs
     * @param depth  blocks below the hull's bottom
     * @param repeat blocks over which its pattern repeats
     * @param alpha  how thick it is at most
     * @param shade  its colour (RGB, 0–1) in clear weather
     * @param driftX the way it drifts by itself, blocks a second, moored or not
     */
    private record Layer(String name, long seed, float coverage, boolean sheet, double depth, double repeat, float alpha, float shade, double driftX,
                         double driftZ) {
        ResourceLocation texture() {
            return ApocArk.id("dynamic/voyage_clouds_" + name);
        }

        /**
         * As vanilla's translucent items in the world: the texture filtered smoothly (up close a texel of cloud is a block
         * or so across, and vanilla's entity types draw it as a hard square), and what is see-through once faded out
         * (at the edges, coming and going) left out, depth and all: vanilla's translucent entities leave out only what
         * the texture alone makes see-through, so a faded edge would still hide what is drawn behind it later.
         */
        RenderType renderType() {
            return RenderType.create(ApocArk.MODID + ":voyage_clouds_" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true,
                    RenderType.CompositeState.builder()
                            .setShaderState(RenderStateShard.RENDERTYPE_ITEM_ENTITY_TRANSLUCENT_CULL_SHADER)
                            .setTextureState(new RenderStateShard.TextureStateShard(texture(), true, false))
                            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                            .setCullState(RenderStateShard.NO_CULL)
                            .setLightmapState(RenderStateShard.LIGHTMAP)
                            .setOverlayState(RenderStateShard.OVERLAY)
                            .createCompositeState(false));
        }
    }

    /** Puffs low, the sheet between, puffs high. */
    private static final List<Layer> LAYERS = List.of(
            new Layer("low", 0x5EA5L, 0.46f, false, 72, 640, 0.75f, 0.9f, -0.3, 0.2),
            new Layer("sheet", 0x5EE7L, 0, true, 50, 512, 0.95f, 0.86f, 0.1, -0.2),
            new Layer("high", 0xC10DL, 0.40f, false, 28, 384, 0.92f, 1f, 0.4, 0.1));

    /** Whether the textures are made, and whether they are wanted (made before the next frame, not while the world draws). */
    private static boolean made, wanted;
    /** Each layer's render type, in {@link #LAYERS}' order. */
    private static final List<RenderType> TYPES = LAYERS.stream().map(Layer::renderType).toList();
    /** This frame's cover at each corner of the grid ({@link CloudCover}), and how thick the puffs and the sheet are there. */
    private static final float[] PUFFS = new float[(CELLS + 1) * (CELLS + 1)], SHEET = new float[(CELLS + 1) * (CELLS + 1)];

    private VoyageClouds() {}

    @SubscribeEvent
    static void afterEntities(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        ArkPlace place = ArkSights.place().orElse(null);
        if (mc.level == null || place == null || !place.dimension().equals(mc.level.dimension())) return;
        double time = VoyageClient.time();
        float strength = VoyageClient.clouds(time);
        if (strength <= 0.002f) return;
        if (!made) {
            wanted = true;
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        Vec3 over = VoyageClient.over(place);
        double reach = Mth.clamp(mc.gameRenderer.getRenderDistance(), 96, 384);
        double rain = VoyageClient.rain(), thunder = VoyageClient.thunder();
        // How much cloud there is at each corner of the grid: by the weather below, and by place on the clouds' own
        // ground (which streams past with them).
        float step = (float) (2 * reach / CELLS);
        for (int i = 0; i <= CELLS; i++) {
            for (int j = 0; j <= CELLS; j++) {
                double x = camera.x - reach + i * step + over.x * STREAM, z = camera.z - reach + j * step + over.z * STREAM;
                double cover = CloudCover.cover(rain, thunder, CloudCover.field(x, z));
                PUFFS[i * (CELLS + 1) + j] = CloudCover.puffs(cover);
                SHEET[i * (CELLS + 1) + j] = CloudCover.sheet(cover);
            }
        }
        float weather = CloudCover.shade(rain, thunder);
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // The farther first, so the nearer lies over it: from the deck the lowest, from under them all the highest.
        Integer[] order = {0, 1, 2};
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> -Math.abs(camera.y - (place.hull().getY() - LAYERS.get(i).depth()))));
        for (int i : order) {
            Layer layer = LAYERS.get(i);
            double y = place.hull().getY() - layer.depth() - camera.y;
            // The pattern over the camera's column: the clouds lie still over the ground, which moves under the hull.
            double u0 = (camera.x + over.x * STREAM + layer.driftX() * time / 20) / layer.repeat();
            double v0 = (camera.z + over.z * STREAM + layer.driftZ() * time / 20) / layer.repeat();
            RenderType type = TYPES.get(i);
            draw(buffers.getBuffer(type), pose, layer, y, reach, u0 - Math.floor(u0), v0 - Math.floor(v0), layer.alpha() * strength,
                    layer.shade() * weather, layer.sheet() ? SHEET : PUFFS);
            // Now, before the translucent blocks: the stained glass round the deck is laid over the clouds, not cut out of them.
            buffers.endBatch(type);
        }
    }

    private static void draw(VertexConsumer out, PoseStack.Pose pose, Layer layer, double y, double reach, double u0, double v0, float alpha, float shade,
                             float[] thickness) {
        Matrix4f matrix = pose.pose();
        int light = LightTexture.pack(0, 15);
        float step = (float) (2 * reach / CELLS);
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                float x0 = (float) -reach + i * step, z0 = (float) -reach + j * step, x1 = x0 + step, z1 = z0 + step;
                vertex(out, matrix, pose, layer, x0, y, z0, reach, u0, v0, alpha * thickness[i * (CELLS + 1) + j], shade, light);
                vertex(out, matrix, pose, layer, x0, y, z1, reach, u0, v0, alpha * thickness[i * (CELLS + 1) + j + 1], shade, light);
                vertex(out, matrix, pose, layer, x1, y, z1, reach, u0, v0, alpha * thickness[(i + 1) * (CELLS + 1) + j + 1], shade, light);
                vertex(out, matrix, pose, layer, x1, y, z0, reach, u0, v0, alpha * thickness[(i + 1) * (CELLS + 1) + j], shade, light);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, PoseStack.Pose pose, Layer layer, float x, double y, float z, double reach, double u0,
                               double v0, float alpha, float shade, int light) {
        double d = Math.sqrt(x * x + z * z) / reach;
        float edge = (float) (1 - smoothstep(0.5, 1.0, d));
        out.addVertex(matrix, x, (float) y, z)
                .setColor(shade, shade, Math.min(1, shade + 0.03f), alpha * edge)
                .setUv((float) (u0 + x / layer.repeat()), (float) (v0 + z / layer.repeat()))
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0, 1, 0);
    }

    private static double smoothstep(double from, double to, double x) {
        double t = Mth.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** How far vanilla's clouds are moved under the camera this frame: zero but aboard. */
    private static double shiftX, shiftZ;

    /** For {@code LevelRendererCloudsMixin}: how far to move the camera vanilla's clouds are drawn round, along x. */
    public static double vanillaShiftX() {
        return shiftX;
    }

    public static double vanillaShiftZ() {
        return shiftZ;
    }

    @SubscribeEvent
    static void beforeFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (wanted && !made) make(mc);
        ArkPlace place = ArkSights.place().orElse(null);
        if (mc.level == null || place == null || !place.dimension().equals(mc.level.dimension())) {
            shiftX = shiftZ = 0;
            return;
        }
        // Where the ark seems to be, so it carries on smoothly from moored to under way and back.
        Vec3 over = VoyageClient.over(place);
        shiftX = over.x * STREAM;
        shiftZ = over.z * STREAM;
    }

    /** Makes the layers' textures: soft white cloud on nothing, tiling. */
    private static void make(Minecraft mc) {
        made = true;
        for (Layer layer : LAYERS) {
            mc.getTextureManager().register(layer.texture(), new DynamicTexture(layer.sheet() ? sheet(layer.seed()) : cloud(layer.seed(), layer.coverage())));
        }
    }

    /** A tiling square of cloud: where the noise is over {@code coverage} it is cloud, thicker and whiter the more over. */
    static NativeImage cloud(long seed, float coverage) {
        float[] noise = noise(TEXTURE_SIZE, seed);
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, TEXTURE_SIZE, TEXTURE_SIZE, false);
        for (int y = 0; y < TEXTURE_SIZE; y++) {
            for (int x = 0; x < TEXTURE_SIZE; x++) {
                // Stretched: averaged octaves of noise bunch up round the middle.
                float n = Mth.clamp((noise[y * TEXTURE_SIZE + x] - 0.5f) * 2.2f + 0.5f, 0, 1);
                float a = (float) smoothstep(coverage, coverage + 0.15, n);
                float shade = 0.78f + 0.22f * (float) smoothstep(coverage, 1, n);
                int grey = Math.round(shade * 255), blue = Math.min(255, grey + 6);
                // NativeImage takes ABGR.
                image.setPixelRGBA(x, y, Math.round(a * 255) << 24 | blue << 16 | grey << 8 | grey);
            }
        }
        return image;
    }

    /** A tiling square of cloud without gaps, thicker in some places than others: the overcast that closes over the puffs. */
    static NativeImage sheet(long seed) {
        float[] noise = noise(TEXTURE_SIZE, seed);
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, TEXTURE_SIZE, TEXTURE_SIZE, false);
        for (int y = 0; y < TEXTURE_SIZE; y++) {
            for (int x = 0; x < TEXTURE_SIZE; x++) {
                float n = Mth.clamp((noise[y * TEXTURE_SIZE + x] - 0.5f) * 2.2f + 0.5f, 0, 1);
                float a = 0.6f + 0.4f * n;
                int grey = Math.round((0.84f + 0.16f * n) * 255), blue = Math.min(255, grey + 6);
                image.setPixelRGBA(x, y, Math.round(a * 255) << 24 | blue << 16 | grey << 8 | grey);
            }
        }
        return image;
    }

    /** Tiling fractal value noise, 0–1, {@code size} by {@code size}. */
    static float[] noise(int size, long seed) {
        RandomSource random = RandomSource.create(seed);
        float[] out = new float[size * size];
        float total = 0;
        float weight = 1;
        for (int cells = 8; cells <= 128; cells *= 2) {
            float[] lattice = new float[cells * cells];
            for (int i = 0; i < lattice.length; i++) lattice[i] = random.nextFloat();
            for (int y = 0; y < size; y++) {
                float fy = (float) y * cells / size;
                int y0 = (int) fy, y1 = (y0 + 1) % cells;
                float ty = fade(fy - y0);
                for (int x = 0; x < size; x++) {
                    float fx = (float) x * cells / size;
                    int x0 = (int) fx, x1 = (x0 + 1) % cells;
                    float tx = fade(fx - x0);
                    float top = Mth.lerp(tx, lattice[y0 * cells + x0], lattice[y0 * cells + x1]);
                    float bottom = Mth.lerp(tx, lattice[y1 * cells + x0], lattice[y1 * cells + x1]);
                    out[y * size + x] += weight * Mth.lerp(ty, top, bottom);
                }
            }
            total += weight;
            weight *= 0.5f;
        }
        for (int i = 0; i < out.length; i++) out[i] /= total;
        return out;
    }

    private static float fade(float t) {
        return t * t * (3 - 2 * t);
    }
}
