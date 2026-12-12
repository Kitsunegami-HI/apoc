package dev.apoc.ark.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.service.ArkQuery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The ark's voyages (M3a). The nether stands in for the ark, with the placeholder hull on it; the surface is the flat
 * test overworld, the ark anchored over fresh ground far out, chosen afresh each run (the test world is kept). One
 * voyage goes at a time, so each test has a batch of its own. Ticks here run back to back while the ground is generated
 * on other threads, so the tests wait a little each tick ({@link #eachTick}), as {@code PregenTests} do.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class VoyageTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ROOM = "gametest/room";
    static final String FLIGHT = "apoc_ark.voyage_flight", CANCEL = "apoc_ark.voyage_cancel", RESTART = "apoc_ark.voyage_restart";
    private static final ResourceLocation CAMP = ApocArk.id("camp/placeholder_camp");
    /** The flat test world's grass, where a camp's floor lies. */
    private static final int GRASS = -61;
    /** A small landing area, 9 by 9 chunks: slowed right down, it takes long enough to prepare for the ark to hold. */
    private static final int RADIUS = 64;
    /** Quick voyages: off after 40 ticks, fast, at least 600 ticks under way, a small circle to hold on. */
    private static final ArkConfig.Voyage QUICK = new ArkConfig.Voyage(40, 100, 600, 16);
    private static final int TIMEOUT = 24_000;

    private VoyageTests() {}

    // ---- Each batch: the nether is the ark, with its hull; nothing kept from another voyage.

    private static void setUp(ServerLevel level, ArkConfig.Voyage voyage) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, 0, 0, RADIUS));
        ArkConfig.overridePregen(new ArkConfig.Pregen(8, 0));
        ArkConfig.overrideVoyage(voyage);
        ArkVoyage.get(server).forget();
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    private static void tearDown(ServerLevel level) {
        ArkVoyage.get(level.getServer()).forget();
        LandingPregen.busyForTests(false);
        ArkConfig.overrideVoyage(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = FLIGHT)
    public static void beforeFlight(ServerLevel level) {
        setUp(level, QUICK);
    }

    @AfterBatch(batch = FLIGHT)
    public static void afterFlight(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = CANCEL)
    public static void beforeCancel(ServerLevel level) {
        setUp(level, new ArkConfig.Voyage(400, 100, 0, 16));
    }

    @AfterBatch(batch = CANCEL)
    public static void afterCancel(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = RESTART)
    public static void beforeRestart(ServerLevel level) {
        setUp(level, QUICK);
    }

    @AfterBatch(batch = RESTART)
    public static void afterRestart(ServerLevel level) {
        tearDown(level);
    }

    /** Anchors the ark over ground nobody has been to ({@code withCamp}: with the placeholder camp under it); that landing area. */
    private static LandingArea overFreshGround(GameTestHelper h, boolean withCamp) {
        RandomSource random = RandomSource.create();
        int x = (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000));
        int z = (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000));
        ArkConfig.Ship ship = ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, x, z, RADIUS);
        ArkConfig.overrideShip(withCamp ? ship.withCamp(CAMP) : ship);
        return LandingArea.current(h.getLevel().getServer()).orElseThrow(() -> new IllegalStateException("no landing area"));
    }

    /** {@code check}, to wait on, after a wait of 5 ms: so each tick spent waiting takes at least that long. */
    private static Runnable eachTick(Runnable check) {
        return () -> {
            LockSupport.parkNanos(5_000_000);
            check.run();
        };
    }

    /** A player brought aboard from the ground, as extracting does: the arrivals hall's return point, a permit, a teleport. */
    private static ServerPlayer comeAboard(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        MinecraftServer server = player.server;
        Optional<GlobalPos> back = ArkQuery.get().returnPoint(player, ArkQuery.Return.EXTRACTED);
        h.assertTrue(back.isPresent() && back.get().dimension() == Level.NETHER, "no way back aboard: " + back);
        ArkState.Spot arrivals = ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow();
        h.assertTrue(ArkTravel.bringAboard(player, arrivals, ApocArk.id("gametest")), "could not come back aboard");
        return player;
    }

    private static boolean campAt(ServerLevel surface, int x, int z) {
        return surface.getBlockState(new BlockPos(x, GRASS, z)).is(Blocks.LIGHT_GRAY_CONCRETE);
    }

    private static Optional<VoyagePlan.Phase> phase(MinecraftServer server) {
        return Voyages.plan(server).map(p -> p.phase(Voyages.now(server)));
    }

    /**
     * Ordered, everyone is told and it counts down, still moored: going down works. Set off, nobody goes down, but
     * coming back aboard does. It reaches the destination before the ground there is ready (generation slowed right
     * down), and holds round it, moored where it was, until it is; then it moors there: the anchor, the ark's place and
     * the landing area are the destination's, a camp comes there, and the old camp stays.
     */
    @GameTest(template = ROOM, batch = FLIGHT, timeoutTicks = TIMEOUT)
    public static void aVoyageCountsDownFliesHoldsAndMoors(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel surface = server.overworld();
        LandingArea home = overFreshGround(h, true);
        int toX = home.centerX() + 700, toZ = home.centerZ() - 300;
        AtomicReference<VoyagePlan> ordered = new AtomicReference<>();
        AtomicReference<ServerPlayer> aboard = new AtomicReference<>();
        AtomicLong holding = new AtomicLong(-1), mspt = new AtomicLong();
        h.startSequence()
                .thenWaitUntil(eachTick(() -> h.assertTrue(campAt(surface, home.centerX(), home.centerZ()), "no camp under the ark yet")))
                .thenExecute(() -> {
                    LandingPregen.busyForTests(true);
                    Voyages.Order order = Voyages.start(server, toX, toZ);
                    h.assertTrue(order.plan().isPresent(), "not ordered: " + order.refusal());
                    VoyagePlan plan = order.plan().get();
                    ordered.set(plan);
                    h.assertTrue(plan.departs() - Voyages.now(server) == QUICK.departTicks(), "it sets off " + (plan.departs() - Voyages.now(server)) + " ticks on");
                    h.assertTrue(Voyages.told().equals(order.plan()), "clients were not told of the voyage");
                    h.assertTrue(Voyages.start(server, toX + 100, toZ).plan().isEmpty(), "a second voyage was ordered");
                    h.assertFalse(Voyages.underWay(server), "under way before setting off");
                    h.assertTrue(LandingPregen.target(server).equals(Voyages.destination(server)), "the destination is not being prepared");
                    ServerPlayer player = comeAboard(h);
                    aboard.set(player);
                    h.assertTrue(PodLaunches.refusal(player) == null, "nobody may go down while it counts down: " + PodLaunches.refusal(player));
                })
                .thenWaitUntil(() -> h.assertTrue(Voyages.underWay(server), "not set off"))
                .thenExecute(() -> {
                    ServerPlayer player = aboard.get();
                    h.assertTrue(Voyages.now(server) >= ordered.get().departs(), "set off before the countdown was over");
                    h.assertTrue(Component.translatable("apoc_ark.voyage.no_deploy").equals(PodLaunches.refusal(player)),
                            "going down is not refused for the voyage: " + PodLaunches.refusal(player));
                    h.assertFalse(PodLaunches.launchToCamp(player), "a pod went down under way");
                    h.assertFalse(PodLaunches.launching(player), "a refused pod is on its way");
                    // Coming back aboard works under way, wherever one is.
                    comeAboard(h);
                    h.assertTrue(LandingArea.current(server).equals(Optional.of(home)), "the anchor moved on setting off");
                    h.assertTrue(ArkQuery.get().anchorage(server).map(a -> a.pos().getX() == home.centerX() && a.pos().getZ() == home.centerZ()).orElse(false),
                            "the anchorage is not the old one under way: " + ArkQuery.get().anchorage(server));
                })
                .thenWaitUntil(eachTick(() -> h.assertTrue(phase(server).equals(Optional.of(VoyagePlan.Phase.HOLDING)), "not holding: " + phase(server))))
                .thenExecute(() -> {
                    holding.set(Voyages.now(server));
                    LandingArea there = Voyages.destination(server).orElseThrow();
                    h.assertTrue(Voyages.percent(server, there) < 100, "holding with the ground there ready");
                    h.assertTrue(Voyages.plan(server).orElseThrow().spiralStart() < 0, "set to moor before the ground there is ready");
                    h.assertTrue(LandingArea.current(server).equals(Optional.of(home)), "moved before mooring");
                    h.assertTrue(ArkPlace.current(server).orElseThrow().over().getX() == home.centerX(), "the ark's place moved before mooring");
                })
                // Holds for a while: still holding with the ground not ready.
                .thenExecuteAfter(100, () -> {
                    h.assertTrue(phase(server).equals(Optional.of(VoyagePlan.Phase.HOLDING)), "stopped holding: " + phase(server));
                    LandingPregen.busyForTests(false);
                })
                .thenWaitUntil(eachTick(() -> {
                    mspt.set(Math.max(mspt.get(), server.getAverageTickTimeNanos() / 1000));
                    h.assertTrue(Voyages.plan(server).isEmpty(), "not moored: " + phase(server));
                }))
                .thenExecute(() -> {
                    long now = Voyages.now(server);
                    LOG.info("GameTest: the voyage moored {} ticks after setting off, {} of them holding; average tick at most {} us meanwhile",
                            now - ordered.get().departs(), now - holding.get(), mspt.get());
                    h.assertTrue(now - ordered.get().departs() >= QUICK.minFlightTicks(), "moored sooner than the shortest voyage");
                    LandingArea there = LandingArea.current(server).orElseThrow();
                    h.assertTrue(there.centerX() == toX && there.centerZ() == toZ, "moored at " + there + ", not " + toX + " " + toZ);
                    h.assertTrue(LandingPregen.ready(server, there), "moored with the ground there not ready");
                    ArkPlace place = ArkPlace.current(server).orElseThrow();
                    h.assertTrue(place.over().getX() == toX && place.over().getZ() == toZ, "the ark is seen at " + place.over());
                    h.assertTrue(ArkQuery.get().anchorage(server).map(a -> a.pos().getX() == toX && a.pos().getZ() == toZ).orElse(false),
                            "the anchorage is " + ArkQuery.get().anchorage(server));
                    h.assertTrue(Voyages.told().isEmpty(), "clients were not told it moored");
                    h.assertTrue(PodLaunches.refusal(aboard.get()) == null, "going down is still refused once moored");
                    ArkConfig.Ship ship = ArkConfig.ship();
                    h.assertTrue(ArkVoyage.get(server).moored(ship).equals(Optional.of(new ColumnPos(toX, toZ))), "where it moored is not kept");
                    h.assertTrue(ArkVoyage.get(server).moored(ship.over(Level.OVERWORLD, toX, toZ + 1, RADIUS)).isEmpty(),
                            "where it moored still counts with another anchor in the config");
                })
                .thenWaitUntil(eachTick(() -> h.assertTrue(campAt(surface, toX, toZ), "no camp where it moored")))
                .thenExecute(() -> h.assertTrue(campAt(surface, home.centerX(), home.centerZ()), "the old camp is gone"))
                .thenSucceed();
    }

    /**
     * Called off while counting down, it stays where it is and prepares nothing elsewhere; once it has set off, it cannot
     * be. It cannot be sent where it is.
     */
    @GameTest(template = ROOM, batch = CANCEL, timeoutTicks = TIMEOUT)
    public static void calledOffOnlyBeforeSettingOff(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea home = overFreshGround(h, false);
        h.assertTrue(Voyages.start(server, home.centerX(), home.centerZ()).plan().isEmpty(), "sent where it already is");
        h.assertTrue(Voyages.start(server, home.centerX() + 2000, home.centerZ()).plan().isPresent(), "not ordered");
        h.assertTrue(Voyages.cancel(server), "not called off while counting down");
        h.assertTrue(Voyages.plan(server).isEmpty() && Voyages.told().isEmpty(), "still under way once called off");
        h.assertTrue(LandingArea.current(server).equals(Optional.of(home)), "moved when called off");
        h.assertTrue(LandingPregen.target(server).equals(Optional.of(home)), "still preparing the destination");
        h.assertFalse(Voyages.cancel(server), "called off a voyage that is not there");
        ArkConfig.overrideVoyage(new ArkConfig.Voyage(20, 100, 0, 16));
        h.assertTrue(Voyages.start(server, home.centerX() - 3000, home.centerZ()).plan().isPresent(), "not ordered again");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Voyages.underWay(server), "not set off"))
                .thenExecute(() -> {
                    h.assertFalse(Voyages.cancel(server), "called off once under way");
                    h.assertTrue(Voyages.plan(server).isPresent(), "gone once under way");
                })
                .thenSucceed();
    }

    /**
     * The voyage is kept with the world: saved and read back mid-flight (as a restart does, the preparation of the ground
     * there starting over), it goes on from where it was, on the same path, and moors where it was bound.
     */
    @GameTest(template = ROOM, batch = RESTART, timeoutTicks = TIMEOUT)
    public static void aRestartMidFlightGoesOnFromWhereItWas(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea home = overFreshGround(h, false);
        int toX = home.centerX() - 600, toZ = home.centerZ() + 500;
        h.assertTrue(Voyages.start(server, toX, toZ).plan().isPresent(), "not ordered");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(phase(server).equals(Optional.of(VoyagePlan.Phase.FLYING)) && Voyages.now(server) > Voyages.plan(server)
                        .orElseThrow().departs() + 20, "not flying: " + phase(server)))
                .thenExecute(() -> {
                    VoyagePlan before = Voyages.plan(server).orElseThrow();
                    VoyagePlan.Point was = before.at(Voyages.now(server));
                    ArkVoyage read = ArkVoyage.reloadForTests(server);
                    Voyages.restartedForTests();
                    LandingPregen.prepareAgain(server);
                    h.assertTrue(ArkVoyage.get(server) == read, "the voyage data read back is not the world's");
                    h.assertTrue(Voyages.plan(server).equals(Optional.of(before)), "read back, the voyage is " + Voyages.plan(server) + ", not " + before);
                    h.assertTrue(Voyages.plan(server).orElseThrow().at(Voyages.now(server)).equals(was), "read back, it is elsewhere");
                    h.assertTrue(LandingPregen.target(server).equals(Voyages.destination(server)), "the destination is not being prepared again");
                })
                .thenWaitUntil(eachTick(() -> h.assertTrue(Voyages.plan(server).isEmpty(), "not moored: " + phase(server))))
                .thenExecute(() -> {
                    LandingArea there = LandingArea.current(server).orElseThrow();
                    h.assertTrue(there.centerX() == toX && there.centerZ() == toZ, "moored at " + there);
                })
                .thenSucceed();
    }
}
