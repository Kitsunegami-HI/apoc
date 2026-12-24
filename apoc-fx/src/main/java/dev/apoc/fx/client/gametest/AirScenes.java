package dev.apoc.fx.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.atmosphere.HazeMath;
import dev.apoc.fx.atmosphere.MistMath;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only: the clouds and the mist of the atmosphere, with the sample profiles {@code gametest/overcast} and
 * {@code gametest/whiteout}. A picture by day, at night and with half a storm over it; the rule that mist covers no more
 * than half of who stands {@link MistMath#CLEAR} blocks off, measured in the picture; the same in a hall that is narrower
 * than the map of the ground can tell, where there is to be none; and what all of it takes of a frame.
 */
final class AirScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation LAND = ApocFx.id("scene_land"), STORM = ApocFx.id("scene_storm");
    private static final ResourceLocation OVERCAST = ApocFx.id("gametest/overcast"), WHITEOUT = ApocFx.id("gametest/whiteout"),
            ASH = ApocFx.id("gametest/ash_storm"), HAZE = ApocFx.id("gametest/violet_haze");
    private static final int RAMP = 6, SETTLE_AT = 60;
    static final int WAIT = 70, RULE_END = 80, TIMED_END = 260;

    /** Two posts side by side, black and white, two high, as far off as the rule speaks of: the first at {@code x}, seen by one who stands at {@code eye}. */
    private record Posts(int x, BlockPos eye) {
        int z() {
            return eye.getZ() + (int) MistMath.CLEAR;
        }
    }

    private static final Posts OPEN = new Posts(-7, FxScenes.EYE_BLOCK), HALL = new Posts(63, new BlockPos(65, -60, -40));
    private static final double[] HEIGHTS = {0.25, 0.75, 1.25, 1.75};
    private static final double[] CLEAR = new double[HEIGHTS.length];

    private AirScenes() {}

    static void addTo(List<FxScenes.Scene> scenes) {
        scenes.add(new FxScenes.Scene("air_day", () -> day(6000, false), WAIT, AirScenes::tick));
        scenes.add(new FxScenes.Scene("air_dusk", () -> day(12500, false), WAIT, AirScenes::tick));
        scenes.add(new FxScenes.Scene("air_storm", () -> day(6000, true), WAIT, AirScenes::tick));
        scenes.add(new FxScenes.Scene("air_rule", () -> time(6000), RULE_END + 2, t -> ruleTick(t, OPEN)));
        scenes.add(new FxScenes.Scene("air_hall", () -> stand(HALL.eye()), RULE_END + 2, t -> ruleTick(t, HALL)));
        scenes.add(new FxScenes.Scene("air_timed", () -> stand(FxScenes.EYE_BLOCK), TIMED_END + 4, AirScenes::timedTick));
    }

    static void build(ServerLevel level) {
        for (Posts p : List.of(OPEN, HALL)) for (int y = 0; y < 2; y++) {
            level.setBlockAndUpdate(new BlockPos(p.x(), p.eye().getY() + y, p.z()), Blocks.BLACK_CONCRETE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(p.x() - 1, p.eye().getY() + y, p.z()), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        // The hall: 8 wide, 36 long, 5 high, shut on all sides, with lights in its ceiling.
        for (BlockPos at : BlockPos.betweenClosed(61, -60, -42, 68, -56, -7)) {
            boolean wall = at.getX() == 61 || at.getX() == 68 || at.getZ() == -42 || at.getZ() == -7, light = at.getX() == 65 && at.getZ() % 6 == 0;
            if (at.getY() == -56) level.setBlockAndUpdate(at, (light ? Blocks.SEA_LANTERN : Blocks.STONE_BRICKS).defaultBlockState());
            else if (wall) level.setBlockAndUpdate(at, Blocks.STONE_BRICKS.defaultBlockState());
        }
    }

    private static void stand(BlockPos at) {
        time(6000);
        FxClient.clearAtmosphere(LAND, RAMP);
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.teleportTo(server.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0)));
    }

    private static void time(long time) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> server.overworld().setDayTime(time));
    }

    private static void show(ResourceLocation source, ResourceLocation profile, float strength, int priority) {
        FxClient.atmosphere(source, profile, strength, RAMP, priority, AtmosphereOptions.NONE);
    }

    private static void day(long time, boolean storm) {
        time(time);
        show(LAND, OVERCAST, 1, -2);
        if (storm) show(STORM, ASH, 0.5f, 0);
    }

    private static void tick(int t) {
        if (t == SETTLE_AT) AtmosphereClient.settle();
    }

    private static void ruleTick(int t, Posts posts) {
        if (t == 25) {
            for (int i = 0; i < HEIGHTS.length; i++) CLEAR[i] = contrast(HEIGHTS[i], posts);
            show(LAND, WHITEOUT, 1, 0);
        }
        tick(t);
        if (t != RULE_END) return;
        double sum = 0;
        StringBuilder each = new StringBuilder();
        for (int i = 0; i < HEIGHTS.length; i++) {
            double covered = 1 - contrast(HEIGHTS[i], posts) / CLEAR[i];
            sum += covered;
            each.append(String.format(Locale.ROOT, " %.2f up: %.1f%%", HEIGHTS[i], 100 * covered));
        }
        double covered = sum / HEIGHTS.length;
        String said = String.format(Locale.ROOT, "apoc-fx air: the thickest mist there is covers who stands %.0f blocks off %s by %.1f%%;%s", MistMath.CLEAR,
                posts == OPEN ? "in the open" : "in a narrow hall", 100 * covered, each);
        // In the hall there is only the haze, which begins at the profile's eight blocks.
        double most = posts == OPEN ? 0.5 : 1 - Math.exp(-HazeMath.densityFor(200) * (MistMath.CLEAR - 8)) + 0.03;
        if (covered > most) LOG.error("{}: more than {}%", said, Math.round(100 * most));
        else LOG.info(said);
    }

    /** How much lighter the white post is in the picture than the black one, {@code height} over the ground. */
    private static double contrast(double height, Posts posts) {
        Minecraft mc = Minecraft.getInstance();
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            return light(mc, image, posts.x() - 0.5, height, posts) - light(mc, image, posts.x() + 0.5, height, posts);
        }
    }

    private static double light(Minecraft mc, NativeImage image, double x, double height, Posts posts) {
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double away = posts.z() - eye.z, half = Math.tan(Math.toRadians(mc.options.fov().get() / 2.0));
        double right = (eye.x - x) / away / half * image.getHeight() / image.getWidth(), up = (posts.eye().getY() + height - eye.y) / away / half;
        int px = (int) ((0.5 + right / 2) * image.getWidth()), py = (int) ((0.5 - up / 2) * image.getHeight());
        double sum = 0;
        for (int a = -2; a <= 2; a++) for (int b = -1; b <= 1; b++) {
            int abgr = image.getPixelRGBA(px + a, py + b);
            sum += 0.2126 * (abgr & 255) + 0.7152 * (abgr >> 8 & 255) + 0.0722 * (abgr >> 16 & 255);
        }
        return sum / 15;
    }

    private static int width, height;
    private static boolean vsync;
    private static List<Long> haze = List.of();

    /** The GPU time of the atmosphere's passes at 1920x1080: a haze by itself, then haze, clouds, mist and its few particles. */
    private static void timedTick(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (t == 1) {
            width = mc.getWindow().getWidth();
            height = mc.getWindow().getHeight();
            vsync = mc.options.enableVsync().get();
            mc.options.enableVsync().set(false);
            mc.getWindow().setWindowed(1920, 1080);
            show(LAND, HAZE, 1, 0);
        }
        if (t == 40 || t == 160) AtmosphereRenderer.timer().start();
        if (t == 120) {
            haze = AtmosphereRenderer.timer().stop();
            show(LAND, OVERCAST, 1, 0);
        }
        if (t == TIMED_END) {
            List<Long> all = AtmosphereRenderer.timer().stop();
            LOG.info("apoc-fx air timed at {}x{}: the atmosphere's passes on the GPU: haze {}; with clouds, mist and pools {}", mc.getMainRenderTarget().width,
                    mc.getMainRenderTarget().height, FrameTimer.stats(haze), FrameTimer.stats(all));
            mc.options.enableVsync().set(vsync);
            mc.getWindow().setWindowed(width, height);
        }
    }
}
