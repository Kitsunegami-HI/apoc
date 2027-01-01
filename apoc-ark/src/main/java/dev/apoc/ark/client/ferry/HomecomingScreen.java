package dev.apoc.ark.client.ferry;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.fx.client.Curtain;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.title.Titles;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * The end of a story ({@link dev.apoc.ark.ferry.Homecoming}): black; who made the game; the ferry flying past and on to the ark,
 * far off over a sea of cloud in the evening; the name of the game over it; black; and the hall. Painted, not filmed: the sky
 * and the cloud by a program of their own, the ark by hand ({@code textures/homecoming/ark.png}: its real hull is a
 * placeholder), and the real ferry in front. So it is the same with any shader pack, time of day and view distance.
 *
 * <p>As a screen it takes the keys and the mouse. Escape goes to its end.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class HomecomingScreen extends Screen {
    private static final ResourceLocation ID = ApocArk.id("homecoming"), ARK = ApocArk.id("textures/homecoming/ark.png");
    private static final ResourceLocation PRESENTS = ApocArk.id("homecoming/presents"), TITLE = ApocArk.id("homecoming/title");
    /** In seconds: black before who made it; the sky comes out of black in so long; from then on the ferry is heard, and the title stands; black again. */
    private static final float BEFORE = 0.9F, DAWNS = 1.8F, FLIES = 0.9F, TITLE_AT = 7.9F, DARKENS = 1.3F;
    /** How long the way home takes the ferry, from beside the camera. */
    private static final float WAY = 10;
    /** The camera of homecoming_sky.fsh: how long its lens is, in heights of the screen. One of its units is {@link #BLOCKS} blocks. */
    private static final float LENS = 1.05F, BLOCKS = 20;
    /** The sky is drawn no higher than this, in pixels, and laid over the screen larger: it has no edges. */
    private static final int SKY_HIGH = 600;
    /** How long it waits for the next dimension, in ticks, before it gives up. */
    private static final int PATIENCE = 600;

    private static @Nullable ShaderInstance sky, whole;
    /** Told that it comes, and waiting for the next dimension: the one it was told in, and for how long already. */
    private static @Nullable ClientLevel leaving;
    private static int waited;
    /** Ticks one is in the hall before anything may open there, and that the black takes to go at first. */
    private static final int LOOKS_ROUND = 50, LIGHTENS = 26;
    private static int looking;

    private @Nullable TextureTarget painted;
    private final float presents = Titles.total(PRESENTS) / 20, title = Titles.total(TITLE) / 20;
    private final float skyAt = BEFORE + presents - 0.4F, endAt = skyAt + TITLE_AT + title - 0.3F;
    private long began = -1;
    private int heard;
    private final List<SoundInstance> sounds = new ArrayList<>();

    private HomecomingScreen() {
        super(Component.empty());
    }

    // ---- when

    public static void play(boolean now) {
        Curtain.lower(ID);
        looking = 0;
        Minecraft mc = Minecraft.getInstance();
        if (now) {
            mc.setScreen(new HomecomingScreen());
            return;
        }
        leaving = mc.level;
        waited = 0;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (looking > 0 && --looking == 0) Curtain.raise(ID);
        if (leaving == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level != leaving && !(mc.screen instanceof ReceivingLevelScreen)) {
            leaving = null;
            FxClient.clearScreen();
            mc.setScreen(new HomecomingScreen());
        } else if (++waited > PATIENCE) {
            forget();
        }
    }

    /** Black from the moment it is known to come, over the loading too; and out of black into the hall. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void wait(RenderGuiEvent.Post event) {
        veil(event.getGuiGraphics());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void wait(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof HomecomingScreen)) veil(event.getGuiGraphics());
    }

    private static void veil(GuiGraphics g) {
        float left = looking - Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false) - (LOOKS_ROUND - LIGHTENS);
        if (leaving != null) black(g, 1);
        else if (looking > 0 && left > 0) black(g, smooth(left / LIGHTENS));
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }

    private static void forget() {
        leaving = null;
        looking = 0;
        Curtain.raise(ID);
    }

    @EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    static final class Shaders {
        private Shaders() {}

        @SubscribeEvent
        static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocArk.id("homecoming_sky"), DefaultVertexFormat.POSITION), s -> sky = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocArk.id("homecoming"), DefaultVertexFormat.POSITION), s -> whole = s);
        }
    }

    @Override
    protected void init() {
        // The cursor would be the only thing of ours on the picture.
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
        minecraft.getMusicManager().stopPlaying();
    }

    @Override
    public void removed() {
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        if (painted != null) painted.destroyBuffers();
        painted = null;
        looking = LOOKS_ROUND;
        // Left before its end, it is silent at once; else the last chord goes on into the hall.
        if (age() < endAt) sounds.forEach(minecraft.getSoundManager()::stop);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Seconds since it began; nothing of it goes by the game's ticks, which may stutter as the hall loads behind it. */
    private float age() {
        long now = System.nanoTime();
        if (began < 0) began = now;
        return (now - began) / 1e9F;
    }

    @Override
    public void tick() {
        float age = age();
        hear(1, age, BEFORE, PRESENTS);
        hear(2, age, skyAt + FLIES - 1.25F, ID.withPath("homecoming/flyby"));
        hear(3, age, skyAt + TITLE_AT - 0.2F, TITLE);
        if (age > endAt + DARKENS) onClose();
    }

    private void hear(int which, float age, float at, ResourceLocation sound) {
        if (heard >= which || age < at) return;
        heard = which;
        sounds.add(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(sound.withPath(p -> p.replace('/', '.'))), 1, 1));
        minecraft.getSoundManager().play(sounds.getLast());
    }

    // ---- what

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float age = age(), s = age - skyAt;
        float shows = smooth(s / DAWNS) * (1 - smooth((age - endAt) / DARKENS));
        if (shows <= 0 || sky == null || whole == null) {
            black(g, 1);
        } else {
            g.flush();
            paint(s, shows);
            fly(s, shows);
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        Titles.draw(g, PRESENTS, (age - BEFORE) * 20);
        Titles.draw(g, TITLE, (s - TITLE_AT) * 20);
        g.pose().popPose();
    }

    private static void black(GuiGraphics g, float much) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 9400);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(255 * much) << 24);
        g.pose().popPose();
    }

    /** How far to the right the camera looks, and how high it has the horizon over the middle: it rises slowly to the sky, for the title. */
    private static float pan(float s) {
        return 0.05F * (1 - smooth(s / 9));
    }

    private static float horizon(float s) {
        return Mth.lerp(smooth((s - 1.5F) / 7), 0.02F, -0.245F);
    }

    private void paint(float s, float shows) {
        var main = minecraft.getMainRenderTarget();
        int high = Math.min(SKY_HIGH, main.height), wide = Math.max(1, Math.round(high * main.width / (float) main.height));
        if (painted == null || painted.width != wide || painted.height != high) {
            if (painted != null) painted.destroyBuffers();
            painted = new TextureTarget(wide, high, false, Minecraft.ON_OSX);
            painted.setFilterMode(GL11.GL_LINEAR);
        }
        float aspect = main.width / (float) main.height;
        sky.safeGetUniform("Look").set(s + 20, aspect, pan(s), horizon(s));
        quad(sky, painted);
        whole.setSampler("SkySampler", painted.getColorTextureId());
        whole.setSampler("ArkSampler", minecraft.getTextureManager().getTexture(ARK).getId());
        whole.safeGetUniform("Look").set(s + 20, aspect, pan(s), horizon(s));
        // It comes nearer while one looks.
        whole.safeGetUniform("Ark").set(0.64F + 0.011F * s, 0.072F, shows, 0F);
        quad(whole, main);
        main.bindWrite(true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private static void quad(ShaderInstance shader, com.mojang.blaze3d.pipeline.RenderTarget into) {
        into.bindWrite(true);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, true);
        shader.apply();
        BufferBuilder buffer = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        buffer.addVertex(0, 0, 0);
        buffer.addVertex(1, 0, 0);
        buffer.addVertex(1, 1, 0);
        buffer.addVertex(0, 1, 0);
        BufferUploader.draw(buffer.buildOrThrow());
        shader.clear();
        GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
    }

    /** Where the ferry is {@code u} of its way, 0 to 1, from the camera, in its units: to the right, up, ahead. By it on the left, over it, and off to the docks. */
    private static Vec3 way(float u) {
        double ahead = -0.9 + 9.5 * u + 36 * Math.pow(u, 4.5), off = Math.exp(-u * 5.5);
        return new Vec3(-0.045 * ahead - 0.62 * off, 0.019 * ahead + 0.34 * off + 0.10 * Math.sin(Math.min(1, u * 1.6) * Math.PI) * off, ahead);
    }

    private void fly(float s, float shows) {
        float u = (s - FLIES) / WAY;
        FerryRenderer ferry = FerryRenderer.current();
        if (u <= 0 || u >= 1 || ferry == null) return;
        var window = minecraft.getWindow();
        float aspect = window.getWidth() / (float) window.getHeight(), near = 0.02F, pan = pan(s), up = horizon(s);
        Vec3 at = way(u), on = way(Math.min(1, u + 0.004F)).subtract(at), later = way(Math.min(1, u + 0.05F)).subtract(way(Math.min(1, u + 0.04F)));

        RenderSystem.backupProjectionMatrix();
        float k = near / LENS;
        RenderSystem.setProjectionMatrix(new Matrix4f().setFrustum((pan - aspect / 2) * k, (pan + aspect / 2) * k, (-0.5F - up) * k, (0.5F - up) * k, near, 200), VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        // Against the evening: dark, its own lights bright, the air before it thicker and thicker.
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        float[] fog = RenderSystem.getShaderFogColor().clone();
        RenderSystem.setShaderFogStart(4);
        RenderSystem.setShaderFogEnd(95);
        RenderSystem.setShaderFogColor(0.80F * shows, 0.52F * shows, 0.42F * shows);
        float dusk = 0.62F * shows;
        RenderSystem.setShaderColor(dusk, 0.86F * dusk, 1.02F * dusk, 1);
        com.mojang.blaze3d.platform.Lighting.setupLevel();

        PoseStack stack = new PoseStack();
        stack.translate(at.x, at.y, -at.z);
        stack.scale(1 / BLOCKS, 1 / BLOCKS, 1 / BLOCKS);
        // It faces the way it goes, leaning into the turn. Ahead is -z here.
        double yaw = Math.atan2(on.x, on.z), then = Math.atan2(later.x, later.z);
        float pitch = (float) Math.atan2(on.y, Math.hypot(on.x, on.z));
        stack.mulPose(Axis.YP.rotation((float) -yaw));
        stack.mulPose(Axis.XP.rotation(pitch * 0.7F));
        stack.mulPose(Axis.ZP.rotation((float) Mth.clamp((yaw - then) * 2.2, -0.35, 0.35)));
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        double time = s * 20 + 200;
        ferry.draw(stack, buffers, new FerryFlight.Pose(40, 0, 0, 0, 0, 1), 0.55F, time, LightTexture.FULL_BRIGHT);
        buffers.endBatch();

        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
        RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
