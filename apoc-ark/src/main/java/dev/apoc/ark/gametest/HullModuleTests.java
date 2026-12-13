package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.ship.HullPayloads;
import dev.apoc.ark.ship.HullRepairs;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Votes;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The ark's modules (design doc: ark, hull modules and air raids): their condition, what each takes away when it is out
 * of action, and repairing them at the repair station. The nether stands in for the ark, with the placeholder hull on
 * it (the repair station on its bridge); the surface is the flat test overworld, the ark anchored in the middle of a
 * region far out. The modules' condition is the whole world's, so every test has a batch of its own and puts every
 * module back to whole after it. Without apoc-trade there is no money, so a repair costs its iron.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class HullModuleTests {
    private static final String ROOM = "gametest/room";
    private static final String ENGINE = "apoc_ark.modules_engine", REPAIR = "apoc_ark.modules_repair", INFIRMARY = "apoc_ark.modules_infirmary",
            POD_BAY = "apoc_ark.modules_pod_bay";
    private static final int RADIUS = 64, PER_REGION = 4, TIMEOUT = 2000;
    /** Votes of 60 ticks, no wait after mooring, 4 fuel a region, two regions out each way. */
    private static final ArkConfig.Chart CHART = new ArkConfig.Chart(60, 0, PER_REGION, 2);
    /** Voyages that count down 400 ticks: none sets off unless the test waits for it. */
    private static final ArkConfig.Voyage SLOW = new ArkConfig.Voyage(400, 100, 0, 16);

    private HullModuleTests() {}

    // ---- Each batch: the nether is the ark, with its hull; nobody online; every module whole.

    private static void setUp(ServerLevel level) {
        MinecraftServer server = level.getServer();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        RandomSource random = RandomSource.create();
        int size = RegionPos.sizeBlocks();
        int rx = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000)), rz = (random.nextBoolean() ? 1 : -1) * (5_000 + random.nextInt(30_000));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, rx * size + size / 2, rz * size + size / 2, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        ArkConfig.overrideVoyage(SLOW);
        ArkConfig.overrideChart(CHART);
        ArkConfig.overrideModules(ArkConfig.Modules.DEFAULT);
        ArkVoyage.get(server).forget();
        ArkVoyage.get(server).setFuel(0);
        HullModules.get(server).resetForTests();
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    private static void tearDown(ServerLevel level) {
        MinecraftServer server = level.getServer();
        HullModules.get(server).resetForTests();
        ArkVoyage.get(server).forget();
        ArkVoyage.get(server).setFuel(0);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) server.getPlayerList().remove(p);
        ArkConfig.overrideModules(null);
        ArkConfig.overrideChart(null);
        ArkConfig.overrideVoyage(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = ENGINE)
    public static void beforeEngine(ServerLevel level) {
        setUp(level);
    }

    @AfterBatch(batch = ENGINE)
    public static void afterEngine(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = REPAIR)
    public static void beforeRepair(ServerLevel level) {
        setUp(level);
    }

    @AfterBatch(batch = REPAIR)
    public static void afterRepair(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = INFIRMARY)
    public static void beforeInfirmary(ServerLevel level) {
        setUp(level);
    }

    @AfterBatch(batch = INFIRMARY)
    public static void afterInfirmary(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = POD_BAY)
    public static void beforePodBay(ServerLevel level) {
        setUp(level);
    }

    @AfterBatch(batch = POD_BAY)
    public static void afterPodBay(ServerLevel level) {
        tearDown(level);
    }

    // ---- Helpers.

    /** The key of a translated message, or what it says. */
    private static @Nullable String key(@Nullable Component message) {
        if (message == null) return null;
        return message.getContents() instanceof TranslatableContents t ? t.getKey() : message.getString();
    }

    /** A survival player who joined, brought aboard to the arrivals hall. */
    private static ServerPlayer aboard(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        ArkState.Spot arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow();
        h.assertTrue(ArkTravel.bringAboard(player, arrivals, ApocArk.id("gametest")), "could not come aboard");
        return player;
    }

    /** The first block in the hull's box that {@code test} picks. */
    private static BlockPos find(MinecraftServer server, java.util.function.Predicate<BlockState> test) {
        ServerLevel ark = ArkDimension.level(server);
        BoundingBox box = ArkState.get(server).box().orElseThrow();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (test.test(ark.getBlockState(p))) return p.immutable();
        }
        throw new IllegalStateException("the placeholder hull has no such block");
    }

    private static int iron(ServerPlayer player) {
        return player.getInventory().countItem(Items.IRON_INGOT);
    }

    // ---- The tests.

    /**
     * A new world's modules are whole and available. Damaged (below 70) the engine still works; out of action (below 40)
     * no voyage is proposed or ordered, not even by an operator; one ordered before goes on. Repaired to 40 it sails again.
     */
    @GameTest(template = ROOM, batch = ENGINE, timeoutTicks = TIMEOUT)
    public static void anEngineOutOfActionSailsNowhere(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        HullModules modules = HullModules.get(server);
        for (HullModule m : HullModule.values()) {
            h.assertTrue(modules.condition(m) == HullModules.FULL && modules.state(m) == HullModules.State.INTACT, m + " is not whole in a new world");
            h.assertTrue(ArkQuery.get().moduleAvailable(server, m.id()), m + " is not available");
        }
        ServerPlayer player = aboard(h);
        RegionPos east = LandingArea.current(server).orElseThrow().region().offset(1, 0);
        ArkVoyage.get(server).setFuel(PER_REGION);
        h.assertTrue(HullModules.change(server, HullModule.ENGINE, -31, null) == 69, "the engine is not at 69");
        h.assertTrue(modules.state(HullModule.ENGINE) == HullModules.State.DAMAGED, "the engine at 69 is not damaged");
        h.assertTrue(Votes.refusal(server, east) == null, "a damaged engine refused a voyage: " + key(Votes.refusal(server, east)));
        HullModules.change(server, HullModule.ENGINE, -30, null);
        h.assertTrue(modules.state(HullModule.ENGINE) == HullModules.State.DOWN, "the engine at 39 is not out of action");
        h.assertFalse(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.ENGINE), "an engine out of action is available");
        h.assertTrue("apoc_ark.module.engine_down".equals(key(Votes.refusal(server, east))), "not refused for the engine: " + key(Votes.refusal(server, east)));
        h.assertTrue("apoc_ark.module.engine_down".equals(key(Votes.propose(player, east))), "proposed with the engine out of action");
        Voyages.Order order = Voyages.start(server, east.minBlockX() + 256, east.minBlockZ() + 256);
        h.assertTrue(order.plan().isEmpty() && "apoc_ark.module.engine_down".equals(key(order.refusal())),
                "an operator sailed with the engine out of action: " + key(order.refusal()));
        HullModules.set(server, HullModule.ENGINE, 40);
        h.assertTrue(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.ENGINE), "the engine at 40 is not available");
        h.assertTrue(Voyages.start(server, east.minBlockX() + 256, east.minBlockZ() + 256).plan().isPresent(), "the engine at 40 sailed nowhere");
        // One ordered already goes on when the engine goes out of action.
        HullModules.set(server, HullModule.ENGINE, 0);
        h.assertTrue(Voyages.plan(server).isPresent(), "the voyage ordered was called off when the engine went down");
        h.assertTrue(Voyages.cancel(server), "the voyage was not called off");
        h.assertTrue(HullModules.set(server, HullModule.ENGINE, 150) == HullModules.FULL && HullModules.set(server, HullModule.ENGINE, -5) == 0,
                "a condition went past 0 or 100");
        // The thresholds are taken as written, even out of order: out of action below 40, whatever "damaged" says.
        ArkConfig.overrideModules(new ArkConfig.Modules(30, 40));
        try {
            h.assertTrue(HullModules.state(35, ArkConfig.modules()) == HullModules.State.DOWN, "35 is not out of action below 40");
        } finally {
            ArkConfig.overrideModules(ArkConfig.Modules.DEFAULT);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    /**
     * Repairing costs its price each time (iron, with no money) and gives back its step, the last one less for the same
     * price; refused when it cannot be paid or the module is whole, and then nothing is taken. Every point counts for
     * the one who paid, on the board; the station refuses someone far from it and a module the ark does not have. The
     * condition and the board are kept with the world.
     */
    @GameTest(template = ROOM, batch = REPAIR, timeoutTicks = TIMEOUT)
    public static void repairsArePaidForAndCounted(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        HullModules modules = HullModules.get(server);
        HullModule infirmary = HullModule.INFIRMARY;
        HullModules.set(server, infirmary, 30);
        h.assertFalse(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.INFIRMARY), "the infirmary at 30 is available");
        ServerPlayer player = aboard(h);
        player.getInventory().add(new ItemStack(Items.IRON_INGOT, 5));
        h.assertTrue(HullRepairs.repair(player, infirmary).isEmpty(), "the repair was refused");
        h.assertTrue(modules.condition(infirmary) == 35 && iron(player) == 2, "after a repair: " + modules.condition(infirmary) + ", " + iron(player) + " iron");
        Optional<Component> poor = HullRepairs.repair(player, infirmary);
        h.assertTrue(poor.isPresent() && "apoc_ark.repair.cannot_pay".equals(key(poor.get())), "repaired with too little iron: " + poor.map(HullModuleTests::key));
        h.assertTrue(modules.condition(infirmary) == 35 && iron(player) == 2, "a refused repair changed something");
        player.getInventory().add(new ItemStack(Items.IRON_INGOT, 64));
        h.assertTrue(HullRepairs.repair(player, infirmary).isEmpty(), "the second repair was refused");
        h.assertTrue(modules.condition(infirmary) == 40 && ArkQuery.get().moduleAvailable(server, ArkQueryImpl.INFIRMARY), "the infirmary at 40 does not work");
        HullModules.set(server, infirmary, 98);
        int before = iron(player);
        h.assertTrue(HullRepairs.repair(player, infirmary).isEmpty() && modules.condition(infirmary) == HullModules.FULL && iron(player) == before - 3,
                "the last repair: " + modules.condition(infirmary) + ", " + (before - iron(player)) + " iron");
        Optional<Component> whole = HullRepairs.repair(player, infirmary);
        h.assertTrue(whole.isPresent() && "apoc_ark.repair.whole".equals(key(whole.get())) && iron(player) == before - 3, "a whole module was repaired");
        h.assertTrue(modules.contributed(player.getUUID()) == 12, "the board counts " + modules.contributed(player.getUUID()) + " points, not 12");

        // At the station: near it, it works and answers; far from it, or for a module the ark does not have, not.
        BlockPos station = find(server, s -> s.is(ArkBlocks.REPAIR_STATION.get()));
        HullModules.set(server, HullModule.POD_BAY, 50);
        Optional<Component> far = HullRepairs.act(player, station, HullModule.POD_BAY.serializedName());
        h.assertTrue(far.isPresent() && "apoc_ark.repair.too_far".equals(key(far.get())), "repaired from afar: " + far.map(HullModuleTests::key));
        ServerLevel ark = ArkDimension.level(server);
        BlockPos stand = station.east();
        player.teleportTo(ark, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, Set.of(), 0, 0);
        h.assertTrue(HullRepairs.act(player, station, HullModule.POD_BAY.serializedName()).isEmpty(), "not repaired at the station");
        h.assertTrue(modules.condition(HullModule.POD_BAY) == 55, "the pod bay is at " + modules.condition(HullModule.POD_BAY));
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        Optional<Component> spectating = HullRepairs.act(player, station, HullModule.POD_BAY.serializedName());
        h.assertTrue(spectating.isPresent() && modules.condition(HullModule.POD_BAY) == 55, "a spectator repaired the pod bay");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Optional<Component> none = HullRepairs.act(player, station, "bridge");
        h.assertTrue(none.isPresent() && "apoc_ark.repair.no_module".equals(key(none.get())), "repaired a module the ark does not have");
        HullPayloads.RepairView view = HullRepairs.view(player, station, false);
        h.assertTrue(view.rows().size() == HullModule.values().length && view.rows().get(1).condition() == 55 && view.rows().get(1).step() == 5
                && view.rows().get(1).canPay() && view.mine() == 17 && view.board().size() == 1 && view.board().getFirst().points() == 17,
                "the station shows " + view);

        // Kept with the world.
        CompoundTag saved = modules.save(new CompoundTag(), server.registryAccess());
        HullModules loaded = HullModules.load(saved, server.registryAccess());
        h.assertTrue(loaded.condition(HullModule.POD_BAY) == 55 && loaded.condition(infirmary) == HullModules.FULL && loaded.contributed(player.getUUID()) == 17
                && loaded.board().getFirst().name().equals(player.getGameProfile().getName()), "not kept: " + saved);
        TestPlayers.leave(player);
        h.succeed();
    }

    /**
     * The infirmary out of action takes nobody in: a respawn point there is not respawned at (the arrivals hall instead)
     * but kept, casualties come back to the arrivals hall. Its beds still set a respawn point (refusing it would lose the
     * one respawning copies over). Working again, it takes players in.
     */
    @GameTest(template = ROOM, batch = INFIRMARY, timeoutTicks = TIMEOUT)
    public static void anInfirmaryOutOfActionTakesNobodyIn(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkState state = ArkState.get(server);
        BoundingBox infirmary = state.infirmary().orElseThrow();
        BlockPos bed = find(server, s -> s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD);
        h.assertTrue(infirmary.isInside(bed), "the bed found is not in the infirmary");
        Level ark = ArkDimension.level(server);
        ServerPlayer player = aboard(h);
        HullModules.set(server, HullModule.INFIRMARY, 10);
        player.setRespawnPosition(ark.dimension(), bed, 0, false, false);
        h.assertTrue(bed.equals(player.getRespawnPosition()), "an infirmary out of action refused its bed's respawn point");
        ServerPlayer casualty = player;
        h.assertTrue(ArkQueryImpl.spot(server, ArkQuery.Return.CASUALTY).map(s -> s.pos().equals(state.spot(ArkPoint.ARRIVALS).orElseThrow().pos())).orElse(false),
                "casualties are not brought to the arrivals hall");
        HullModules.set(server, HullModule.INFIRMARY, HullModules.FULL);
        // Beds do not work in the nether, the stand-in ark, so vanilla respawns nobody at one: a respawn point forced on
        // the air over the bed, still in the infirmary, stands in for it.
        BlockPos point = bed.above();
        h.assertTrue(infirmary.isInside(point), "the air over the bed is not in the infirmary");
        player.setRespawnPosition(ark.dimension(), point, 0, true, false);
        HullModules.set(server, HullModule.INFIRMARY, 0);
        ServerPlayer back = server.getPlayerList().respawn(casualty, false, Entity.RemovalReason.KILLED);
        BlockPos arrivals = state.spot(ArkPoint.ARRIVALS).orElseThrow().pos();
        h.assertTrue(back.level().dimension().equals(ark.dimension()) && back.blockPosition().equals(arrivals),
                "with the infirmary down a player with a respawn point there came back at " + back.blockPosition() + " in "
                        + back.level().dimension().location());
        h.assertTrue(point.equals(back.getRespawnPosition()), "the player lost their respawn point in the infirmary");
        HullModules.set(server, HullModule.INFIRMARY, HullModules.FULL);
        ServerPlayer again = server.getPlayerList().respawn(back, false, Entity.RemovalReason.KILLED);
        h.assertTrue(again.level().dimension().equals(ark.dimension()) && again.blockPosition().equals(point),
                "with the infirmary working the player did not come back at their respawn point there: " + again.blockPosition());
        TestPlayers.leave(again);
        h.succeed();
    }

    /** The pod bay out of action: it is not available, so standard pods are refused (the ferry's half is FerryBerthTests'). */
    @GameTest(template = ROOM, batch = POD_BAY, timeoutTicks = TIMEOUT)
    public static void aPodBayOutOfActionIsNotAvailable(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        HullModules.set(server, HullModule.POD_BAY, 39);
        h.assertFalse(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.POD_BAY), "a pod bay at 39 is available");
        h.assertTrue(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.INFIRMARY) && ArkQuery.get().moduleAvailable(server, ArkQueryImpl.ENGINE),
                "the other modules went down with the pod bay");
        HullModules.set(server, HullModule.POD_BAY, 40);
        h.assertTrue(ArkQuery.get().moduleAvailable(server, ArkQueryImpl.POD_BAY), "a pod bay at 40 is not available");
        h.succeed();
    }
}
