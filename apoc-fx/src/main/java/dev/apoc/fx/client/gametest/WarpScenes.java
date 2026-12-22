package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.warp.Pressure;
import dev.apoc.fx.client.warp.SpaceWarp;
import dev.apoc.fx.client.warp.SpaceWarps;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only: space bent in the corridor of {@link LightScenes} and in the open, and the pressure of something near
 * ({@code ./gradlew :apoc-fx:runClient -PfxScenes=warp_}).
 */
final class WarpScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int WAIT = 40, TIMED_FROM = 20, TIMED_END = 160;
    private static List<SpaceWarp> warps = List.of();
    private static Pressure.Felt felt = Pressure.Felt.NONE;
    private static boolean registered;

    private WarpScenes() {}

    static void addTo(List<FxScenes.Scene> scenes) {
        // The stand (z 13.5) is behind it, and drawn in with the rest of what is.
        scenes.add(new FxScenes.Scene("warp_pull", () -> corridor(2.5, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, 0.55f, 0, 0, 0.5f)), WAIT));
        scenes.add(new FxScenes.Scene("warp_twist", () -> corridor(2.5, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, 0.3f, 1.6f, 0.6f, 0)), WAIT));
        scenes.add(new FxScenes.Scene("warp_swell", () -> corridor(2.5, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, -0.4f, 0, 0, 0)), WAIT));
        // Behind the stand: that is seen as it is.
        scenes.add(new FxScenes.Scene("warp_behind", () -> corridor(8.5, new SpaceWarp(new Vec3(40.5, -57.6, 17.5), 2, 0.7f, 0, 0, 0.5f)), WAIT));
        scenes.add(new FxScenes.Scene("warp_inside", () -> corridor(8.5, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, 0.55f, 0, 0, 0.5f)), WAIT));
        scenes.add(new FxScenes.Scene("warp_two", () -> corridor(2.5, new SpaceWarp(new Vec3(39.5, -57.6, 8.5), 1.6f, 0.55f, 0, 0, 0.3f), new SpaceWarp(new Vec3(41.3, -58, 11.5), 1.6f, 0.3f, 1.5f, 0, 0)), WAIT));
        // Half way through a step the view is off to a side, between two it is down: what is bent stays where it is, and joins on at its edge.
        for (float step : new float[] {0, 0.5f}) {
            scenes.add(new FxScenes.Scene("warp_walking_" + (step == 0 ? "down" : "aside"), () -> corridor(2.5, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, 0.3f, 1.6f, 0, 0.5f)), WAIT, t -> walk(step)));
        }
        scenes.add(new FxScenes.Scene("warp_pressure_half", () -> press(0.5f, null), WAIT));
        scenes.add(new FxScenes.Scene("warp_pressure_full", () -> press(1, new SpaceWarp(new Vec3(40.5, -57.6, 8.5), 2.2f, 0.55f, 0, 0, 0.5f)), WAIT));
        scenes.add(new FxScenes.Scene("warp_timed", () -> press(1, new SpaceWarp(new Vec3(40.5, -57.6, 5.5), 3, 0.55f, 0, 0, 0.5f)), TIMED_END + 4, t -> {
            if (t == TIMED_FROM) {
                SpaceWarps.timer().start();
                Pressure.timer().start();
            }
            if (t == TIMED_END) LOG.info("apoc-fx warp timed at {}x{}: GPU time {}, pressure {}", Minecraft.getInstance().getMainRenderTarget().width,
                    Minecraft.getInstance().getMainRenderTarget().height, FrameTimer.stats(SpaceWarps.timer().stop()), FrameTimer.stats(Pressure.timer().stop()));
        }));
    }

    static void clear() {
        warps = List.of();
        felt = Pressure.Felt.NONE;
        if (registered) Pressure.jump();
    }

    /** As far into a step as {@code step}, at the most a walking view bobs, while the player stands. */
    private static void walk(float step) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        player.walkDist = player.walkDistO = step;
        player.bob = player.oBob = 0.1f;
    }

    private static void press(float amount, SpaceWarp warp) {
        if (warp == null) corridor(2.5);
        else corridor(2.5, warp);
        felt = new Pressure.Felt(amount, new Vec3(40.5, -57.6, 8.5));
        Pressure.jump();
    }

    private static void corridor(double z, SpaceWarp... there) {
        if (!registered) {
            SpaceWarps.register((partial, out) -> warps.forEach(out));
            Pressure.register(() -> felt);
            registered = true;
        }
        LightScenes.white();
        warps = List.of(there);
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) p.teleportTo(server.overworld(), 40.5, -59, z, 0, 4);
        });
    }
}
