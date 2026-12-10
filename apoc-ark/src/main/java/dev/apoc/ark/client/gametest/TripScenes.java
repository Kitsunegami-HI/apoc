package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerrySeat;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.PickupQuery;
import java.io.IOException;
import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): going down by the ferry on somebody else's server, which no singleplayer world
 * shows: there chunks and packets come late. One client hosts ({@code ./gradlew :apoc-ark:runClient -ParkScenes=trip}),
 * on this machine only, at port {@value #PORT}; another ({@code :apoc-ark:runGuest -ParkScenes=trip_guest}) joins it at
 * port {@value #GUEST_PORT}, where something must pass the two on to each other, late ({@code apoc-ark/tools/late.py}).
 * The host sends both down to a pad; they watch the take-off, with pictures of it from either, and the landing, and the
 * guest walks out by the ramp. Both log where the guest is, from the pad's middle, tick by tick: no jumps should show.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class TripScenes {
    static final String HOST = "trip", GUEST = "trip_guest";
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MODE = System.getProperty("apoc.ark.scenes", "");
    private static final int PORT = 25599, GUEST_PORT = 25600;
    /** How long the guest's walk is watched, in ticks. */
    private static final int WATCHED = 320;
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LOADING, RUNNING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks;

    private TripScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        boolean host = MODE.equals(HOST);
        if (!host && !MODE.equals(GUEST)) return;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen title) {
                    MC.options.pauseOnLostFocus = false;
                    MC.getTutorial().setStep(TutorialSteps.NONE);
                    stage = Stage.LOADING;
                    if (host) PodScenes.createWorld(MC, "apoc-ark-trip", true);
                    else {
                        String at = "127.0.0.1:" + GUEST_PORT;
                        ConnectScreen.startConnecting(title, MC, ServerAddress.parseString(at), new ServerData("trip", at, ServerData.Type.OTHER), false, null);
                    }
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.level == null) return;
                stage = Stage.RUNNING;
                if (host) host(MC.getSingleplayerServer());
            }
            case RUNNING -> {
                if (MC.player != null && MC.player.getVehicle() instanceof FerrySeat seat) seated(seat);
                if (!host) guest();
            }
            default -> {}
        }
    }

    // ---- The host.

    private static volatile boolean hosting;
    private static int hosted = -1, watched = -1;
    private static BlockPos beacon;

    private static void host(MinecraftServer server) {
        server.execute(() -> {
            server.setUsesAuthentication(false);
            server.setFlightAllowed(false);
            try {
                server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), PORT);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            LOG.info("apoc-ark trip: hosting at {}", PORT);
            hosting = true;
        });
    }

    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!hosting) return;
        MinecraftServer server = event.getServer();
        ServerPlayer guest = server.getPlayerList().getPlayers().stream().filter(p -> !server.isSingleplayerOwner(p.getGameProfile())).findFirst().orElse(null);
        if (guest == null) {
            if (watched >= 0) finish(server);
            return;
        }
        hosted++;
        ServerLevel surface = server.overworld();
        if (hosted == 0) {
            // A floor in the sky, wide enough to walk off the pad.
            LandingArea area = LandingArea.current(server).orElseThrow();
            beacon = new BlockPos(area.centerX(), 150, area.centerZ());
            for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-16, 0, -16), beacon.offset(16, 0, 16))) surface.setBlockAndUpdate(p, Blocks.SMOOTH_STONE.defaultBlockState());
            FerryBerth.setTestPads(in -> in == surface ? List.of(new PickupQuery.Pad(beacon, 3)) : List.of());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setGameMode(GameType.SURVIVAL);
                ArkTravel.bringAboard(p, FerryBerth.berth(server).orElseThrow(), ApocArk.id("scenes"));
            }
        } else if (hosted == 100) {
            BlockPos berth = FerryBerth.berth(server).orElseThrow().pos();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.teleportTo(p.serverLevel(), berth.getX() + 0.5, berth.getY() + 1, berth.getZ() + 0.5, Set.of(), 180, 0);
            }
        } else if (hosted == 140) {
            LOG.info("apoc-ark trip: sent off: {}", FerryBerth.depart(guest, PodLaunches.CAMP, BlockPos.ZERO));
        }
        if (guest.serverLevel() != surface || hosted < 140) return;
        if (++watched > WATCHED) return;
        LOG.info("apoc-ark trip: server {} at {}", watched, from(guest.position(), beacon));
    }

    private static void finish(MinecraftServer server) {
        hosting = false;
        stage = Stage.DONE;
        LOG.info("apoc-ark trip: done");
        MC.execute(MC::stop);
    }

    /** Where {@code at} is from the middle of the pad over {@code beacon}. */
    private static String from(Vec3 at, BlockPos beacon) {
        Vec3 off = at.subtract(Vec3.atBottomCenterOf(beacon.above()));
        return String.format("%.2f %.2f %.2f", off.x, off.y, off.z);
    }

    // ---- Either, in their seat as the ferry takes off.

    private static int seated;

    private static void seated(FerrySeat seat) {
        seated++;
        if (seated % 10 == 1) {
            LOG.info("apoc-ark trip: {} seated {} at {}, the seat at {}", MODE, seated, MC.player.position(), seat.position());
        }
        if (seated % 25 == 0) Screenshot.grab(MC.gameDirectory, "apoc-ark-" + MODE + "_seated_" + seated + ".png", MC.getMainRenderTarget(), m -> {});
    }

    // ---- The guest.

    private static void guest() {
        if (MC.level == null || MC.player == null || MC.level.dimension() != Level.OVERWORLD || MC.player.getY() < 140) return;
        BlockPos pad = new BlockPos(MC.level.getSharedSpawnPos().getX(), 150, MC.level.getSharedSpawnPos().getZ());
        Ferry ferry = null;
        for (var e : MC.level.entitiesForRendering()) {
            if (e instanceof Ferry f) ferry = f;
        }
        ticks++;
        LOG.info("apoc-ark trip: guest {} at {}, ferry {}, {}", ticks, from(MC.player.position(), pad), ferry == null ? "none" : from(ferry.position(), pad) + String.format(" doors %.1f", ferry.flight().at(ferry.time(1)).doors()),
                MC.screen != null ? MC.screen.getClass().getSimpleName() : MC.gameRenderer.getMainCamera().isDetached() ? "watching" : "walking");
        // Out by the ramp, as soon as the player can.
        if (MC.screen == null) {
            MC.player.setYRot(0);
            MC.options.keyUp.setDown(MC.player.getZ() < pad.getZ() + 12);
        }
        if (ticks % 20 == 10) {
            Screenshot.grab(MC.gameDirectory, "apoc-ark-trip_" + ticks + ".png", MC.getMainRenderTarget(), m -> {});
        }
        if (ticks > WATCHED) {
            stage = Stage.DONE;
            LOG.info("apoc-ark trip: guest done");
            MC.stop();
        }
    }
}
