package dev.apoc.fx.client.light;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.apoc.fx.FxConfig;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.nio.FloatBuffer;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Screen-space dynamic local lights (point and spot lights) drawn over the finished picture before the atmosphere haze
 * and beams, using the world depth and a compact local solid-voxel mask to prevent light leaking through walls.
 */
public final class LocalLights {
    /** Supplies active local lights each frame on the render thread. */
    @FunctionalInterface
    public interface Source {
        void collect(float partialTick, Consumer<LocalLight> lights);
    }

    static final int MOST = 24;
    private static final int DATA_COLUMNS = 4;

    private record Shown(LocalLight light, float strength, double distance) {}

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Shown> SHOWN = new ArrayList<>();
    private static final VoxelMask VOXEL_MASK = new VoxelMask();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();
    private static final float[] PACKED = new float[MOST * DATA_COLUMNS * 4];
    private static int lightTexture = -1;

    private LocalLights() {}

    /** Registers a persistent client light source collector. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** Collects visible local lights before the frame. Returns whether any will be drawn. */
    public static boolean frame() {
        SHOWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SOURCES.isEmpty()) return false;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (Source source : SOURCES) {
            source.collect(pt, light -> {
                if (!light.sound()) return;
                double distance = light.position().distanceTo(eye);
                float strength = light.seen(distance);
                if (strength > 0f) SHOWN.add(new Shown(light, strength, distance));
            });
        }
        if (SHOWN.size() > MOST) {
            SHOWN.sort(Comparator.comparingDouble(Shown::distance));
            SHOWN.subList(MOST, SHOWN.size()).clear();
        }
        return !SHOWN.isEmpty();
    }

    /** Draws all active local lights onto {@code main} using {@code copy}, {@code depth}, and {@code near}. */
    public static void draw(RenderTarget main, RenderTarget copy, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = LocalLightShaders.lights;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (sh == null || SHOWN.isEmpty() || level == null) return;

        TIMER.begin();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean useShadows = FxConfig.localLightShadows();
        int voxelTex;
        if (useShadows) {
            VOXEL_MASK.update(level, BlockPos.containing(eye), level.getGameTime());
            voxelTex = VOXEL_MASK.upload();
        } else {
            voxelTex = ensureLightTexture();
        }

        int dataTex = uploadLights(eye);
        FxPasses.blit(main, copy, GL11.GL_NEAREST);

        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.setSampler("LightDataSampler", dataTex);
        sh.setSampler("VoxelSampler", voxelTex);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        sh.safeGetUniform("LightCount").set((float) SHOWN.size());
        sh.safeGetUniform("VoxelOrigin").set(
                (float) (VOXEL_MASK.originX() - eye.x),
                (float) (VOXEL_MASK.originY() - eye.y),
                (float) (VOXEL_MASK.originZ() - eye.z));
        sh.safeGetUniform("VoxelSize").set((float) VoxelMask.SIDE, (float) VoxelMask.HEIGHT, (float) VoxelMask.SIDE);
        sh.safeGetUniform("UseVoxelShadow").set(useShadows && VOXEL_MASK.isValid() ? 1f : 0f);
        FxPasses.quad(sh, main);
        TIMER.end();
    }

    /** Clears collected lights and invalidates the cached voxel mask (e.g. on world/dimension switch). */
    public static void reset() {
        SHOWN.clear();
        VOXEL_MASK.invalidate();
    }

    /** For a development scene: GPU timer of the local lights pass. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    /** How many local lights were selected for the last frame. */
    public static int shown() {
        return SHOWN.size();
    }

    private static int ensureLightTexture() {
        if (lightTexture < 0) {
            lightTexture = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(lightTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL15.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL15.GL_CLAMP_TO_EDGE);
        }
        return lightTexture;
    }

    private static int uploadLights(Vec3 eye) {
        int tex = ensureLightTexture();
        int count = Math.min(SHOWN.size(), MOST);
        for (int i = 0; i < count; i++) {
            Shown entry = SHOWN.get(i);
            LocalLight l = entry.light();
            int base = i * DATA_COLUMNS * 4;
            int c = l.color();
            PACKED[base] = (float) (l.position().x - eye.x);
            PACKED[base + 1] = (float) (l.position().y - eye.y);
            PACKED[base + 2] = (float) (l.position().z - eye.z);
            PACKED[base + 3] = l.radius();

            PACKED[base + 4] = (c >> 16 & 255) / 255f;
            PACKED[base + 5] = (c >> 8 & 255) / 255f;
            PACKED[base + 6] = (c & 255) / 255f;
            PACKED[base + 7] = entry.strength();

            PACKED[base + 8] = (float) l.direction().x;
            PACKED[base + 9] = (float) l.direction().y;
            PACKED[base + 10] = (float) l.direction().z;
            PACKED[base + 11] = l.innerCos();

            PACKED[base + 12] = l.outerCos();
            PACKED[base + 13] = Mth.clamp(l.tintDominance(), 0f, 1f);
            PACKED[base + 14] = Mth.clamp(l.scatter(), 0f, 1f);
            PACKED[base + 15] = 0f;
        }

        GlStateManager._bindTexture(tex);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        FloatBuffer buf = MemoryUtil.memAllocFloat(MOST * DATA_COLUMNS * 4);
        try {
            buf.put(PACKED).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, DATA_COLUMNS, MOST, 0, GL11.GL_RGBA, GL11.GL_FLOAT, buf);
        } finally {
            MemoryUtil.memFree(buf);
        }
        return tex;
    }
}
