package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

/**
 * Development only: the atmosphere scenes of {@link FxScenes}, with the sample profiles in
 * {@code assets/apoc_fx/apoc_fx/atmosphere/gametest/} (not in the jar). The player holds a lantern, to see that the
 * hand is not hazed over. Pillars stand down the street to the south at 64, 96 and 128 blocks as well as the near
 * ones, to show the haze thicken with distance; a shelter to the west, open to the south, is the indoor scene.
 */
final class AtmosphereScenes {
    private static final Logger LOG = LogUtils.getLogger();
    static final ResourceLocation STORM = ApocFx.id("scene_storm"), SURGE = ApocFx.id("scene_surge");
    private static final ResourceLocation ASH = ApocFx.id("gametest/ash_storm"), VIOLET = ApocFx.id("gametest/violet_haze"),
            RAIN = ApocFx.id("gametest/thunder_rain"), COLD = ApocFx.id("gametest/cold_snap");
    /** Inside the shelter, looking out of its open side. */
    private static final BlockPos SHELTER = new BlockPos(-40, -60, -1);
    /** Ticks before a picture: the change of strength (20) and the message on its way. */
    static final int WAIT = 30;
    private static final int RAMP = 20, SETTLE_AT = 26;

    /** The measured scene: without, fading in over {@link #FADE}, at full; the window at 1920x1080 meanwhile. */
    static final int TIMED_FROM = 20, TIMED_START = 60, FADE = 100, TIMED_FULL = TIMED_START + FADE, TIMED_END = TIMED_FULL + 100;
    private static final List<Long> before = new ArrayList<>(), fading = new ArrayList<>(), full = new ArrayList<>();
    private static List<Long> gpuFading = List.of();
    private static long lastFrame;
    private static int savedWidth, savedHeight;
    private static boolean vsync;
    private static int frameCap;

    /**
     * The moving storm: at full from the start, then from {@link #MOVE_FROM} its eye and wind change every
     * {@link #MOVE_EVERY} ticks ({@link #MOVE_CALLS} times), each change over {@link #MOVE_TICKS}, as raid does as a
     * storm crosses the map. Pictures at {@link #MOVING_SHOTS} and at the end.
     */
    static final int MOVE_FROM = 40, MOVE_EVERY = 15, MOVE_CALLS = 12, MOVE_TICKS = 20, MOVING_END = MOVE_FROM + MOVE_EVERY * MOVE_CALLS + 20;
    private static final int[] MOVING_SHOTS = {MOVE_FROM + 45, MOVE_FROM + 90, MOVE_FROM + 135};
    private static int particlesMin, particlesMax, movingFrames;
    private static float windStep, pullStep, densityStep, lastWindX, lastWindZ, lastPullX, lastPullZ, lastDensity;

    private AtmosphereScenes() {}

