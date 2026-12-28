package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.MainBattery;
import dev.apoc.ark.battery.ShipFeed;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.client.GunSight;
import dev.apoc.ark.gametest.TestPlayers;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** A real client in the sight, then a second gunner while the real client observes on the surface and the deck. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class SalvoScenes {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final boolean DECK = "1".equals(System.getenv("APOC_SALVO_DECK"));
    private static final boolean REEL = "1".equals(System.getenv("APOC_SCOPE_REEL"));
    private static ServerPlayer crew;
    private static int tick;
    private static volatile long fired;

    private static final long[][] SAMPLES = new long[4][4096];
    private static final int[] COUNTS = new int[4];
    private static long start;
    private static int phase = -1;

    private SalvoScenes() {}

    @SubscribeEvent
    static void startFrame(RenderFrameEvent.Pre event) {
        phase = tick >= 66 && tick < 94 ? 0 : tick >= 96 && tick < 186 ? 1
                : tick >= 471 && tick < 504 ? 2 : tick >= 506 && tick < 594 ? 3 : -1;
        if (phase >= 0) start = System.nanoTime();
    }

    @SubscribeEvent
    static void endFrame(RenderFrameEvent.Post event) {
        if (phase >= 0 && COUNTS[phase] < SAMPLES[phase].length) SAMPLES[phase][COUNTS[phase]++] = System.nanoTime() - start;
    }

    private static void metrics() {
        for (int i = 0; i < COUNTS.length; i++) {
            int n = COUNTS[i];
            if (n == 0) continue;
            java.util.Arrays.sort(SAMPLES[i], 0, n);
            LogUtils.getLogger().info("Salvo timing phase {} frames {} medianUs {} p95Us {}",
                    i, n, SAMPLES[i][n / 2] / 1000, SAMPLES[i][n * 95 / 100] / 1000);
        }
    }

    static void run(MinecraftServer server, BlockPos gun, BlockPos origin) {
        if (DECK && tick == 0) tick = 225;
        int t = ++tick;
        if (t == 298) snap("deck-ready");
        if (DECK && t == 366) {
            snap("deck-rest");
            MC.stop();
            return;
        }
        if (t == 35) MC.player.setXRot(63);
        if (t == 95) {
            if (!GunSight.live()) throw new IllegalStateException("scope unavailable");
            snap("scope-ready");
            GunSight.fire();
        }
        if (t > 95 && t < 215 && MC.level.getBlockEntity(gun) instanceof MachineEntity machine) {
            int age = machine.elapsed();
            if (t == 122 && age >= MachineEntity.CYCLE) throw new IllegalStateException("scope shot not fired");
            if (age < MachineEntity.CYCLE) capture("scope", age);
        }
        if (t == 226) {
            MC.options.hideGui = true;
            server.execute(() -> {
                ServerPlayer observer = server.getPlayerList().getPlayers().getFirst();
                observer.stopRiding();
                observer.setGameMode(GameType.CREATIVE);
                observer.getAbilities().flying = true;
                observer.onUpdateAbilities();
                crew = TestPlayers.join(server.overworld(), "gunner", p -> {});
                ArkTravel.bringAboard(crew, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
                crew.teleportTo(ArkDimension.level(server), gun.getX() + 1.8, gun.getY() + .3, gun.getZ() + .5, 90, 70);
                if (!WatchSeat.sit(crew, gun)) throw new IllegalStateException("second gunner");
                Vec3 at = Vec3.atCenterOf(gun);
                look(observer, ArkDimension.level(server), at.add(-10.6, 5.1, -9.7), at.add(-6.2, 2, 0));
            });
        }
        if (t == 504) snap("ground-ready");
        if (t == 310) {
            LogUtils.getLogger().info("Deck camera {} gun {} {}", MC.player.position(), gun, MC.level.getBlockState(gun));
            if (MC.level.dimension() != ArkDimension.key()) throw new IllegalStateException("wrong deck camera");
        }
        if (t == 690 && MC.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) throw new IllegalStateException("wrong water camera");
        if (t == 310 || t == 505 || t == 690) {
            fired = 0;
            server.execute(() -> {
                var area = LandingArea.current(server).orElseThrow();
                if (!MainBattery.fire(crew, new ShipFeed.Fire(gun, area, origin.getX() - 3, origin.getZ())))
                    throw new IllegalStateException("no ground shot");
                fired = server.overworld().getGameTime();
            });
        }
        if (fired > 0 && t < 780) {
            int age = (int) (MC.level.getGameTime() - fired);
            if (age >= 0 && age <= 115) capture(t < 505 ? "deck" : t < 690 ? "ground" : "water", age);
        }
        if (t == 438) server.execute(() -> {
            var observer = server.getPlayerList().getPlayers().getFirst();
            Vec3 target = Vec3.atBottomCenterOf(origin).add(-3, 1, 0);
            observer.setGameMode(GameType.SPECTATOR);
            look(observer, server.overworld(), target.add(6, 5, 23), target.add(0, 5.5, 0));
        });
        if (t == 600) server.execute(() -> {
            var surface = server.overworld();
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                var p = origin.offset(x - 3, 0, z);
                surface.setBlock(p, Blocks.WATER.defaultBlockState(), 2);
                surface.setBlock(p.below(), Blocks.WATER.defaultBlockState(), 2);
            }
            Vec3 target = Vec3.atBottomCenterOf(origin).add(-3, 1, 0);
            look(server.getPlayerList().getPlayers().getFirst(), surface, target.add(6, 6, 23), target.add(0, 6, 0));
        });
        if (t == 780) {
            MC.options.hideGui = false;
            server.execute(() -> {
                var p = server.getPlayerList().getPlayers().getFirst();
                crew.stopRiding();
                p.setGameMode(GameType.CREATIVE);
                ArkTravel.bringAboard(p, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
                p.teleportTo(ArkDimension.level(server), gun.getX() + 1.8, gun.getY() + .3, gun.getZ() + .5, 90, 70);
                if (!WatchSeat.sit(p, gun)) throw new IllegalStateException("cannot rejoin gun");
            });
        }
        if (t == 824) GunSight.magnify(-6);
        if (t == 850) {
            if (GunSight.live()) throw new IllegalStateException("observation window still open");
            GunSight.fire();
        }
        if (t > 850 && MC.level.getBlockEntity(gun) instanceof MachineEntity m && m.elapsed() < MachineEntity.CYCLE)
            capture("map", m.elapsed());
        if (t == 950) {
            metrics();
            MC.stop();
        }
    }

    private static int last = -1;
    private static String stage = "";

    private static void capture(String name, int age) {
        if (!stage.equals(name)) {
            stage = name;
            last = -1;
        }
        if (age <= last) return;
        if (name.equals("deck")) {
            if (last < 4 && age >= 4) snap("deck-flash");
            if (last < 13 && age >= 13) snap("deck-gas");
        } else {
            int[] times = {16, 22, 26, 31, 36, 44, 58, 78, 94};
            String[] labels = {"incoming", "shell", "tail", "blast", "front", "dust", "smoke", "drift", "clear"};
            for (int i = 0; i < times.length; i++) {
                if (last < times[i] && age >= times[i]) snap(name + "-" + labels[i]);
            }
        }
        if (REEL && age <= 94 && (name.equals("scope") || name.equals("ground")) && age / 2 > (last < 0 ? -1 : last / 2))
            snap(name + "-frame-" + (age / 2));
        last = age;
    }

    private static void look(ServerPlayer p, ServerLevel level, Vec3 eye, Vec3 aim) {
        var d = aim.subtract(eye);
        p.teleportTo(level, eye.x, eye.y - p.getEyeHeight(), eye.z, (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90,
                (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    private static void snap(String name) {
        Screenshot.grab(MC.gameDirectory, "ark-salvo-" + name + ".png", MC.getMainRenderTarget(),
                m -> LogUtils.getLogger().info("Salvo {} {}", name, m.getString()));
    }
}
