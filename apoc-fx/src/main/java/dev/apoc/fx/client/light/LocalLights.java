package dev.apoc.fx.client.light;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Lamps of a colour, and lamps that flicker. Vanilla's light has neither: they shine as any block does, all the time, and
 * here the finished picture is tinted, and darkened, where their light falls ({@link LightField}), before the atmosphere's
 * haze. So no light is ever worked out again for it and no chunk rebuilt, and it is the same with Sodium and under a shader
 * pack. What is behind glass or water is taken to be where that is; there is none of it in what vanilla's light does not
 * reach.
 *
 * <p>A client feature {@link #register registers} its blocks. With none of them about, nothing is drawn.
 */
public final class LocalLights {
    /** What to make of a block in this state; null for nothing. Always the same of the same state. */
    @FunctionalInterface
    public interface Lamp {
        @Nullable LocalLight of(BlockState state);
    }

    private static final int COLUMNS = 3;
    private static final Map<Block, Lamp> LAMPS = new ConcurrentHashMap<>();
    private static final LightField FIELD = new LightField();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();
    private static @Nullable ByteBuffer data;
    private static int texture = -1;
    private static float held = -1;

    private LocalLights() {}

    public static void register(Block block, Lamp lamp) {
        LAMPS.put(block, lamp);
    }

    static boolean isLamp(BlockState state) {
        return LAMPS.containsKey(state.getBlock());
    }

    static @Nullable LocalLight of(BlockState state) {
        return LAMPS.get(state.getBlock()).of(state);
    }

    /** Before a frame: whether there is anything to draw. */
    public static boolean frame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || LAMPS.isEmpty()) return false;
        FIELD.update(mc.level, mc.gameRenderer.getMainCamera().getPosition());
        return !FIELD.lamps().isEmpty();
    }

    public static void draw(RenderTarget main, RenderTarget copy, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = LocalLightShaders.lights;
        Minecraft mc = Minecraft.getInstance();
        if (sh == null || mc.level == null || FIELD.lamps().isEmpty()) return;
        TIMER.begin();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition(), origin = FIELD.origin().subtract(eye);
        int lamps = lamps(mc.level, eye), field = FIELD.texture();
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.setSampler("LampSampler", lamps);
        sh.setSampler("FieldSampler", field);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        sh.safeGetUniform("LampCount").set((float) FIELD.lamps().size());
        sh.safeGetUniform("FieldOrigin").set((float) origin.x, (float) origin.y, (float) origin.z);
        sh.safeGetUniform("FieldSize").set((float) LightField.SIDE, (float) LightField.HEIGHT, (float) LightField.SIDE);
        FxPasses.quad(sh, main);
        TIMER.end();
    }

    /** The lamps' texture: a row for each, of its colour and tint; its brightness and glow; and where it is, from the eye. */
    private static int lamps(ClientLevel level, Vec3 eye) {
        Minecraft mc = Minecraft.getInstance();
        if (texture < 0) {
            texture = TextureUtil.generateTextureId();
            LightField.plain(texture);
            data = MemoryUtil.memCalloc(LightField.MOST * COLUMNS * 16);
        }
        double seconds = (level.getGameTime() + (double) mc.getTimer().getGameTimeDeltaPartialTick(false)) / 20;
        boolean calm = mc.options.hideLightningFlash().get();
        List<LightField.Lamp> lamps = FIELD.lamps();
        for (int i = 0; i < lamps.size(); i++) {
            LightField.Lamp lamp = lamps.get(i);
            LocalLight light = lamp.light;
            int color = light.color();
            // For now as bright as they are (Flicker.ON): dimmer, they would darken what they light below no lamp at all.
            float bright = !Flicker.ON ? 1 : calm ? light.flicker().calm() : held >= 0 && light.flicker() != Flicker.STEADY ? held : light.flicker().at(lamp.seed, seconds);
            data.position(i * COLUMNS * 16);
            data.putFloat((color >> 16 & 255) / 255f).putFloat((color >> 8 & 255) / 255f).putFloat((color & 255) / 255f).putFloat(light.tint());
            data.putFloat(bright).putFloat(light.glow()).putFloat(light.reach()).putFloat(0);
            data.putFloat((float) (lamp.at.getX() + 0.5 - eye.x)).putFloat((float) (lamp.at.getY() + 0.5 - eye.y)).putFloat((float) (lamp.at.getZ() + 0.5 - eye.z)).putFloat(0);
        }
        data.clear();
        LightField.upload(texture, GL30.GL_RGBA32F, COLUMNS, LightField.MOST, GL11.GL_FLOAT, data);
        return texture;
    }

    /** In another world, or none. */
    public static void reset() {
        FIELD.clear();
    }

    /** For a development scene: how bright all lamps that flicker are, or with -1 as bright as they are; while {@link Flicker#ON}. */
    public static void hold(float brightness) {
        held = brightness;
    }

    /** For a development scene. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    /** For a development scene: how many lamps there are. */
    public static int shown() {
        return FIELD.lamps().size();
    }
}
