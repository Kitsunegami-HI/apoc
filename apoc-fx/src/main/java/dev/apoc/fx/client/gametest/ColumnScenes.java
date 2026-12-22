package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.SmokeColumns;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.smoke.ColumnRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only: the scenes of {@link FxScenes} with tall columns of smoke, lit on the server. The player looks south.
 * {@code ./gradlew :apoc-fx:runClient -PfxScenes=column_}.
 */
final class ColumnScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int RED = 0xB8281F, WHITE = 0xDADDE0;
    private static final int WAIT = 40, TIMED_FROM = 20, TIMED_END = 160;
    private static final List<Integer> LIT = new ArrayList<>();

    private ColumnScenes() {}

    static void addTo(List<FxScenes.Scene> scenes) {
        scenes.add(new FxScenes.Scene("column_near", () -> light(6000, new Vec3(14, -60, 34), 80, RED, 2000, -20, -18), WAIT));
        scenes.add(new FxScenes.Scene("column_far", () -> light(6000, new Vec3(120, -60, 320), 80, RED, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_farthest", () -> light(6000, new Vec3(-160, -60, 520), 80, RED, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_evening", () -> light(12600, new Vec3(120, -60, 320), 80, RED, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_night", () -> light(18000, new Vec3(14, -60, 34), 80, RED, 2000, -20, -18), WAIT));
        scenes.add(new FxScenes.Scene("column_night_far", () -> light(18000, new Vec3(120, -60, 320), 80, RED, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_growing", () -> light(6000, new Vec3(20, -60, 70), 80, RED, 30, 0, 0), WAIT));
        // Put out as the scene starts.
        scenes.add(new FxScenes.Scene("column_ending", () -> {
            light(6000, new Vec3(20, -60, 70), 80, RED, 2000, 0, 0);
            onServer(level -> LIT.forEach(SmokeColumns::putOut));
        }, 90));
        scenes.add(new FxScenes.Scene("column_white", () -> light(6000, new Vec3(8, -60, 26), 40, WHITE, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_below", () -> light(6000, new Vec3(3, -60, 6), 80, RED, 2000, 25, -55), WAIT));
        scenes.add(new FxScenes.Scene("column_inside", () -> light(6000, new Vec3(0.5, -60, 1), 80, RED, 2000, 0, 0), WAIT));
        scenes.add(new FxScenes.Scene("column_storm", () -> {
            light(6000, new Vec3(14, -60, 34), 80, RED, 2000, 0, 0);
            FxClient.atmosphere(AtmosphereScenes.STORM, ApocFx.id("gametest/ash_storm"), 1, 20, 0, AtmosphereOptions.NONE);
        }, WAIT, AtmosphereScenes::tick));
        // It fills the screen: the GPU time it takes (logged).
        scenes.add(new FxScenes.Scene("column_timed", () -> light(6000, new Vec3(0, -60, 9), 80, RED, 2000, 0, -35), TIMED_END + 4, t -> {
            if (t == TIMED_FROM) ColumnRenderer.timer().start();
            if (t != TIMED_END) return;
            LOG.info("apoc-fx column timed at {}x{}, {} shown: GPU time {}", Minecraft.getInstance().getMainRenderTarget().width,
                    Minecraft.getInstance().getMainRenderTarget().height, ColumnRenderer.shown(), FrameTimer.stats(ColumnRenderer.timer().stop()));
        }));
    }

    static void clear() {
        onServer(level -> {
            LIT.forEach(SmokeColumns::putOut);
            LIT.clear();
        });
        FxClient.clearSmokes();
    }

    /** One lit {@code age} ticks ago, the player at home turned to {@code yaw}, {@code pitch}. */
    private static void light(long time, Vec3 at, float height, int color, int age, float yaw, float pitch) {
        onServer(level -> {
            level.setDayTime(time);
            Vec3 home = FxScenes.EYE_BLOCK.getBottomCenter();
            for (ServerPlayer p : level.players()) p.teleportTo(level, home.x, home.y, home.z, yaw, pitch);
            LIT.add(SmokeColumns.light(level, at, height, 9, color, level.getGameTime() - age, SmokeColumns.NEVER));
        });
    }

    private static void onServer(Consumer<ServerLevel> work) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> work.accept(server.overworld()));
    }
}
