package dev.apoc.fx.client.gametest;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenStun;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.Malaise;
import dev.apoc.fx.client.light.FlashBurstClient;
import dev.apoc.fx.client.smoke.SmokeCloud;
import dev.apoc.fx.client.smoke.SmokeClouds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Development only: client showcase scenes for {@link ScreenFlash}, {@link ScreenStun}, {@link FlashBurstClient},
 * and {@link SmokeClouds}. Run via {@code ./gradlew :apoc-fx:runClient -PfxScenes=tactical_}.
 */
final class TacticalFxScenes {
    private static final CameraPoint FLASH_POINT = CameraPoint.world(new Vec3(1.5, -57.5, 9.0));
    private static final Vec3 BURST_POINT = new Vec3(0.5, -59.0, 9.5);
    private static final List<SmokeCloud> CLOUDS = new ArrayList<>();
    private static boolean registered;

    private TacticalFxScenes() {}

    static void addTo(List<FxScenes.Scene> scenes) {
        scenes.add(new FxScenes.Scene("tactical_flash_silhouette", () -> holdFlash(1.0f)));
        scenes.add(new FxScenes.Scene("tactical_flash_engulf", () -> holdFlash(3.0f)));
        scenes.add(new FxScenes.Scene("tactical_flash_invert", () -> holdFlash(4.7f)));
        scenes.add(new FxScenes.Scene("tactical_flash_blackout", () -> holdFlash(12.0f)));
        scenes.add(new FxScenes.Scene("tactical_flash_recover", () -> holdFlash(66.0f)));
        scenes.add(new FxScenes.Scene("tactical_stun_peak", () -> holdStun(12.0f)));
        scenes.add(new FxScenes.Scene("tactical_flash_then_stun", () -> holdFlashThenStun(64.0f)));
        scenes.add(new FxScenes.Scene("tactical_burst_day_peak", () -> holdBurst(6000, 0.45f), 14,
                t -> { if (t == 10) holdBurstAt(0.45f); }));
        scenes.add(new FxScenes.Scene("tactical_burst_dark_before", () -> home(18000), 14));
        scenes.add(new FxScenes.Scene("tactical_burst_dark_peak", () -> home(18000), 14,
                t -> { if (t == 10) holdBurstAt(0.45f); }));
        scenes.add(new FxScenes.Scene("tactical_burst_dark_mid", () -> home(18000), 14,
                t -> { if (t == 10) holdBurstAt(2.4f); }));
        scenes.add(new FxScenes.Scene("tactical_smoke_outside", TacticalFxScenes::smokeOutside, 30));
        scenes.add(new FxScenes.Scene("tactical_smoke_inside", TacticalFxScenes::smokeInside, 30));
        scenes.add(new FxScenes.Scene("tactical_smoke_cs", TacticalFxScenes::smokeCs, 30));
        scenes.add(new FxScenes.Scene("tactical_smoke_night", TacticalFxScenes::smokeNight, 30));
    }

    static void clear() {
        CLOUDS.clear();
        SmokeClouds.clear();
        FlashBurstClient.clear();
    }

    private static void holdFlash(float age) {
        home(6000);
        FxScenes.hold(age, () -> FxClient.flash(ScreenFlash.blind(FLASH_POINT, 40, 40)));
    }

    private static void holdStun(float age) {
        home(6000);
        FxScenes.hold(age, () -> FxClient.stun(ScreenStun.of(0.95f, 40, 60)));
    }

    private static void holdFlashThenStun(float age) {
        home(6000);
        FxScenes.hold(age, () -> {
            FxClient.flash(ScreenFlash.blind(FLASH_POINT, 40, 40));
            FxClient.stun(ScreenStun.of(0.95f, 36, 60));
        });
    }

    private static void holdBurst(long time, float age) {
        home(time);
    }

    private static void holdBurstAt(float age) {
        FxScenes.hold(age, () -> FxClient.flashBurst(BURST_POINT.x, BURST_POINT.y, BURST_POINT.z, 12.0f, 1.25f, 5));
    }

    private static void showCloud(SmokeCloud cloud) {
        if (!registered) {
            SmokeClouds.register((partialTick, sink) -> CLOUDS.forEach(sink));
            registered = true;
        }
        CLOUDS.add(cloud);
    }

    private static void smokeOutside() {
        home(6000);
        showCloud(SmokeCloud.dense(new Vec3(0.5, -58.8, 9.5), 4.2f, 3.8f, 0xE6EAEF, 1.8f, 2.0f, 1.0f));
        showCloud(SmokeCloud.dense(new Vec3(-2.8, -58.8, 6.2), 2.8f, 3.0f, 0x4C9A52, 1.5f, 3.5f, 2.5f));
    }

    private static void smokeInside() {
        home(6000);
        showCloud(SmokeCloud.dense(new Vec3(0.5, -58.5, 1.5), 5.0f, 4.0f, 0xDCE2E8, 1.6f, 4.0f, 4.0f));
    }

    private static void smokeCs() {
        home(6000);
        showCloud(SmokeCloud.haze(new Vec3(1.5, -59.0, 7.5), 4.5f, 2.6f, 0xC8BE64, 5.0f, 7.0f));
        Malaise.jump(new Malaise(0f, 0f, 0.38f, 0f, 0.30f));
    }

    private static void smokeNight() {
        home(18000);
        showCloud(SmokeCloud.dense(new Vec3(0.5, -58.8, 9.5), 4.2f, 3.8f, 0xE6EAEF, 1.8f, 2.0f, 1.0f));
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
}
