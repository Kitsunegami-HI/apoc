package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.fx.client.beam.LightBeams;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only: the beam scenes of {@link FxScenes}. Beams of light in front of the player, who looks south: one
 * across the view, one that shines past the player's side, one far off.
 */
final class BeamScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int WARM = 0xFFF2D6;
    static final int WAIT = 30;
    /** The measured scene: without, then eight beams; the window at 1920x1080 meanwhile. */
    static final int TIMED_FROM = 20, TIMED_WITH = 80, TIMED_END = 200;
    private static final int BEAMS = 8;

    private static final List<LightBeam> SHOWN = new ArrayList<>();
    private static boolean registered;
    private static final List<Long> without = new ArrayList<>(), with = new ArrayList<>();
    private static long lastFrame;
    private static int savedWidth, savedHeight, frameCap;
    private static boolean vsync;

    private BeamScenes() {}

    static void clear() {
        SHOWN.clear();
    }

    private static void show(Vec3 from, Vec3 to, float endRadius) {
        if (!registered) LightBeams.register((partialTick, beams) -> SHOWN.forEach(beams));
        registered = true;
        SHOWN.add(new LightBeam(from, to, 0.3f, endRadius, WARM, 1));
    }

    private static void home(long time) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            server.overworld().setDayTime(time);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.teleportTo(server.overworld(), FxScenes.EYE_BLOCK.getX() + 0.5, FxScenes.EYE_BLOCK.getY(), FxScenes.EYE_BLOCK.getZ() + 0.5, 0, 0);
            }
        });
    }

    private static void three() {
        show(new Vec3(16, -51, 26), new Vec3(-12, -60, 17), 2.5f);
        show(new Vec3(-9, -54, 34), new Vec3(-4.5, -59.5, 4), 2.6f);
        show(new Vec3(30, -48, 90), new Vec3(2, -60, 78), 3);
    }

    static void night() {
        home(18000);
        three();
    }

    static void day() {
        home(6000);
        three();
    }

    static void storm() {
        home(18000);
        three();
        FxClient.atmosphere(AtmosphereScenes.STORM, ApocFx.id("gametest/ash_storm"), 1, 20, 0, AtmosphereOptions.NONE);
    }

    /** The player stands in it, and looks into the lamp. */
    static void inside() {
        home(18000);
        show(new Vec3(1.5, -55, 28), new Vec3(0, -59.5, -8), 3);
    }

    static void timedStart() {
        Minecraft mc = Minecraft.getInstance();
        home(18000);
        savedWidth = mc.getWindow().getWidth();
        savedHeight = mc.getWindow().getHeight();
        mc.getWindow().setWindowed(1920, 1080);
        vsync = mc.options.enableVsync().get();
        frameCap = mc.options.framerateLimit().get();
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        without.clear();
        with.clear();
        lastFrame = 0;
    }

    static void timedTick(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (t == TIMED_WITH) {
            for (int i = 0; i < BEAMS; i++) show(new Vec3(-21 + 6 * i, -50, 30), new Vec3(-14 + 4 * i, -60, 8), 2.6f);
            LightBeams.timer().start();
        }
        if (t == TIMED_END) {
            LOG.info("apoc-fx beams timed at {}x{}: without {}; with {} beams {}; GPU time of the beams {}", mc.getMainRenderTarget().width,
                    mc.getMainRenderTarget().height, FrameTimer.stats(without), LightBeams.shown(), FrameTimer.stats(with),
                    FrameTimer.stats(LightBeams.timer().stop()));
            mc.options.enableVsync().set(vsync);
            mc.options.framerateLimit().set(frameCap);
            mc.getWindow().setWindowed(savedWidth, savedHeight);
            home(6000);
        }
    }

    static void timedFrame(int t) {
        long now = System.nanoTime();
        if (lastFrame != 0) {
            if (t >= TIMED_FROM && t < TIMED_WITH) without.add(now - lastFrame);
            else if (t > TIMED_WITH && t < TIMED_END) with.add(now - lastFrame);
        }
        lastFrame = now;
    }
}