    /** The shelter and the far pillars. */
    static void build(ServerLevel level) {
        for (int z = 64; z <= 128; z += 32) {
            Block b = z == 64 ? Blocks.ORANGE_CONCRETE : z == 96 ? Blocks.MAGENTA_CONCRETE : Blocks.CYAN_CONCRETE;
            for (int y = -60; y < -52; y++) level.setBlockAndUpdate(new BlockPos(z / 16 - 6, y, z), b.defaultBlockState());
        }
        // Walls of stone bricks round x -44..-36, z -5..3, four high, a roof on top, the south side open in the middle.
        for (int x = -44; x <= -36; x++) {
            for (int z = -5; z <= 3; z++) {
                boolean wall = x == -44 || x == -36 || z == -5 || z == 3;
                boolean door = z == 3 && x >= -42 && x <= -38;
                for (int y = -60; y <= -56; y++) {
                    if (y == -56) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                    else if (wall && !(door && y <= -58)) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
        }
        for (int[] p : new int[][] {{-41, 14}, {-37, 30}, {-44, 60}}) {
            for (int y = -60; y < -55; y++) level.setBlockAndUpdate(new BlockPos(p[0], y, p[1]), Blocks.RED_CONCRETE.defaultBlockState());
        }
    }

    private static void onServer(Consumer<ServerPlayer> action) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) action.accept(p);
        });
    }

    private static void day(long time) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> server.overworld().setDayTime(time));
    }

    private static void home(ServerPlayer p, BlockPos at) {
        p.teleportTo(p.serverLevel(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
    }

    /** At full strength, through the server, by day. */
    static void ash() {
        onServer(p -> {
            home(p, FxScenes.EYE_BLOCK);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN));
            Atmosphere.set(p, STORM, ASH, 1, RAMP);
        });
    }

    /** The same at midnight: haze and ash darken with the sky. */
    static void night() {
        day(18000);
        onServer(p -> Atmosphere.set(p, STORM, ASH, 1, RAMP));
    }

    /** Inside the shelter, looking out: nothing falls under the roof, no haze for the first blocks. */
    static void indoor() {
        day(6000);
        onServer(p -> {
            home(p, SHELTER);
            Atmosphere.set(p, STORM, ASH, 1, RAMP);
        });
    }

    /**
     * The warning: the storm at a fifth, its own wind (towards the east, as the call says, not the profile's), and the
     * horizon darkening towards the eye of the storm, far to the south-east.
     */
    static void warning() {
        onServer(p -> home(p, FxScenes.EYE_BLOCK));
        FxClient.atmosphere(STORM, ASH, 0.2f, RAMP, 0, AtmosphereOptions.NONE.withWindDirection(270).withWindSpeed(3).withHazeToward(400, 300));
    }

    /** The storm at 0.6 and a violet surge haze at 0.7, at the same priority: mixed. */
    static void blend() {
        FxClient.atmosphere(STORM, ASH, 0.6f, RAMP, 0, AtmosphereOptions.NONE);
        FxClient.atmosphere(SURGE, VIOLET, 0.7f, RAMP, 0, AtmosphereOptions.NONE);
    }

    /** Snow and a frosted lens. */
    static void cold() {
        FxClient.atmosphere(STORM, COLD, 1, RAMP, 0, AtmosphereOptions.NONE);
    }

    /** Rain, water on the lens, and a flash at its brightest when the picture is taken. */
    static void rain() {
        FxClient.atmosphere(STORM, RAIN, 1, RAMP, 0, AtmosphereOptions.NONE);
    }

    static void tick(int t) {
        if (t == SETTLE_AT) AtmosphereClient.settle();
    }

    /** Where the moving storm's eye is and which way its wind blows after {@code call} changes. */
    private static AtmosphereOptions moved(int call) {
        // The eye, 400 blocks off, sweeps from the left of the view (south-east) to its right; the wind turns with it.
        double bearing = Math.toRadians(60 - call * 8);
        return AtmosphereOptions.NONE.withHazeToward(400 * Math.sin(bearing), 400 * Math.cos(bearing)).withWindDirection(250 + call * 6);
    }

    static void movingStart() {
        day(6000);
        particlesMin = Integer.MAX_VALUE;
        particlesMax = movingFrames = 0;
        windStep = pullStep = densityStep = 0;
        lastDensity = Float.NaN;
        onServer(p -> {
            home(p, FxScenes.EYE_BLOCK);
            Atmosphere.set(p, STORM, ASH, 1, RAMP, 0, moved(0));
        });
    }

    static void movingTick(int t) {
        tick(t);
        if (t >= MOVE_FROM && (t - MOVE_FROM) % MOVE_EVERY == 0 && (t - MOVE_FROM) / MOVE_EVERY < MOVE_CALLS) {
            int call = (t - MOVE_FROM) / MOVE_EVERY + 1;
            onServer(p -> Atmosphere.strength(p, STORM, 1, MOVE_TICKS, moved(call)));
        }
        for (int i = 0; i < MOVING_SHOTS.length; i++) {
            if (t != MOVING_SHOTS[i]) continue;
            String name = "apoc-fx-atmosphere_moving_" + (i + 1) + ".png";
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-fx scene atmosphere_moving: {}", m.getString()));
        }
        if (t == MOVING_END) {
            LOG.info("apoc-fx atmosphere moving: {} frames while the storm moved; particles a frame {}-{}; the most any one frame changed: wind {} blocks a"
                            + " second, the directional haze's pull {}, the haze's density {}", movingFrames, particlesMin, particlesMax,
                    String.format("%.3f", windStep), String.format("%.4f", pullStep), String.format("%.5f", densityStep));
        }
    }

    /** Each frame while the storm moves: how many particles, and how far the mix moved since the frame before. */
    static void movingFrame(int t) {
        if (t < MOVE_FROM || t >= MOVING_END) return;
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        int particles = AtmosphereRenderer.particlesLastFrame();
        float pullX = m.directional * m.bearingX, pullZ = m.directional * m.bearingZ;
        if (!Float.isNaN(lastDensity)) {
            movingFrames++;
            particlesMin = Math.min(particlesMin, particles);
            particlesMax = Math.max(particlesMax, particles);
            windStep = Math.max(windStep, (float) Math.hypot(m.windX - lastWindX, m.windZ - lastWindZ));
            pullStep = Math.max(pullStep, (float) Math.hypot(pullX - lastPullX, pullZ - lastPullZ));
            densityStep = Math.max(densityStep, Math.abs(m.density - lastDensity));
        }
        lastWindX = m.windX;
        lastWindZ = m.windZ;
        lastPullX = pullX;
        lastPullZ = pullZ;
        lastDensity = m.density;
    }

    static void rainTick(int t) {
        tick(t);
        // The picture comes a few frames after WAIT: a flash started now is at its peak by then.
        if (t == WAIT - 4) AtmosphereClient.flashNow();
    }

    /** The timed scene: frame times without the atmosphere, while it fades in, and at full; the window at 1080p. */
    static void timedStart() {
        Minecraft mc = Minecraft.getInstance();
        savedWidth = mc.getWindow().getWidth();
        savedHeight = mc.getWindow().getHeight();
        mc.getWindow().setWindowed(1920, 1080);
        vsync = mc.options.enableVsync().get();
        frameCap = mc.options.framerateLimit().get();
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        before.clear();
        fading.clear();
        full.clear();
        lastFrame = 0;
    }

    static void timedTick(int t) {
        if (t == TIMED_START) {
            onServer(p -> Atmosphere.set(p, STORM, ASH, 1, FADE));
            AtmosphereRenderer.timer().start();
        }
        if (t == TIMED_FULL) gpuFading = AtmosphereRenderer.timer().stop();
        if (t == TIMED_FULL + 1) {
            AtmosphereRenderer.timer().start();
            AtmosphereRenderer.takeParticlesDrawn();
        }
        if (t == TIMED_END) {
            List<Long> gpuFull = AtmosphereRenderer.timer().stop();
            long particles = AtmosphereRenderer.takeParticlesDrawn();
            Minecraft mc = Minecraft.getInstance();
            int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
            LOG.info("apoc-fx atmosphere timed at {}x{}: without it {}; fading in {}; at full {}; GPU time of the atmosphere's passes: fading in {}; at full {};"
                            + " particles drawn at full: {} a frame", w, h, FrameTimer.stats(before), FrameTimer.stats(fading), FrameTimer.stats(full),
                    FrameTimer.stats(gpuFading), FrameTimer.stats(gpuFull), particles / Math.max(1, full.size()));
            mc.options.enableVsync().set(vsync);
            mc.options.framerateLimit().set(frameCap);
            mc.getWindow().setWindowed(savedWidth, savedHeight);
            onServer(p -> p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        }
    }

    static void timedFrame(int t) {
        long now = System.nanoTime();
        if (lastFrame != 0) {
            if (t >= TIMED_FROM && t < TIMED_START) before.add(now - lastFrame);
            else if (t >= TIMED_START && t < TIMED_FULL) fading.add(now - lastFrame);
            else if (t >= TIMED_FULL && t < TIMED_END) full.add(now - lastFrame);
        }
        lastFrame = now;
    }
}
