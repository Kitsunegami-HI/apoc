package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.ark.gametest.TestPlayers;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.PickupQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): a sortie by the ferry, from the berth to the camp and, by a pickup, back, filmed as
 * it lands and as it leaves, a picture a tick ({@code ./gradlew :apoc-ark:runClient -ParkScenes=voyage}, with
 * apoc-raid's jar in {@code run/mods}; {@code -ParkScenes=voyage_alone}). But for the player, those who go have no
 * clients. Pictures go to {@code screenshots/voyage_<arrive|leave>_<n>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class VoyageScenes {
    static final String SQUAD = "voyage", ALONE = "voyage_alone";
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MODE = System.getProperty("apoc.ark.scenes", "");
    private static final boolean ENABLED = MODE.equals(SQUAD) || MODE.equals(ALONE);
    /** Ticks: to settle aboard; that the landing, and the leaving, is filmed; after being home again. */
    private static final int SETTLE = 160, ARRIVING = 220, HOME = 70;
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LOADING, PREPARING, RUNNING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int frames, home;
    private static String filming;

    private VoyageScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    ArkConfig.overridePregen(new ArkConfig.Pregen(40, 0));
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-voyage", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                stage = Stage.RUNNING;
                running = true;
            }
            case RUNNING -> film();
            default -> {}
        }
    }

    private static void film() {
        boolean surface = MC.level != null && MC.level.dimension() == Level.OVERWORLD;
        if (departed && surface && filming == null) {
            filming = "arrive";
            frames = 0;
        } else if ("arrive".equals(filming) && frames >= ARRIVING) {
            filming = "";
        } else if (leaving && "".equals(filming)) {
            filming = "leave";
            frames = 0;
        } else if ("leave".equals(filming) && !surface && ++home > HOME) {
            stage = Stage.DONE;
            LOG.info("apoc-ark voyage: done");
            MC.stop();
            return;
        }
        if (filming != null && !filming.isEmpty()) {
            Screenshot.grab(MC.gameDirectory, String.format("%s_%s_%03d.png", MODE, filming, frames++), MC.getMainRenderTarget(), m -> {});
        }
    }

    // ---- The server.

    private static volatile boolean running, departed, leaving;
    private static int waited;
    private static Step step = VoyageScenes::boards;
    private static final List<ServerPlayer> ALL = new ArrayList<>();
    private static PickupQuery.Pad pad;

    /** What comes next: it is asked every tick, until it gives way to another. */
    private interface Step {
        Step tick(MinecraftServer server);
    }

    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!running) return;
        Step next = step.tick(event.getServer());
        waited = next == step ? waited + 1 : 0;
        step = next;
    }

    private static Step current() {
        return step;
    }

    /** Everyone aboard, once there is a camp. */
    private static Step boards(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).filter(a -> LandingPregen.done(server, a) && !Camps.coming(a.centerX(), a.centerZ())).orElse(null);
        if (area == null) return current();
        server.overworld().setDayTime(2000);
        ALL.add(server.getPlayerList().getPlayers().getFirst());
        for (int i = 0; i < 3 && MODE.equals(SQUAD); i++) ALL.add(TestPlayers.join(server.overworld(), p -> {}));
        for (int i = 0; i < ALL.size(); i++) {
            ServerPlayer p = ALL.get(i);
            p.setGameMode(GameType.SURVIVAL);
            ArkTravel.bringAboard(p, FerryBerth.berth(server).orElseThrow(), ApocArk.id("scenes"));
            TakeOffScenes.dress(p, i);
            BlockPos berth = FerryBerth.berth(server).orElseThrow().pos();
            p.teleportTo(p.serverLevel(), berth.getX() - 2.5 + i, berth.getY(), berth.getZ() + 3.2, Set.of(), 0, 0);
        }
        return VoyageScenes::departs;
    }

    private static Step departs(MinecraftServer server) {
        if (waited < SETTLE) return current();
        departed = FerryBerth.depart(ALL.getFirst(), PodLaunches.CAMP, BlockPos.ZERO);
        LOG.info("apoc-ark voyage: off to the camp: {}", departed);
        return VoyageScenes::lands;
    }

    private static Step lands(MinecraftServer server) {
        ServerLevel surface = server.overworld();
        if (ALL.stream().anyMatch(p -> p.level() != surface)) return current();
        pad = PickupQuery.get().pads(surface).stream().min(java.util.Comparator.comparingDouble(p -> p.beacon().distToCenterSqr(ALL.getFirst().position()))).orElseThrow();
        // Those without a client.
        ALL.stream().skip(1).forEach(Ferries::arrived);
        LOG.info("apoc-ark voyage: landed at {}, the beacon at {}", ALL.getFirst().position(), pad.beacon());
        return VoyageScenes::leavesAgain;
    }

    /** The ferry that has brought them leaves; then one is called. */
    private static Step leavesAgain(MinecraftServer server) {
        Optional<FerryFlight> flight = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, pad.beacon()));
        if (waited % 20 == 0) LOG.info("apoc-ark voyage: after {}, the ferry {}", waited, flight.map(f -> "leaves " + (f.leaves() == FerryFlight.STAYS ? "some time" : "in " + (f.leaves() - server.overworld().getGameTime()))).orElse("is gone"));
        if (flight.isPresent()) return current();
        ServerPlayer player = ALL.getFirst();
        BlockPos at = pad.beacon();
        for (int i = 0; i < ALL.size(); i++) ALL.get(i).teleportTo(server.overworld(), at.getX() - 1.5 + i, at.getY() + 1, at.getZ() + 4.5, Set.of(), 180, 20);
        server.overworld().getBlockState(at).useWithoutItem(server.overworld(), player, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        LOG.info("apoc-ark voyage: called: {}", Ferries.visiting(GlobalPos.of(Level.OVERWORLD, at)).isPresent());
        return VoyageScenes::comesBack;
    }

    /** It comes; they get in. */
    private static Step comesBack(MinecraftServer server) {
        FerryFlight flight = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, pad.beacon())).orElseThrow();
        long now = server.overworld().getGameTime();
        if (now < flight.down() + 60) return current();
        BlockPos in = pad.beacon().above(2);
        Direction ahead = ALL.getFirst().getDirection();
        for (int i = 0; i < ALL.size(); i++) {
            Vec3 at = Vec3.atBottomCenterOf(in).add(Vec3.atLowerCornerOf(ahead.getNormal()).scale(1 - i * 0.9));
            ALL.get(i).teleportTo(server.overworld(), at.x, at.y, at.z, Set.of(), ahead.toYRot(), 0);
        }
        return VoyageScenes::leaves;
    }

    private static Step leaves(MinecraftServer server) {
        // Two seconds before it does.
        if (waited == 200) leaving = true;
        if (ALL.stream().allMatch(p -> p.level().dimension().equals(ArkDimension.key()))) {
            LOG.info("apoc-ark voyage: home after {}", waited);
            return s -> current();
        }
        if (waited == 600) LOG.info("apoc-ark voyage: not home: {}", ALL.stream().map(p -> p.level().dimension().location() + " " + p.position()).toList());
        return current();
    }
}
