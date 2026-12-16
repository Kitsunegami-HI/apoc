package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.raid.ArkRaids;
import dev.apoc.ark.raid.Raider;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Air raids on the ark (design doc: ark, hull modules and air raids). The nether stands in for the ark, with the
 * placeholder hull on it, anchored over a region far out on the test overworld (no apoc-raid: every region is a calm
 * tier 1). Raids go by the whole world's clock and state, so every test has a batch of its own, with short times: full
 * pressure in 10 seconds, a 2-second warning, three raiders.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class AirRaidTests {
    private static final String ROOM = "gametest/room";
    private static final String PRESSURE = "apoc_ark.raid_pressure", WEARING = "apoc_ark.raid_wearing", DIVES = "apoc_ark.raid_dives",
            TIME_UP = "apoc_ark.raid_time_up", PUT_OFF = "apoc_ark.raid_put_off";
    private static final int RADIUS = 64;
    /** Full in 200 ticks, warning 40, raids of 1200 ticks with 3 raiders, 4 a dive, 6 a raid; wearing down every 40 ticks to 95. */
    private static final ArkConfig.Raids FAST = new ArkConfig.Raids(true, 200, 40, 40, 1200, 3, 3, 4, 6, 40, 95);

    private AirRaidTests() {}

    // ---- Each batch: the nether is the ark, with its hull; nobody online; calm, every module whole.

    /** The test server's view and simulation distances (0), put back after each batch: raiders must tick round the hull. */
    private static int view, simulation;

    private static void setUp(ServerLevel level, ArkConfig.Raids raids) {
        MinecraftServer server = level.getServer();
        view = server.getPlayerList().getViewDistance();
        simulation = server.getPlayerList().getSimulationDistance();
        server.getPlayerList().setViewDistance(8);
        server.getPlayerList().setSimulationDistance(8);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        RandomSource random = RandomSource.create();
        int size = RegionPos.sizeBlocks();
        int rx = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000)), rz = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, rx * size + size / 2, rz * size + size / 2, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        ArkConfig.overrideRaids(raids);
        ArkVoyage.get(server).forget();
        HullModules.get(server).resetForTests();
        ArkRaids.get(server).resetForTests(server);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    private static void tearDown(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkRaids.get(server).resetForTests(server);
        HullModules.get(server).resetForTests();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        server.getPlayerList().setSimulationDistance(simulation);
        server.getPlayerList().setViewDistance(view);
        ArkConfig.overrideRaids(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = PRESSURE)
    public static void beforePressure(ServerLevel level) {
        setUp(level, FAST);
    }

    @AfterBatch(batch = PRESSURE)
    public static void afterPressure(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = WEARING)
    public static void beforeWearing(ServerLevel level) {
        setUp(level, FAST);
    }

    @AfterBatch(batch = WEARING)
    public static void afterWearing(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = DIVES)
    public static void beforeDives(ServerLevel level) {
        setUp(level, FAST);
    }

    @AfterBatch(batch = DIVES)
    public static void afterDives(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = TIME_UP)
    public static void beforeTimeUp(ServerLevel level) {
        setUp(level, new ArkConfig.Raids(true, 200, 40, 40, 100, 3, 3, 4, 6, 40, 95));
    }

    @AfterBatch(batch = TIME_UP)
    public static void afterTimeUp(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = PUT_OFF)
    public static void beforePutOff(ServerLevel level) {
        setUp(level, new ArkConfig.Raids(true, 200, 60, 60, 1200, 3, 3, 4, 6, 0, 95));
    }

    @AfterBatch(batch = PUT_OFF)
    public static void afterPutOff(ServerLevel level) {
        tearDown(level);
    }

    // ---- Helpers.

    /** A survival player who joined, brought aboard to the arrivals hall. */
    private static ServerPlayer aboard(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        ArkState.Spot arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow();
        h.assertTrue(ArkTravel.bringAboard(player, arrivals, ApocArk.id("gametest")), "could not come aboard");
        return player;
    }

    private static List<Raider> raiders(MinecraftServer server) {
        return ArkRaids.get(server).alive(ArkDimension.level(server));
    }

    // ---- The tests.

    /**
     * How fast the pressure builds: 1 over a calm tier-1 region, a quarter more a tier, up to twice for miasma, half
     * again for depletion, twice in a surge.
     */
    @GameTest(template = ROOM, batch = PRESSURE)
    public static void thePressureBuildsFasterOverHarderGround(GameTestHelper h) {
        h.assertTrue(ArkRaids.rate(RegionQuery.Info.NEUTRAL) == 1, "a calm tier-1 region is not 1");
        RegionQuery.Info hard = new RegionQuery.Info(100, 100, 3, Optional.empty(), SurgePhase.CALM, false, 0);
        h.assertTrue(Math.abs(ArkRaids.rate(hard) - 1.5 * 2 * 1.5) < 1e-9, "tier 3, full miasma and depletion: " + ArkRaids.rate(hard));
        RegionQuery.Info surge = new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.WAVE, false, 0);
        h.assertTrue(ArkRaids.rate(surge) == 2, "a surge is not twice: " + ArkRaids.rate(surge));
        h.succeed();
    }

    /**
     * Moored, the pressure fills in its time; with somebody aboard a warning follows, then the raid: three raiders, the
     * pressure back to 0. Shot down, the raid is over. The state is kept with the world.
     */
    @GameTest(template = ROOM, batch = PRESSURE, timeoutTicks = 1200)
    public static void aFullPressureBringsAWarningThenARaid(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkRaids raids = ArkRaids.get(server);
        ServerPlayer player = aboard(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.WARNING, "no warning yet; pressure " + raids.pressure()))
                .thenExecute(() -> h.assertTrue(raids.pressure() >= FAST.pressureTicks(), "warned before the pressure was full"))
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.RAID, "no raid yet"))
                .thenExecute(() -> {
                    h.assertTrue(raids.pressure() == 0, "the pressure is not back to 0");
                    h.assertTrue(raids.raidersLeft() == 3, raids.raidersLeft() + " raiders, not 3");
                    CompoundTag saved = raids.save(new CompoundTag(), server.registryAccess());
                    ArkRaids loaded = ArkRaids.load(saved, server.registryAccess());
                    h.assertTrue(loaded.phase() == ArkRaids.Phase.RAID && loaded.number() == raids.number() && loaded.raidersLeft() == 3, "not kept: " + saved);
                })
                // The raid comes a second or so (in real time) after the player came aboard, before the chunks round them
                // have loaded; raiders put there are in the world but not yet to be found until those chunks come in.
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(raiders(server).size() == 3, "the raiders are not to be found: " + raiders(server).size())))
                .thenExecute(() -> {
                    raiders(server).getFirst().kill();
                    h.assertTrue(raids.raidersLeft() == 2, "a raider killed still counts: " + raids.raidersLeft());
                    raiders(server).forEach(r -> r.kill());
                })
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.CALM, "the raid did not end once shot down"))
                .thenExecute(() -> TestPlayers.leave(player))
                .thenSucceed();
    }

    /**
     * With nobody aboard a full pressure brings no raid: a module wears down a point at a time, never below the floor.
     * Somebody coming aboard brings the warning.
     */
    @GameTest(template = ROOM, batch = WEARING, timeoutTicks = 2400)
    public static void withNobodyAboardTheModulesWearDown(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkRaids raids = ArkRaids.get(server);
        HullModules modules = HullModules.get(server);
        raids.setPressure(FAST.pressureTicks());
        h.startSequence()
                .thenWaitUntil(() -> {
                    for (HullModule m : HullModule.values()) h.assertTrue(modules.condition(m) == 95, m + " is at " + modules.condition(m));
                })
                .thenExecuteAfter(100, () -> {
                    for (HullModule m : HullModule.values()) h.assertTrue(modules.condition(m) == 95, m + " wore below the floor");
                    h.assertTrue(raids.phase() == ArkRaids.Phase.CALM, "a raid came with nobody aboard");
                    aboard(h);
                })
                .thenWaitUntil(() -> h.assertTrue(raids.phase() != ArkRaids.Phase.CALM, "no warning once somebody came aboard"))
                .thenSucceed();
    }

    /**
     * A dive takes its damage off the module it hits, up to the raid's limit for each module; outside a raid nothing.
     * The raiders dive at the modules by themselves, and one that belongs to no raid does not join.
     */
    @GameTest(template = ROOM, batch = DIVES, timeoutTicks = 2400)
    public static void divesTakeTheirDamageUpToTheLimit(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkRaids raids = ArkRaids.get(server);
        HullModules modules = HullModules.get(server);
        ServerLevel ark = ArkDimension.level(server);
        ServerPlayer player = aboard(h);
        h.startSequence()
                // The hull's chunks load round the player first.
                .thenWaitUntil(() -> h.assertTrue(ArkRaids.target(ark, HullModule.POD_BAY).isPresent() && ArkRaids.target(ark, HullModule.ENGINE).isPresent()
                        && ArkRaids.target(ark, HullModule.INFIRMARY).isPresent(), "the hull is not loaded yet"))
                .thenExecute(() -> {
                    Vec3 roof = ArkRaids.target(ark, HullModule.POD_BAY).orElseThrow();
                    ArkRaids.strike(ark, HullModule.POD_BAY, roof);
                    h.assertTrue(modules.condition(HullModule.POD_BAY) == HullModules.FULL, "a strike outside a raid did damage");
                    raids.start(server);
                    // A raider made by hand is no raid's: it does not join.
                    Raider stray = ArkRaids.RAIDER.get().create(ark);
                    stray.moveTo(roof.x, roof.y + 10, roof.z);
                    h.assertFalse(ark.addFreshEntity(stray), "a raider of no raid joined");
                    h.assertTrue(raids.phase() == ArkRaids.Phase.RAID, "no raid");
                    ArkRaids.strike(ark, HullModule.POD_BAY, roof);
                    ArkRaids.strike(ark, HullModule.POD_BAY, roof);
                    ArkRaids.strike(ark, HullModule.POD_BAY, roof);
                    h.assertTrue(modules.condition(HullModule.POD_BAY) == 94, "the pod bay is at " + modules.condition(HullModule.POD_BAY) + ", not 100 - 6");
                    h.assertFalse(ArkRaids.mayStrike(server, HullModule.POD_BAY), "the raid may still damage the pod bay past its limit");
                })
                .thenWaitUntil(() -> h.assertTrue(modules.condition(HullModule.ENGINE) < HullModules.FULL
                        || modules.condition(HullModule.INFIRMARY) < HullModules.FULL, "no raider has dived at the engine or the infirmary yet"))
                .thenExecute(() -> {
                    raids.end(server, null);
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /** A raid lasts its time at most: the raiders still alive then fly off. */
    @GameTest(template = ROOM, batch = TIME_UP, timeoutTicks = 600)
    public static void aRaidEndsWhenItsTimeIsUp(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkRaids raids = ArkRaids.get(server);
        ServerPlayer player = aboard(h);
        h.startSequence()
                .thenExecuteAfter(20, () -> {
                    raids.start(server);
                    h.assertTrue(raids.raidersLeft() == 3, raids.raidersLeft() + " raiders, not 3");
                })
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.CALM, "the raid is still on"))
                .thenExecute(() -> {
                    h.assertTrue(raiders(server).isEmpty() && raids.raidersLeft() == 0, "raiders stayed once the raid was over");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /** Nobody aboard when the warning runs out: the raid waits, the pressure still full, no raiders. */
    @GameTest(template = ROOM, batch = PUT_OFF, timeoutTicks = 600)
    public static void withNobodyAboardTheRaidWaits(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkRaids raids = ArkRaids.get(server);
        ServerPlayer player = aboard(h);
        int before = raids.number();
        raids.setPressure(200);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.WARNING, "no warning"))
                .thenExecute(() -> TestPlayers.leave(player))
                .thenWaitUntil(() -> h.assertTrue(raids.phase() == ArkRaids.Phase.CALM, "still warning"))
                .thenExecute(() -> {
                    h.assertTrue(raids.number() == before && raiders(server).isEmpty(), "a raid came with nobody aboard");
                    h.assertTrue(raids.pressure() >= 200, "the pressure went down: " + raids.pressure());
                })
                .thenSucceed();
    }
}
