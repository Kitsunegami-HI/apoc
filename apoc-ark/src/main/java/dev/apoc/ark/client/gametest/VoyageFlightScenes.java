package dev.apoc.ark.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.client.ArkSights;
import dev.apoc.ark.client.voyage.VoyageClient;
import dev.apoc.ark.client.voyage.VoyageHud;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.map.client.FarTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): a short voyage of the ark, at its true speed, photographed from the deck and over
 * the side as it counts down, sets off, sails, holds over its destination (the ground there held back on purpose),
 * and moors; and once from the ground, the silhouette going over ({@code ./gradlew :apoc-ark:runClient
 * -ParkScenes=voyage_flight}). A default world (seed 1); the ark sails 1200 blocks east of the world spawn, then
 * 1800 further at 30 blocks a second, photographed straight down from under the clouds every 15 seconds: the ground
 * must keep up, with no sky showing through it. Pictures go
 * to {@code screenshots/voyage_flight/}, each with the frame times before it and the server's tick time in the log;
 * the server's tick and the destination's preparation are logged every five seconds under way.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class VoyageFlightScenes {
    static final String MODE = "voyage_flight";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    /** How far east it sails; how long it counts down (shorter than the default, for the scene); at the default speed. */
    private static final int EAST = 1200, DEPART = 600;
    /** Then a fast voyage, to see the ground keep up: this far further east, at this speed (blocks a second). */
    private static final int FAST_EAST = 1800;
    private static final double FAST_SPEED = 30;
    /** Ticks to settle at a lookout before the picture; frames the times are taken over. */
    private static final int SETTLE = 50, FRAMES = 60;

    /** A lookout: aboard, relative to the hull's bottom middle; or on the ground, south of where the ark seems to be. */
    private enum Where { DECK, SIDE, DOWN, GROUND }

    /** A picture: when (the client's view of the voyage), from where, with the screen's line or without anything on it. */
    private record Shot(String name, Predicate<Double> when, Where where, boolean hud) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("01-departing-deck", t -> plan() != null && t >= plan().departs() - 400, Where.DECK, true),
            new Shot("02-departing-side", t -> true, Where.SIDE, false),
            new Shot("03-setting-off-deck", t -> plan() != null && t >= plan().departs() + 200, Where.DECK, true),
            new Shot("04-under-way-deck", t -> plan() != null && t >= plan().departs() + 1600, Where.DECK, true),
            new Shot("05-under-way-side", t -> true, Where.SIDE, false),
            new Shot("06-from-the-ground", t -> true, Where.GROUND, false),
            new Shot("07-holding-side", t -> plan() != null && plan().phase(t) == VoyagePlan.Phase.HOLDING && t >= plan().holdFrom() + 200, Where.SIDE, false),
            new Shot("08-holding-deck", t -> true, Where.DECK, true),
            new Shot("09-arriving-side", t -> plan() != null && plan().phase(t) == VoyagePlan.Phase.ARRIVING && t >= plan().spiralStart() + plan().spiralTicks() / 2,
                    Where.SIDE, false),
            new Shot("10-moored-side", t -> plan() == null, Where.SIDE, false),
            new Shot("11-moored-deck", t -> true, Where.DECK, true),
            new Shot("12-fast-15s-down", t -> fast(t, 300), Where.DOWN, false),
            new Shot("13-fast-30s-down", t -> fast(t, 600), Where.DOWN, false),
            new Shot("14-fast-45s-down", t -> fast(t, 900), Where.DOWN, false),
            new Shot("15-fast-60s-down", t -> fast(t, 1200), Where.DOWN, false));

    /** Whether the fast voyage has been under way for {@code ticks}. */
    private static boolean fast(double t, int ticks) {
        VoyagePlan p = plan();
        return p != null && p.speed() > 1 && t >= p.departs() + ticks;
    }

    private enum Stage { TITLE, LOADING, PREPARING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int index, settled, waited, logged;
    private static boolean sent, shoot, boarded;
    /** Ticks aboard before it is ordered off, at least: for the ground below to come. */
    private static final int WARM_UP = 900;
    private static volatile boolean ready, arrived;
    private static volatile @Nullable Vec3 eye;
    private static final long[] FRAME_NANOS = new long[FRAMES];
    private static int frameCount;
    private static long lastFrame;
    private static volatile long mspt;

    private VoyageFlightScenes() {}

    private static @Nullable VoyagePlan plan() {
        return VoyageClient.plan();
    }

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
                    // The home ground quickly; the voyage's at the default budget.
                    ArkConfig.overridePregen(new ArkConfig.Pregen(40, 0));
                    ArkConfig.overrideVoyage(new ArkConfig.Voyage(DEPART, ArkConfig.Voyage.DEFAULT.speed(), ArkConfig.Voyage.DEFAULT.minFlightTicks(),
                            ArkConfig.Voyage.DEFAULT.holdRadius()));
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    // Frame times as they are, not held to the screen's refresh.
                    MC.options.enableVsync().set(false);
                    MC.options.framerateLimit().set(260);
                    PodScenes.createWorld(MC, "apoc-ark-voyage-flight", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.level == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                LOG.info("apoc-ark voyage_flight: vanilla's clouds stream with the voyage: {}", Arrays.stream(LevelRenderer.class.getDeclaredMethods())
                        .anyMatch(m -> m.getName().contains("apoc_ark$clouds")));
                MinecraftServer server = MC.getSingleplayerServer();
                server.execute(() -> {
                    server.overworld().setDayTime(5000);
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                });
                stage = Stage.PREPARING;
            }
            case PREPARING -> {
                MinecraftServer server = MC.getSingleplayerServer();
                // Aboard at once, so the ground below (estimated beyond what is surveyed) has come by the time it sets off.
                if (!boarded) {
                    boarded = true;
                    server.execute(() -> board(server));
                }
                server.execute(() -> ready = LandingArea.current(server).filter(a -> LandingPregen.done(server, a) && !Camps.coming(a.centerX(), a.centerZ())).isPresent());
                waited++;
                if (!ready || waited < WARM_UP) return;
                server.execute(() -> order(server));
                stage = Stage.SHOOTING;
                waited = 0;
            }
            case SHOOTING -> shooting();
            default -> {}
        }
    }

    /** Aboard, and off it goes: the ground there held back (one chunk a second) until it has been seen holding. */
    private static void board(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ArkTravel.bringAboard(player, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
    }

    private static void order(MinecraftServer server) {
        ArkConfig.overridePregen(null);
        LandingPregen.busyForTests(true);
        LandingArea home = LandingArea.current(server).orElseThrow();
        Voyages.Order order = Voyages.start(server, home.centerX() + EAST, home.centerZ());
        LOG.info("apoc-ark voyage_flight: ordered from {} {}: {}", home.centerX(), home.centerZ(), order.plan().map(Object::toString).orElse(String.valueOf(order.refusal())));
    }

    /** Off again, fast, and further: the ground ahead must keep coming. */
    private static void orderFast(MinecraftServer server) {
        ArkConfig.overrideVoyage(new ArkConfig.Voyage(100, FAST_SPEED, 0, ArkConfig.Voyage.DEFAULT.holdRadius()));
        LandingArea home = LandingArea.current(server).orElseThrow();
        Voyages.Order order = Voyages.start(server, home.centerX() + FAST_EAST, home.centerZ());
        LOG.info("apoc-ark voyage_flight: fast, from {} {}: {}", home.centerX(), home.centerZ(), order.plan().map(Object::toString).orElse(String.valueOf(order.refusal())));
    }

    private static void shooting() {
        if (++logged % 100 == 0) {
            LOG.info("apoc-ark voyage_flight: the ground below: {} of 17 points within 300 blocks uncovered, {} pending nodes, {} quads last frame, shown afresh {} times; {}",
                    FarTerrain.uncoveredBelow(), FarTerrain.pendingNodes(), FarTerrain.lastQuads(), ArkSights.shows(), FarTerrain.meshStats());
        }
        Shot shot = SHOTS.get(index);
        MinecraftServer server = MC.getSingleplayerServer();
        double now = VoyageClient.time();
        if (!sent) {
            if (!shot.when().test(now)) return;
            sent = true;
            arrived = false;
            settled = 0;
            waited = 0;
            server.execute(() -> go(server, shot.where()));
            return;
        }
        Vec3 at = eye;
        boolean there = arrived && at != null && MC.player.getEyePosition().distanceToSqr(at) < 4
                && MC.level.dimension().equals(shot.where() == Where.GROUND ? server.overworld().dimension() : ArkDimension.key());
        if (!there) {
            // Sent again if the teleport was lost while the client settled in.
            if (++waited % 60 == 0) server.execute(() -> go(server, shot.where()));
            return;
        }
        MC.options.hideGui = !shot.hud();
        if (++settled >= SETTLE) shoot = true;
    }

    /** Takes the player to the lookout, facing what it looks at. */
    private static void go(MinecraftServer server, Where where) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ArkPlace place = ArkPlace.current(server).orElseThrow();
        ServerLevel level;
        Vec3 from, to;
        if (where == Where.GROUND) {
            level = server.overworld();
            VoyagePlan plan = Voyages.plan(server).orElseThrow();
            VoyagePlan.Point p = plan.at(Voyages.now(server));
            int x = Mth.floor(p.x()), z = Mth.floor(p.z()) + 160;
            level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            from = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 2.6, z + 0.5);
            to = new Vec3(p.x(), place.over().getY() - 20, p.z());
        } else {
            level = ArkDimension.level(server);
            Vec3 hull = Vec3.atBottomCenterOf(place.hull());
            // The deck is the hull's bottom layer. Over it near the rim (a little above the glass), between the arrivals hall
            // and the infirmary, looking out to the south-east; or out past the rim to the south, under vanilla's clouds (8
            // blocks under the deck: one right under the camera hides everything), looking down.
            from = hull.add(switch (where) {
                case DECK -> new Vec3(23, 4.6, 23);
                // Under the clouds too, to see the ground itself: any hole in it shows the sky.
                case DOWN -> new Vec3(0, -90, 58);
                default -> new Vec3(0, -10, 58);
            });
            to = hull.add(switch (where) {
                case DECK -> new Vec3(100, -45, 100);
                case DOWN -> new Vec3(0, -330, 58.5);
                default -> new Vec3(0, -330, 200);
            });
        }
        Vec3 d = to.subtract(from);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        if (player.level() != level) TravelPermit.grant(player, level.dimension(), 100, ApocArk.id("scenes"));
        player.teleportTo(level, from.x, from.y - player.getEyeHeight(), from.z, Set.of(), yaw, pitch);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        eye = from;
        arrived = true;
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        if (!ENABLED) return;
        long t = System.nanoTime();
        if (lastFrame != 0) FRAME_NANOS[frameCount++ % FRAMES] = t - lastFrame;
        lastFrame = t;
    }

    @SubscribeEvent
    static void framePost(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        shoot = false;
        Shot shot = SHOTS.get(index);
        long[] frames = Arrays.copyOf(FRAME_NANOS, Math.min(frameCount, FRAMES));
        double average = Arrays.stream(frames).average().orElse(0) / 1e6, worst = Arrays.stream(frames).max().orElse(0) / 1e6;
        VoyagePlan plan = plan();
        double now = VoyageClient.time();
        Component line = VoyageHud.line(0);
        LOG.info("apoc-ark voyage_flight {}: {} at {}; frames {} ms on average, {} ms at worst, over {}; the far view {} us ({} quads), the server's tick {} ms;"
                        + " the line \"{}\"", shot.name(), plan == null ? "moored" : plan.phase(now), ArkSights.place().map(p -> VoyageClient.over(p)).orElse(null),
                String.format("%.2f", average), String.format("%.2f", worst), frames.length, FarTerrain.lastMicros(), FarTerrain.lastQuads(),
                String.format("%.1f", mspt / 1e6), line == null ? "" : line.getString());
        Path dir = MC.gameDirectory.toPath().resolve("screenshots").resolve(MODE);
        try (NativeImage image = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            Files.createDirectories(dir);
            image.writeToFile(dir.resolve(shot.name() + ".png"));
        } catch (IOException e) {
            LOG.error("apoc-ark voyage_flight: could not save {}", shot.name(), e);
        }
        sent = false;
        if (shot.name().startsWith("08")) MC.getSingleplayerServer().execute(() -> LandingPregen.busyForTests(false));
        if (shot.name().startsWith("11")) MC.getSingleplayerServer().execute(() -> orderFast(MC.getSingleplayerServer()));
        // Back aboard from the ground at once, to follow the ground below all the way.
        if (shot.where() == Where.GROUND) MC.getSingleplayerServer().execute(() -> go(MC.getSingleplayerServer(), Where.DECK));
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-ark voyage_flight done: {} pictures in {}", SHOTS.size(), dir);
            MC.stop();
        }
    }

    /** Under way: the server's tick and how far the destination has got, every five seconds. */
    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        MinecraftServer server = event.getServer();
        mspt = server.getAverageTickTimeNanos();
        if (server.getTickCount() % 100 != 0) return;
        Voyages.plan(server).ifPresent(plan -> {
            LandingArea there = Voyages.destination(server).orElseThrow();
            String preparing = LandingPregen.progress().filter(p -> p.area().equals(there))
                    .map(p -> p.phase() + " " + (p.existing() + p.generated()) + "/" + p.total() + (p.paused() ? " (slowed)" : "")).orElse("ready");
            LOG.info("apoc-ark voyage_flight: {} {} blocks out; the destination {}; the server's tick {} ms", plan.phase(Voyages.now(server)),
                    Math.round(plan.remaining(Voyages.now(server))), preparing, String.format("%.2f", server.getAverageTickTimeNanos() / 1e6));
        });
    }
}
