package dev.apoc.fx.client.warp;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

/**
 * The feeling that something near is wrong: the edges of the view close in and go dark, colour fades, and the picture is
 * drawn towards where it is, in slow beats. A client feature {@link #register registers} what knows how close the player
 * is to such a thing; the worst of them all is what is felt. It comes and goes within half a second however suddenly they
 * change. Vanilla's "distortion effects" at 0 leaves the picture where it is, "hide lightning flashes" takes the beat off.
 */
public final class Pressure {
    /** What is felt now: 0–1, and where from. */
    public record Felt(float amount, @Nullable Vec3 from) {
        public static final Felt NONE = new Felt(0, null);
    }

    @FunctionalInterface
    public interface Source {
        Felt felt();
    }

    private static final float PER_TICK = 0.1f;
    /** One beat: well under what flashing is. */
    private static final double BEAT_SECONDS = 1.8;

    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();
    static @Nullable ShaderInstance shader;
    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static float before, now;
    private static @Nullable Vec3 from;

    private Pressure() {}

    public static void register(Source source) {
        SOURCES.add(source);
    }

    /** For development scenes. */
    public static void unregister(Source source) {
        SOURCES.remove(source);
    }

    /** At once, not within half a second; for development scenes. */
    public static void jump() {
        Felt worst = worst();
        before = now = worst.amount();
        from = worst.from();
    }

    static Felt worst() {
        Felt worst = Felt.NONE;
        for (Source source : SOURCES) {
            Felt felt = source.felt();
            if (felt.amount() > worst.amount()) worst = felt;
        }
        return worst.amount() > 1 ? new Felt(1, worst.from()) : worst;
    }

    private static float amount() {
        return Mth.lerp(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), before, now);
    }

    /** Whether this frame needs the picture changed. */
    public static boolean drawn() {
        return Minecraft.getInstance().level != null && amount() > 0.004f;
    }

    public static void draw(RenderTarget main, RenderTarget copy, Matrix4f viewProj) {
        ShaderInstance sh = shader;
        if (sh == null) return;
        Minecraft mc = Minecraft.getInstance();
        float x = 0.5f, y = 0.5f;
        if (from != null) {
            Vec3 rel = from.subtract(mc.gameRenderer.getMainCamera().getPosition());
            Vector4f clip = viewProj.transform(new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1));
            // Behind the player, or far off to a side: the middle of the view.
            float ahead = clip.w <= 0 ? 0 : 1 - Mth.clamp((Math.max(Math.abs(clip.x), Math.abs(clip.y)) / clip.w - 0.5f) / 0.5f, 0, 1);
            if (ahead > 0) {
                x = Mth.lerp(ahead, 0.5f, clip.x / clip.w * 0.5f + 0.5f);
                y = Mth.lerp(ahead, 0.5f, clip.y / clip.w * 0.5f + 0.5f);
            }
        }
        double seconds = System.nanoTime() / 1e9;
        float beat = mc.options.hideLightningFlash().get() ? 0.5f : 0.5f + 0.5f * (float) Math.sin(seconds % BEAT_SECONDS / BEAT_SECONDS * Math.TAU);
        TIMER.begin();
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.safeGetUniform("OutSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("Centre").set(x, y);
        sh.safeGetUniform("Amount").set(amount());
        sh.safeGetUniform("Beat").set(beat);
        sh.safeGetUniform("Draw").set(mc.options.screenEffectScale().get().floatValue());
        FxPasses.quad(sh, main);
        TIMER.end();
    }

    /** For a development scene. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }

    @EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
    static final class Ticks {
        private Ticks() {}

        @SubscribeEvent
        static void tick(ClientTickEvent.Post event) {
            before = now;
            if (Minecraft.getInstance().level == null) {
                before = now = 0;
                return;
            }
            Felt worst = worst();
            now = Mth.approach(now, worst.amount(), PER_TICK);
            if (worst.from() != null) from = worst.from();
        }
    }
}
