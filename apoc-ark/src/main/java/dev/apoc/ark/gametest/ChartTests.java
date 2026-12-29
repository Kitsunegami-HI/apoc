package dev.apoc.ark.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.Machinery;
import dev.apoc.ark.battery.MainBattery;
import dev.apoc.ark.battery.ShipFeed;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.battery.SurfaceCamera;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.BridgeStation;
import dev.apoc.ark.chart.ChartPayloads;
import dev.apoc.ark.chart.ChartStructures;
import dev.apoc.ark.chart.ChartTables;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Fuel;
import dev.apoc.ark.voyage.Votes;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.VoyageVote;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSummary;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The chart table, the vote and the fuel (design doc: ark, voyages: chart, vote, pace). The nether stands in for the
 * ark, with the placeholder hull on it (the chart table on its bridge); the surface is the flat test overworld, the ark
 * anchored in the middle of a region far out, so the region east of it is one region's width away. Everyone online
 * counts in a vote, so each batch starts with nobody on the server but the players its test brings, and one vote runs
 * at a time, so each test has a batch of its own.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class ChartTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ROOM = "gametest/room";
    static final String REFUSALS = "apoc_ark.chart_refusals", MAJORITY = "apoc_ark.chart_majority", FLIGHT = "apoc_ark.chart_flight",
            STAY = "apoc_ark.chart_stay", FUEL = "apoc_ark.chart_fuel", SAVED = "apoc_ark.chart_saved", LISTS = "apoc_ark.chart_lists",
            RESTART = "apoc_ark.chart_restart", SHORT = "apoc_ark.chart_short", WHOLE = "apoc_ark.chart_whole";
    private static final int RADIUS = 64, PER_REGION = 4;
    /** Votes of 60 ticks, no wait after mooring, 4 fuel a region, two regions out each way. */
    private static final ArkConfig.Chart CHART = new ArkConfig.Chart(60, 0, PER_REGION, 2);
    /** Voyages that count down 400 ticks: none sets off unless the test waits for it. */
    private static final ArkConfig.Voyage SLOW = new ArkConfig.Voyage(400, 100, 0, 16);
    private static final int TIMEOUT = 6000;

    private ChartTests() {}

    // ---- Each batch: the nether is the ark, with its hull; nobody online, an empty tank, nothing kept from another voyage.

    private static void setUp(ServerLevel level, ArkConfig.Voyage voyage, ArkConfig.Chart chart) {
        MinecraftServer server = level.getServer();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        RandomSource random = RandomSource.create();
        int size = RegionPos.sizeBlocks();
        int rx = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000)), rz = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, rx * size + size / 2, rz * size + size / 2, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        ArkConfig.overrideVoyage(voyage);
        ArkConfig.overrideChart(chart);
        ArkVoyage.get(server).forget();
        ArkVoyage.get(server).setFuel(0);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    private static void tearDown(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkVoyage.get(server).forget();
        ArkVoyage.get(server).setFuel(0);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        ChartTables.corpsesForTests(null);
        ArkConfig.overrideChart(null);
        ArkConfig.overrideVoyage(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = "apoc_ark.watch_battery")
    public static void beforeBattery(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = "apoc_ark.watch_battery")
    public static void afterBattery(ServerLevel level) {
        tearDown(level);
    }

    @GameTest(template = ROOM, batch = "apoc_ark.watch_battery", timeoutTicks = TIMEOUT)
    public static void operateSeatedAndFireAtTheMooring(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = ArkDimension.level(server);
        BlockPos base = ArkConfig.ship().hullCenter();
        BlockPos chair = base.offset(-24, 2, -28), console = chair.north(), mount = base.offset(-22, 1, 22);
        List<ServerPlayer> crew = join(h, 2);
        ServerPlayer operator = aboard(h, crew.getFirst());
        ServerPlayer other = aboard(h, crew.getLast());
        operator.teleportTo(ark, chair.getX() + .5, chair.getY(), chair.getZ() + .5, 180, 25);
        other.teleportTo(ark, chair.getX() - 1, chair.getY(), chair.getZ() + .5, 180, 25);
        operator.setGameMode(GameType.SURVIVAL);
        h.assertTrue(WatchSeat.sit(operator, chair), "watch station not usable");
        h.assertFalse(WatchSeat.sit(other, chair), "two players occupied one watch chair");
        int charts = ChartTables.wholeChartsForTests();
        BlockHitResult hit = new BlockHitResult(console.getCenter(), Direction.UP, console, false);
        operator.gameMode.useItemOn(operator, ark, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(ChartTables.wholeChartsForTests() > charts && operator.isPassenger(), "seated watch could not operate the console");
        operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ArkItems.FUEL_CANISTER.get(), 9));
        operator.gameMode.useItemOn(operator, ark, operator.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(ShipFeed.read(server).fuel() == 9 && operator.isPassenger(), "seated refuel not reflected in readings");
        int hp = HullModules.get(server).condition(HullModule.POD_BAY);
        HullModules.set(server, HullModule.POD_BAY, 49);
        h.assertTrue(ShipFeed.read(server).bay() == 49 && ShipFeed.read(server).speed() == 0, "stale gauges");
        HullModules.set(server, HullModule.POD_BAY, hp);
        operator.stopRiding();
        operator.teleportTo(ark, mount.getX() + 1.8, mount.getY() + .25, mount.getZ() + .5, 90, 25);
        BlockPos back = mount.above();
        operator.gameMode.useItemOn(operator, ark, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(back.getCenter(), Direction.EAST, back, false));
        h.assertTrue(operator.getVehicle() instanceof WatchSeat seat && seat.gun(), "could not use the gunner's backrest");
        LandingArea area = LandingArea.current(server).orElseThrow();
        ShipFeed.Fire shot = new ShipFeed.Fire(mount, area, area.maxX(), area.minZ());
        var look = new SurfaceCamera.Look(mount, area, shot.x(), shot.z(), 7);
        h.assertFalse(SurfaceCamera.look(other, look), "non-gunner opened surface chunks");
        h.assertFalse(SurfaceCamera.look(operator, new SurfaceCamera.Look(mount, area, area.minX() - 1, shot.z(), 7)),
                "camera opened beyond the mooring");
        h.assertFalse(SurfaceCamera.look(operator, new SurfaceCamera.Look(mount,
                LandingArea.around(area.surface(), area.centerX() + 1, area.centerZ(), area.radius()), shot.x(), shot.z(), 7)),
                "camera accepted an old mooring");
        h.assertTrue(SurfaceCamera.look(operator, look) && SurfaceCamera.active(operator), "camera refused the edge of the area");
        h.assertFalse(SurfaceCamera.look(operator, look), "duplicate camera request bypassed throttle");
        h.assertFalse(MainBattery.fire(other, shot), "not the gunner");
        h.assertFalse(MainBattery.fire(operator, new ShipFeed.Fire(mount, area, area.maxX() + 1, area.centerZ())), "shot outside mooring");
        h.assertFalse(MainBattery.fire(operator, new ShipFeed.Fire(mount,
                LandingArea.around(area.surface(), area.centerX() + 1, area.centerZ(), area.radius()), area.centerX(), area.centerZ())), "stale anchor");
        ServerLevel surface = server.getLevel(area.surface());
        BlockPos ground = new BlockPos(shot.x(), 72, shot.z());
        surface.setBlockAndUpdate(ground, Blocks.GOLD_BLOCK.defaultBlockState());
        IronGolem target = new IronGolem(EntityType.IRON_GOLEM, surface);
        target.setPos(ground.getX() + .5, ground.getY() + 1, ground.getZ() + .5);
        target.setNoAi(true);
        surface.addFreshEntity(target);
        float health = target.getHealth();
        IronGolem inner = new IronGolem(EntityType.IRON_GOLEM, surface);
        IronGolem outer = new IronGolem(EntityType.IRON_GOLEM, surface);
        for (var guard : List.of(inner, outer)) {
            guard.setNoGravity(true);
            guard.setNoAi(true);
            guard.setPos(target.getX() - (guard == inner ? 12 : 17), target.getY(), target.getZ());
            // Over the edge of the target's chunk nothing holds theirs.
            surface.setChunkForced(guard.chunkPosition().x, guard.chunkPosition().z, true);
            surface.addFreshEntity(guard);
        }
        // Ticks go by here faster than chunks load, and what is in one that has not is not hurt.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(List.of(inner, outer).stream().allMatch(e -> surface.isPositionEntityTicking(e.blockPosition())), "those beside the target are not loaded yet")).thenExecute(() -> {
            h.assertTrue(MainBattery.fire(operator, shot), "corner shot refused");
            h.assertFalse(MainBattery.fire(operator, shot), "fired before reloading");
            operator.stopRiding();
        }).thenIdle(MainBattery.FLIGHT - 4).thenExecute(() -> {
            h.assertTrue(inner.getHealth() == health && target.getHealth() == health, "damage before arrival");
        }).thenIdle(65 - MainBattery.FLIGHT + 4).thenExecute(() -> {
            for (var guard : List.of(inner, outer)) surface.setChunkForced(guard.chunkPosition().x, guard.chunkPosition().z, false);
            h.assertTrue(inner.getHealth() < health && outer.getHealth() == health, "wrong blast radius at 12 / 17 blocks");
            inner.discard();
            outer.discard();
            h.assertFalse(SurfaceCamera.active(operator), "abandoned camera still holds a ticket");
            h.assertTrue(target.getHealth() < health, "shot did not hit a living target after the operator left");
            h.assertTrue(surface.getBlockState(ground).is(Blocks.GOLD_BLOCK), "battery destroyed blocks");
            target.discard();
        }).thenIdle(35).thenExecute(() -> {
            h.assertTrue(ark.getBlockEntity(mount) instanceof MachineEntity gun && gun.elapsed() == MachineEntity.CYCLE,
                    "the main battery failed to reload");
            ark.removeBlock(mount.west(8).above(2), false);
            h.assertFalse(ark.getBlockState(mount).is(Machinery.MAIN_GUN.get()), "barrel left its core behind");
        }).thenSucceed();
    }

    @BeforeBatch(batch = REFUSALS)
    public static void beforeRefusals(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = REFUSALS)
    public static void afterRefusals(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = MAJORITY)
    public static void beforeMajority(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = MAJORITY)
    public static void afterMajority(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = FLIGHT)
    public static void beforeFlight(ServerLevel level) {
        setUp(level, new ArkConfig.Voyage(40, 100, 0, 16), CHART);
    }

    @AfterBatch(batch = FLIGHT)
    public static void afterFlight(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = STAY)
    public static void beforeStay(ServerLevel level) {
        setUp(level, new ArkConfig.Voyage(20, 100, 0, 16), new ArkConfig.Chart(60, 200, PER_REGION, 2));
    }

    @AfterBatch(batch = STAY)
    public static void afterStay(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = FUEL)
    public static void beforeFuel(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = FUEL)
    public static void afterFuel(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = SAVED)
    public static void beforeSaved(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = SAVED)
    public static void afterSaved(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = RESTART)
    public static void beforeRestart(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = RESTART)
    public static void afterRestart(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = SHORT)
    public static void beforeShort(ServerLevel level) {
        setUp(level, new ArkConfig.Voyage(40, 100, 0, 16), CHART);
    }

    @AfterBatch(batch = SHORT)
    public static void afterShort(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = WHOLE)
    public static void beforeWhole(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = WHOLE)
    public static void afterWhole(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = LISTS)
    public static void beforeLists(ServerLevel level) {
        setUp(level, SLOW, CHART);
    }

    @AfterBatch(batch = LISTS)
    public static void afterLists(ServerLevel level) {
        tearDown(level);
    }

    // ---- Helpers.

    /** {@code count} players who join the server, survival, on the surface by the test. */
    private static List<ServerPlayer> join(GameTestHelper h, int count) {
        return IntStream.range(0, count).mapToObj(i -> TestPlayers.join(h.getLevel(), p -> {})).toList();
    }

    /** The region the ark is over, and the one {@code dx, dz} from it. */
    private static RegionPos home(MinecraftServer server) {
        return LandingArea.current(server).orElseThrow().region();
    }

    private static RegionPos from(MinecraftServer server, int dx, int dz) {
        return home(server).offset(dx, dz);
    }

    /** The key of a translated message, or what it says. */
    private static @Nullable String key(@Nullable Component message) {
        if (message == null) return null;
        return message.getContents() instanceof TranslatableContents t ? t.getKey() : message.getString();
    }

    private static Optional<VoyageVote> vote(MinecraftServer server) {
        return Votes.current(server);
    }

    private static int fuel(MinecraftServer server) {
        return ArkVoyage.get(server).fuel();
    }

    /** {@code player} comes aboard, to the arrivals hall, as extracting brings them. */
    private static ServerPlayer aboard(GameTestHelper h, ServerPlayer player) {
        ArkState.Spot arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow();
        h.assertTrue(ArkTravel.bringAboard(player, arrivals, ApocArk.id("gametest")), "could not come aboard");
        return player;
    }

    /** The chart table on the placeholder hull's bridge. */
    private static BlockPos table(MinecraftServer server) {
        ServerLevel ark = ArkDimension.level(server);
        BlockPos center = ArkConfig.ship().hullCenter();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-30, 0, -30), center.offset(30, 3, 30))) {
            if (ark.getBlockState(p).is(ArkBlocks.CHART_TABLE.get())) return p.immutable();
        }
        throw new IllegalStateException("the placeholder hull has no chart table");
    }

    // ---- The tests.

    /**
     * A voyage is refused when the tank cannot pay for it (the fuel it takes goes by the regions' widths crossed: one for
     * the region next door, two diagonally), off the chart, to where the ark is, and while another vote runs. An
     * operator's order goes through all the same and overtakes the vote.
     */
    @GameTest(template = ROOM, batch = REFUSALS, timeoutTicks = TIMEOUT)
    public static void proposalsAreRefusedWhenTheyMustBe(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        List<ServerPlayer> players = join(h, 2);
        ServerPlayer a = players.get(0), b = players.get(1);
        RegionPos east = from(server, 1, 0), diagonal = from(server, 1, 1);
        h.assertTrue("apoc_ark.vote.no_fuel".equals(key(Votes.refusal(server, east))), "not refused with an empty tank: " + key(Votes.refusal(server, east)));
        ArkVoyage.get(server).setFuel(PER_REGION - 1);
        h.assertTrue("apoc_ark.vote.no_fuel".equals(key(Votes.propose(a, east))), "proposed with too little fuel");
        h.assertTrue(vote(server).isEmpty(), "a vote started with too little fuel");
        ArkVoyage.get(server).setFuel(PER_REGION);
        h.assertTrue(Votes.refusal(server, east) == null, "refused with fuel enough: " + key(Votes.refusal(server, east)));
        h.assertTrue("apoc_ark.vote.no_fuel".equals(key(Votes.refusal(server, diagonal))), "a diagonal region costs no more than one next door");
        h.assertTrue("apoc_ark.vote.out_of_range".equals(key(Votes.refusal(server, from(server, 3, 0)))), "proposed off the chart");
        h.assertTrue("apoc_ark.voyage.already_there".equals(key(Votes.refusal(server, home(server)))), "proposed where the ark is");
        // A region as far off as an int goes: the difference from home wraps round in int, not in long.
        RegionPos wrapped = new RegionPos(home(server).x() + Integer.MIN_VALUE, home(server).z());
        h.assertTrue("apoc_ark.vote.out_of_range".equals(key(Votes.refusal(server, wrapped))), "a region whose distance wraps round is on the chart: "
                + key(Votes.refusal(server, wrapped)));
        h.assertTrue(Votes.propose(a, east) == null, "not proposed");
        h.assertTrue(vote(server).map(v -> v.fuel() == PER_REGION && v.ballot(a.getUUID()) == Boolean.TRUE).orElse(false),
                "the vote is " + vote(server) + ", not one for " + PER_REGION + " fuel with its proposer for it");
        h.assertTrue("apoc_ark.vote.running".equals(key(Votes.propose(b, from(server, 0, 1)))), "a second vote started beside the first");
        // The captain's order: no vote, and it overtakes the one running.
        h.assertTrue(Voyages.start(server, east.minBlockX() + 256, east.minBlockZ() + 256).plan().isPresent(), "the operator's order was refused");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(vote(server).isEmpty(), "the vote was not overtaken by the order"))
                .thenExecute(() -> {
                    h.assertTrue(ArkVoyage.get(server).fuelDue() == 0, "an operator's order is to burn fuel");
                    h.assertTrue("apoc_ark.voyage.already".equals(key(Votes.refusal(server, east))), "proposed while a voyage is planned");
                    h.assertTrue(Voyages.cancel(server), "the order was not called off");
                    h.assertTrue(fuel(server) == PER_REGION, "the tank changed: " + fuel(server));
                })
                .thenSucceed();
    }

    /**
     * Everyone online counts, and who has not voted counts against: with four online, two for is exactly half and fails,
     * and nothing sets off. A ballot can be changed; once everyone online has voted it is counted at once, three of four
     * for passes and the ark counts down to set off, its fuel not burnt yet. Ballots of those gone offline do not count.
     */
    @GameTest(template = ROOM, batch = MAJORITY, timeoutTicks = TIMEOUT)
    public static void nonVotersCountAgainstAndHalfIsNotEnough(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkVoyage.get(server).setFuel(100);
        List<ServerPlayer> players = join(h, 5);
        ServerPlayer a = players.get(0), b = players.get(1), c = players.get(2), d = players.get(3), gone = players.get(4);
        RegionPos east = from(server, 1, 0);
        AtomicReference<VoyageVote> first = new AtomicReference<>();
        h.assertTrue(Votes.propose(a, east) == null, "not proposed");
        h.assertTrue(Votes.vote(b, true).cast(), "b's ballot was not cast");
        h.assertTrue(Votes.vote(gone, true).cast(), "the ballot of the one about to go was not cast");
        TestPlayers.leave(gone);
        first.set(vote(server).orElseThrow());
        VoyageVote.Tally tally = first.get().tally(Votes.online(server));
        h.assertTrue(tally.yes() == 2 && tally.online() == 4 && tally.abstained() == 2, "the tally is " + tally);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(vote(server).isEmpty(), "the vote is still running"))
                .thenExecute(() -> {
                    h.assertTrue(Voyages.now(server) >= first.get().ends(), "counted before its time with votes still to come");
                    h.assertTrue(Voyages.plan(server).isEmpty(), "two of four for, exactly half, set the ark off");
                    h.assertTrue(Votes.propose(a, east) == null, "not proposed again");
                    h.assertTrue(Votes.vote(b, false).cast() && Votes.vote(b, true).cast(), "b could not change their ballot");
                    // A button from the first vote counts for no other.
                    Votes.Ballot stale = Votes.vote(c, true, OptionalInt.of(first.get().number()));
                    h.assertTrue(!stale.cast() && "apoc_ark.vote.over".equals(key(stale.reply())), "a ballot for the vote that is over counted");
                    h.assertTrue(vote(server).orElseThrow().ballot(c.getUUID()) == null, "the stale ballot was counted in the new vote");
                    h.assertTrue(vote(server).orElseThrow().number() != first.get().number(), "the second vote has the first one's number");
                    h.assertTrue(Votes.vote(c, true, OptionalInt.of(vote(server).orElseThrow().number())).cast(), "c's ballot was not cast");
                    h.assertTrue(vote(server).isPresent() && Voyages.plan(server).isEmpty(), "counted before everyone had voted");
                    h.assertTrue(Votes.vote(d, false).cast(), "d's ballot was not cast");
                    h.assertTrue(vote(server).isEmpty(), "not counted once everyone online had voted");
                    VoyagePlan plan = Voyages.plan(server).orElse(null);
                    h.assertTrue(plan != null, "three of four for did not set the ark off");
                    h.assertTrue(plan.phase(Voyages.now(server)) == VoyagePlan.Phase.DEPARTING, "it did not count down: " + plan.phase(Voyages.now(server)));
                    h.assertTrue(plan.toX() == east.minBlockX() + RegionPos.sizeBlocks() / 2 && plan.toZ() == east.minBlockZ() + RegionPos.sizeBlocks() / 2,
                            "bound for " + plan.toX() + " " + plan.toZ() + ", not the middle of the region voted for");
                    h.assertTrue(fuel(server) == 100 && ArkVoyage.get(server).fuelDue() == PER_REGION, "the fuel was burnt at the vote, or is not due: "
                            + fuel(server) + ", due " + ArkVoyage.get(server).fuelDue());
                    h.assertFalse(Votes.vote(a, true).cast(), "a ballot cast with no vote running");
                })
                .thenSucceed();
    }

    /**
     * Alone online, the proposer's own ballot passes it. Called off in the countdown, nothing was burnt, as nothing had
     * been paid; proposed again and set off, it burns its fuel then.
     */
    @GameTest(template = ROOM, batch = FLIGHT, timeoutTicks = TIMEOUT)
    public static void aPassedVoteCountsDownAndBurnsItsFuelAsItSetsOff(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkVoyage.get(server).setFuel(10);
        ServerPlayer a = join(h, 1).getFirst();
        RegionPos east = from(server, 1, 0);
        h.assertTrue(Votes.propose(a, east) == null, "not proposed");
        h.assertTrue(vote(server).isEmpty() && Voyages.plan(server).isPresent(), "alone online, the proposer's own ballot did not pass it");
        h.assertTrue(Voyages.cancel(server), "not called off in the countdown");
        h.assertTrue(fuel(server) == 10, "calling it off took fuel: " + fuel(server));
        h.assertTrue(Votes.propose(a, east) == null, "not proposed again");
        h.assertTrue(fuel(server) == 10, "fuel burnt before setting off");
        AtomicReference<String> early = new AtomicReference<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    if (!Voyages.underWay(server) && fuel(server) != 10 && early.get() == null) early.set(fuel(server) + " in the tank before setting off");
                    h.assertTrue(Voyages.underWay(server) && fuel(server) == 10 - PER_REGION, "not set off, or nothing burnt: " + fuel(server));
                })
                .thenExecute(() -> {
                    h.assertTrue(early.get() == null, "fuel burnt early: " + early.get());
                    h.assertTrue(ArkVoyage.get(server).fuelDue() == 0, "still due once paid");
                })
                .thenIdle(5)
                .thenExecute(() -> h.assertTrue(fuel(server) == 10 - PER_REGION, "burnt twice: " + fuel(server)))
                .thenSucceed();
    }

    /**
     * After mooring nobody proposes a voyage for the minimum stay, while the chart tells how long is left; an operator's
     * order does not wait. Once the stay is over, proposing works.
     */
    @GameTest(template = ROOM, batch = STAY, timeoutTicks = TIMEOUT)
    public static void afterMooringItStaysAWhile(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkVoyage.get(server).setFuel(100);
        ServerPlayer a = join(h, 1).getFirst();
        h.assertTrue(Voyages.stayLeft(server) == 0, "staying before it ever moored");
        RegionPos east = from(server, 1, 0);
        h.assertTrue(Voyages.start(server, east.minBlockX() + 256, east.minBlockZ() + 256).plan().isPresent(), "not ordered");
        AtomicReference<RegionPos> back = new AtomicReference<>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Voyages.plan(server).isEmpty(), "not moored"))
                .thenExecute(() -> {
                    back.set(from(server, -1, 0));
                    LandingArea here = LandingArea.current(server).orElseThrow();
                    ChartPayloads.ChartStatus moored = ChartTables.status(a, BlockPos.ZERO);
                    h.assertTrue(moored.anchorX() == here.centerX() && moored.anchorZ() == here.centerZ(),
                            "the chart's status has the anchor at " + moored.anchorX() + " " + moored.anchorZ() + ", not where it moored");
                    long left = Voyages.stayLeft(server);
                    h.assertTrue(left > 0 && left <= 200, "the stay left after mooring is " + left);
                    h.assertTrue("apoc_ark.vote.staying".equals(key(Votes.propose(a, back.get()))), "proposed during the stay");
                    ChartPayloads.ChartStatus status = ChartTables.status(a, BlockPos.ZERO);
                    h.assertTrue(status.stayLeft() > 0, "the chart does not tell of the stay");
                    h.assertTrue(Voyages.start(server, back.get().minBlockX() + 256, back.get().minBlockZ() + 256).plan().isPresent(),
                            "the operator's order waited for the stay");
                    h.assertTrue(Voyages.cancel(server), "the order was not called off");
                })
                .thenWaitUntil(() -> h.assertTrue(Voyages.stayLeft(server) == 0, "still staying"))
                .thenExecute(() -> {
                    Component refusal = Votes.propose(a, back.get());
                    h.assertTrue(refusal == null, "not proposed once the stay was over: " + key(refusal));
                })
                .thenSucceed();
    }

    /**
     * Fuel goes into the tank by being used on the chart table, the whole stack in hand, by anyone (here a survival
     * player who is no builder, on the hull); anything else used on it does not. Proposing goes only at a chart table.
     */
    @GameTest(template = ROOM, batch = FUEL, timeoutTicks = TIMEOUT)
    public static void fuelGoesInAtTheChartTable(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = ArkDimension.level(server);
        BlockPos core = table(server);
        h.assertTrue(ark.getBlockEntity(core) instanceof BridgeStation.Projector, "missing bridge projector");
        for (BlockPos p : BlockPos.betweenClosed(core.offset(-2, 0, -2), core.offset(2, 0, 2))) {
            h.assertTrue(BridgeStation.connected(ark, p), "unconnected panel at " + p);
        }
        BlockPos table = core.south(2);
        ServerPlayer player = aboard(h, join(h, 1).getFirst());
        player.teleportTo(ark, table.getX() + 0.5, table.getY(), table.getZ() + 1.5, 180, 30);
        player.setGameMode(GameType.SURVIVAL);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(table).add(0, 0.4, 0), Direction.UP, table, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 3));
        player.gameMode.useItemOn(player, ark, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(fuel(server) == 0 && player.getMainHandItem().getCount() == 3, "stone went into the tank");
        h.assertTrue(Fuel.each(new ItemStack(ArkItems.FUEL_CANISTER.get())) == 1, "a canister is not worth 1");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ArkItems.FUEL_CANISTER.get(), 5));
        player.gameMode.useItemOn(player, ark, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(fuel(server) == 5, "the tank holds " + fuel(server) + " after five canisters went in");
        h.assertTrue(player.getMainHandItem().isEmpty(), "the canisters are still in hand: " + player.getMainHandItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ArkItems.FUEL_CANISTER.get(), 2));
        player.gameMode.useItemOn(player, ark, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(fuel(server) == 7, "the tank does not add up: " + fuel(server));
        // Proposing: not from afar, then at the table.
        RegionPos east = from(server, 1, 0);
        player.teleportTo(ark, table.getX() + 0.5, table.getY(), table.getZ() + 20.5, 180, 0);
        ChartTables.propose(player, table, east.x(), east.z());
        h.assertTrue(vote(server).isEmpty() && Voyages.plan(server).isEmpty(), "proposed from far off the chart table");
        player.teleportTo(ark, table.getX() + 0.5, table.getY(), table.getZ() + 2.5, 180, 0);
        ChartTables.propose(player, table, east.x(), east.z());
        h.assertTrue(Voyages.plan(server).isPresent(), "not proposed at the chart table");
        h.succeed();
    }

    /** The tank, the vote running with its ballots, and where and when the ark moored are kept with the world. */
    @GameTest(template = ROOM, batch = SAVED, timeoutTicks = TIMEOUT)
    public static void theTankAndTheVoteAreKeptWithTheWorld(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkVoyage.get(server).setFuel(7);
        // Three online and two ballots: it runs on, waiting for the third.
        List<ServerPlayer> players = join(h, 3);
        h.assertTrue(Votes.propose(players.get(0), from(server, 0, -1)) == null, "not proposed");
        h.assertTrue(Votes.vote(players.get(1), false).cast(), "the ballot was not cast");
        VoyageVote before = vote(server).orElseThrow();
        ArkVoyage read = ArkVoyage.reloadForTests(server);
        h.assertTrue(ArkVoyage.get(server) == read, "the voyage data read back is not the world's");
        h.assertTrue(read.fuel() == 7, "read back, the tank holds " + read.fuel());
        h.assertTrue(read.vote().equals(Optional.of(before)), "read back, the vote is " + read.vote() + ", not " + before);
        h.assertTrue(read.vote().orElseThrow().ballot(players.get(1).getUUID()) == Boolean.FALSE, "read back, the ballot against is lost");
        h.succeed();
    }

    /**
     * A vote kept over a restart, with nobody online yet (the server just started): nobody has voted, but that is not
     * everyone online having voted, so it runs on to its time.
     */
    @GameTest(template = ROOM, batch = RESTART, timeoutTicks = TIMEOUT)
    public static void aVoteRunsOnWithNobodyOnline(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        h.assertTrue(server.getPlayerList().getPlayerCount() == 0, "someone is online");
        RegionPos east = from(server, 1, 0);
        ColumnPos to = Votes.destination(east);
        VoyageVote vote = VoyageVote.propose(41, UUID.randomUUID(), "gone", east.x(), east.z(), to.x(), to.z(), PER_REGION, Voyages.now(server), 300);
        ArkVoyage.get(server).voteForTests(vote);
        ArkVoyage.reloadForTests(server);
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> h.assertTrue(vote(server).equals(Optional.of(vote)), "the vote ended with nobody online: " + vote(server)))
                .thenWaitUntil(() -> h.assertTrue(vote(server).isEmpty(), "the vote outlived its time"))
                .thenExecute(() -> {
                    h.assertTrue(Voyages.now(server) >= vote.ends(), "counted before its time");
                    h.assertTrue(Voyages.plan(server).isEmpty(), "nobody for it, and the ark set off");
                })
                .thenSucceed();
    }

    /**
     * A vote passes even if the tank holds less than its fuel by then (only an operator takes fuel out): it sets off, and
     * setting off burns what there is.
     */
    @GameTest(template = ROOM, batch = SHORT, timeoutTicks = TIMEOUT)
    public static void aPassedVoteGoesWithTheFuelThereIs(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkVoyage.get(server).setFuel(PER_REGION);
        List<ServerPlayer> players = join(h, 2);
        h.assertTrue(Votes.propose(players.get(0), from(server, 1, 0)) == null, "not proposed");
        ArkVoyage.get(server).setFuel(1);
        h.assertTrue(Votes.vote(players.get(1), true).cast(), "the ballot was not cast");
        h.assertTrue(Voyages.plan(server).isPresent(), "a vote passed with less fuel in the tank than it takes did not set the ark off");
        h.assertTrue(ArkVoyage.get(server).fuelDue() == PER_REGION, "the voyage is due " + ArkVoyage.get(server).fuelDue());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Voyages.underWay(server) && fuel(server) == 0 && ArkVoyage.get(server).fuelDue() == 0,
                        "not set off burning what there was: " + fuel(server)))
                .thenSucceed();
    }

    /**
     * The server decides when a screen gets the whole chart again: not when it already has the one round where the ark
     * is, nor twice within a second however often it asks; once the ark is anchored elsewhere, yes.
     */
    @GameTest(template = ROOM, batch = WHOLE, timeoutTicks = TIMEOUT)
    public static void theServerDecidesWhenTheWholeChartGoesAgain(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = ArkDimension.level(server);
        BlockPos table = table(server);
        ServerPlayer player = aboard(h, join(h, 1).getFirst());
        player.teleportTo(ark, table.getX() + 0.5, table.getY(), table.getZ() + 2.5, 180, 30);
        int first = ChartTables.wholeChartsForTests();
        ChartTables.open(player, table);
        h.assertTrue(ChartTables.wholeChartsForTests() == first + 1, "using the table did not send the chart");
        for (int i = 0; i < 5; i++) ChartTables.ask(player, table, true);
        h.assertTrue(ChartTables.wholeChartsForTests() == first + 1, "a screen with the chart round the anchor got it again");
        LandingArea was = LandingArea.current(server).orElseThrow();
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, was.centerX() + 512, was.centerZ(), RADIUS));
        ChartTables.ask(player, table, true);
        h.assertTrue(ChartTables.wholeChartsForTests() == first + 1, "the chart went again within a second of the last");
        h.startSequence()
                .thenIdle(ChartTables.WHOLE_EVERY)
                .thenExecute(() -> {
                    ChartTables.ask(player, table, true);
                    h.assertTrue(ChartTables.wholeChartsForTests() == first + 2, "the ark anchored elsewhere, the chart did not go again");
                    ChartTables.ask(player, table, true);
                    h.assertTrue(ChartTables.wholeChartsForTests() == first + 2, "the new chart went twice");
                })
                .thenSucceed();
    }

    /**
     * The chart shows who is down on the surface (not those aboard, nor spectators), and whose corpses lie there: none
     * without apoc-raid, and what its query says with it (here a stand-in), only those on the surface.
     */
    @GameTest(template = ROOM, batch = LISTS, timeoutTicks = TIMEOUT)
    public static void theChartShowsWhoIsDownAndWhereCorpsesLie(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = ArkDimension.level(server);
        List<ServerPlayer> players = join(h, 3);
        ServerPlayer aboard = players.get(0), down = players.get(1), watching = players.get(2);
        aboard(h, aboard);
        down.teleportTo(server.overworld(), 1234.5, -60, -567.5, 0, 0);
        watching.teleportTo(server.overworld(), 1240.5, -60, -567.5, 0, 0);
        watching.setGameMode(GameType.SPECTATOR);
        List<ChartPayloads.Person> surface = ChartTables.onSurface(server, Level.OVERWORLD);
        h.assertTrue(surface.equals(List.of(new ChartPayloads.Person(down.getGameProfile().getName(), 1234, -568))),
                "the chart shows " + surface + " on the surface");
        h.assertFalse(ApocServices.present(CorpseQuery.KEY), "something provides corpses in apoc-ark's own test server");
        h.assertTrue(ChartTables.corpses(server, Level.OVERWORLD).isEmpty(), "corpses without apoc-raid");
        UUID owner = UUID.randomUUID();
        ChartTables.corpsesForTests(s -> List.of(
                new CorpseQuery.Corpse(UUID.randomUUID(), owner, "dead-player", GlobalPos.of(Level.OVERWORLD, new BlockPos(300, 64, -40))),
                new CorpseQuery.Corpse(UUID.randomUUID(), owner, "dead-player", GlobalPos.of(Level.NETHER, new BlockPos(5, 64, 5)))));
        List<ChartPayloads.Person> corpses = ChartTables.corpses(server, Level.OVERWORLD);
        h.assertTrue(corpses.equals(List.of(new ChartPayloads.Person("dead-player", 300, -40))), "the chart shows the corpses " + corpses);
        ChartPayloads.ChartStatus status = ChartTables.status(aboard, BlockPos.ZERO);
        h.assertTrue(status.surface().equals(surface) && status.corpses().equals(corpses), "the chart's status leaves them out: " + status);
        ChartTables.corpsesForTests(null);
        h.succeed();
    }

    /**
     * The chart names a town in the region its middle is in, once some of it near the middle has been surveyed; one nobody
     * has been near is not on it. It goes over the wire with its name.
     */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void theChartShowsTownsThatHaveBeenSurveyed(GameTestHelper h) {
        ServerLevel level = h.getLevel().getServer().overworld();
        RegionPos home = RegionPos.of(new ChunkPos(40_000, 40_000));
        ChunkPos seen = new ChunkPos(home.center(0)), unseen = new ChunkPos(home.offset(1, 0).center(0));
        Component name = Component.translatable("apoc_city.town.town", "Shiomi");
        ChunkPos corner = new ChunkPos(seen.x + 3, seen.z);
        level.getChunk(corner.x, corner.z);
        CompletableFuture<SurveyReport> surveyed = TerrainSummary.survey(level, corner, corner);
        BlockPos middle = seen.getMiddleBlockPosition(0);
        h.succeedWhen(() -> {
            h.assertTrue(surveyed.isDone(), "the chunk is still being surveyed");
            StandInTowns.with(List.of(new TownQuery.Town(seen, 150, name), new TownQuery.Town(unseen, 150, Component.literal("Nobody's"))), () -> {
                for (ChartPayloads.Region r : ChartTables.regions(level, home, 1)) {
                    List<ChartPayloads.Town> want = r.x() == home.x() && r.z() == home.z() ? List.of(new ChartPayloads.Town(name, middle.getX(), middle.getZ())) : List.of();
                    h.assertTrue(r.towns().equals(want), "region " + r.x() + " " + r.z() + " has the towns " + r.towns());
                    ByteBuf buf = Unpooled.buffer();
                    ChartPayloads.Region.STREAM_CODEC.encode(buf, r);
                    h.assertTrue(ChartPayloads.Region.STREAM_CODEC.decode(buf).equals(r), "a region comes out of the wire changed");
                }
            });
        });
    }

    /**
     * Structures are noted as the chunks they start in load, the middle of where each stands; those underground
     * ({@code #apoc_ark:not_charted}, a mineshaft here) are not, nor small ones ({@code unmarked}, an igloo), and of some
     * ({@code unnamed}, a swamp hut) only that something is there. The chart shows them only in a region surveyed.
     */
    @GameTest(template = ROOM)
    public static void structuresAreNotedAsTheirChunksLoad(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ChunkPos chunk = new ChunkPos(h.absolutePos(new BlockPos(1, 1, 1)));
        LevelChunk loaded = level.getChunk(chunk.x, chunk.z);
        Map<Structure, StructureStart> had = Map.copyOf(loaded.getAllStarts());
        Structure village = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        Structure mineshaft = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        Structure igloo = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.IGLOO), hut = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.SWAMP_HUT);
        DesertPyramidPiece piece = new DesertPyramidPiece(RandomSource.create(1), chunk.getMinBlockX(), chunk.getMinBlockZ());
        try {
            loaded.setStartForStructure(village, new StructureStart(village, chunk, 0, new PiecesContainer(List.of(piece))));
            loaded.setStartForStructure(mineshaft, new StructureStart(mineshaft, chunk, 0, new PiecesContainer(List.of(piece))));
            for (Structure s : List.of(igloo, hut)) loaded.setStartForStructure(s, new StructureStart(s, chunk, 0, new PiecesContainer(List.of(piece))));
            ChartStructures.loaded(level, loaded);
            List<ChartStructures.Mark> marks = ChartStructures.of(level).in(RegionPos.of(chunk));
            int x = (piece.getBoundingBox().minX() + piece.getBoundingBox().maxX()) / 2, z = (piece.getBoundingBox().minZ() + piece.getBoundingBox().maxZ()) / 2;
            h.assertTrue(marks.contains(new ChartStructures.Mark(BuiltinStructures.VILLAGE_PLAINS.location(), x, z)), "the village is not noted: " + marks);
            h.assertFalse(marks.stream().anyMatch(m -> m.structure().equals(BuiltinStructures.MINESHAFT.location())), "the mineshaft is noted: " + marks);
            h.assertFalse(marks.stream().anyMatch(m -> m.structure().equals(BuiltinStructures.IGLOO.location()) || m.structure().equals(BuiltinStructures.SWAMP_HUT.location())), "the igloo is noted, or the hut by its name: " + marks);
            h.assertTrue(marks.contains(new ChartStructures.Mark(ChartStructures.SOMETHING, x, z)), "nothing is noted where the hut is: " + marks);
            LOG.info("GameTest: structures noted in region {}: {}", RegionPos.of(chunk), marks);
        } finally {
            // Loaded again with none: what was noted there goes.
            loaded.setAllStarts(Map.of());
            ChartStructures.loaded(level, loaded);
            loaded.setAllStarts(had);
        }
        int x = (piece.getBoundingBox().minX() + piece.getBoundingBox().maxX()) / 2, z = (piece.getBoundingBox().minZ() + piece.getBoundingBox().maxZ()) / 2;
        h.assertFalse(ChartStructures.of(level).in(RegionPos.of(chunk)).contains(new ChartStructures.Mark(BuiltinStructures.VILLAGE_PLAINS.location(), x, z)),
                "the village stayed on the chart once it was gone");
        h.succeed();
    }
}
