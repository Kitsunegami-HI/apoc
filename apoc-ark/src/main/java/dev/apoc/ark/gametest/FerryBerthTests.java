package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryDesks;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.ferry.FerrySeat;
import dev.apoc.ark.ferry.FerryPayloads;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Going down by the ferry (#222). As in {@link ArkDimensionTests#SHIP}, the nether is the ark with the placeholder hull
 * and the flat overworld the surface, the landing area x and z 0 to 512. There is no apoc-raid or apoc-facility here,
 * so the tests bring their own pads and safehouses. There is one ferry, so each test has a batch to itself.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryBerthTests {
    private static final String ROOM = "gametest/room";
    static final String CAMP = "apoc_ark.ferry_camp", SAFEHOUSE = "apoc_ark.ferry_safehouse";
    private static final int TIMEOUT = 2400;
    /** The flat overworld's ground: where one's feet are, standing on it. */
    private static final int FEET = -60;
    private static final List<SafehouseQuery.Safehouse> ON = new CopyOnWriteArrayList<>();
    private static final List<PickupQuery.Pad> PADS = new CopyOnWriteArrayList<>();
    /** Who has landed, and how. */
    private static final Map<ServerPlayer, LandingEvent> LANDED = new HashMap<>();
    private static final Consumer<LandingEvent> LISTENER = e -> LANDED.put(e.player(), e);

    private FerryBerthTests() {}

    @BeforeBatch(batch = CAMP)
    public static void beforeCamp(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, 256, 256, 256));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        if (!ArkHull.place(level.getServer())) throw new IllegalStateException("could not place the hull in the stand-in ark");
        ON.clear();
        PADS.clear();
        LANDED.clear();
        NeoForge.EVENT_BUS.addListener(LISTENER);
        FerryBerth.setTestPads(in -> in.dimension() == Level.OVERWORLD ? PADS : List.of());
        Safehouses.setTestQuery(new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel in) {
                return in.dimension() == Level.OVERWORLD ? ON : List.of();
            }

            @Override
            public boolean hit(ServerLevel in, BlockPos generator, float damage, @Nullable Entity by) {
                return false;
            }
        });
    }

    @AfterBatch(batch = CAMP)
    public static void afterCamp(ServerLevel level) {
        Safehouses.setTestQuery(null);
        FerryBerth.setTestPads(null);
        NeoForge.EVENT_BUS.unregister(LISTENER);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = SAFEHOUSE)
    public static void beforeSafehouse(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = SAFEHOUSE)
    public static void afterSafehouse(ServerLevel level) {
        afterCamp(level);
    }

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    private static ArkState.Spot berth(GameTestHelper h) {
        return FerryBerth.berth(h.getLevel().getServer()).orElseThrow(() -> new IllegalStateException("no berth"));
    }

    /** The flight of the ferry at the berth, or off from it. */
    private static Optional<FerryFlight> berthed(GameTestHelper h) {
        return Ferries.visiting(GlobalPos.of(Level.NETHER, berth(h).pos().below()));
    }

    /** A player aboard, {@code dx, dz} from the middle of the berth. */
    private static ServerPlayer atTheBerth(GameTestHelper h, int dx, int dz) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        if (!ArkTravel.bringAboard(player, berth(h), ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        BlockPos at = berth(h).pos().offset(dx, 0, dz);
        player.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return player;
    }

    /** The ferry desk by the berth. */
    private static BlockPos desk(GameTestHelper h) {
        BlockPos berth = berth(h).pos();
        ServerLevel ark = h.getLevel().getServer().getLevel(Level.NETHER);
        return BlockPos.betweenClosedStream(berth.offset(-6, 0, -6), berth.offset(6, 2, 6)).filter(p -> ark.getBlockState(p).is(ArkBlocks.FERRY_DESK.get()))
                .findFirst().map(BlockPos::immutable).orElseThrow(() -> new IllegalStateException("no ferry desk by the berth"));
    }

    /** Fails until a ferry stands at the berth. */
    private static void waitsAtTheBerth(GameTestHelper h) {
        long now = h.getLevel().getServer().getLevel(Level.NETHER).getGameTime();
        h.assertTrue(berthed(h).filter(f -> f.leaves() == FerryFlight.STAYS && f.down() <= now).isPresent(), "no ferry stands at the berth");
    }

    /** Fails until they are all in the ferry at the berth, each in their own place: six on its benches, the others on their feet. */
    private static void areSeated(GameTestHelper h, List<ServerPlayer> players) {
        Vec3 middle = Vec3.atBottomCenterOf(berth(h).pos());
        for (ServerPlayer p : players) {
            h.assertTrue(p.getVehicle() instanceof FerrySeat && Math.abs(p.getX() - middle.x) < 2 && Math.abs(p.getZ() - middle.z) < 2, "someone is not in the ferry as it takes off");
        }
        h.assertTrue(players.stream().map(Entity::position).distinct().count() == players.size(), "two of them are in one place");
        h.assertTrue(players.stream().filter(p -> p.getVehicle().shouldRiderSit()).count() == Math.min(6, players.size()), "not six of them sit");
    }

    private static void landedAt(GameTestHelper h, ServerPlayer player, ResourceLocation to) {
        LandingEvent landed = LANDED.get(player);
        h.assertTrue(landed != null, "someone has not landed");
        h.assertTrue(player.level() == surface(h) && player.blockPosition().equals(landed.landing()) && landed.pod().equals(to),
                "the landing event does not say where and how they landed: " + landed.landing() + " for " + player.blockPosition());
    }

    /**
     * Everyone on the berth goes to the camp, a block each, but not one who has stepped off it, nor one who may not; nor
     * one who has left their seat before it has got there: stepped out, been teleported, died or logged out and in again.
     * Nobody else sends the ferry off meanwhile, nor before it is back.
     */
    @GameTest(template = ROOM, batch = CAMP, timeoutTicks = TIMEOUT)
    public static void everyoneOnTheBerthGoesToTheCamp(GameTestHelper h) {
        List<ServerPlayer> going = new ArrayList<>(), leaving = new ArrayList<>(), staying = new ArrayList<>();
        ServerPlayer[] refused = new ServerPlayer[1];
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == refused[0] && e.action().equals(PodLaunches.LAUNCH_ACTION)) e.deny(Component.literal("downed"));
        };
        NeoForge.EVENT_BUS.addListener(veto);
        h.startSequence()
                .thenWaitUntil(() -> waitsAtTheBerth(h))
                .thenExecute(() -> {
                    going.add(atTheBerth(h, 0, 0));
                    going.add(atTheBerth(h, 3, -3));
                    going.add(atTheBerth(h, -3, 2));
                    for (int i = 0; i < 4; i++) leaving.add(atTheBerth(h, i - 2, 3));
                    staying.add(atTheBerth(h, 0, 0));
                    staying.add(atTheBerth(h, 4, 0));
                    refused[0] = atTheBerth(h, 1, 1);
                    staying.add(refused[0]);
                    h.assertFalse(FerryBerth.depart(refused[0], PodLaunches.CAMP, BlockPos.ZERO), "someone refused sent the ferry off");
                    FerryPayloads.FerryChoice camp = new FerryPayloads.FerryChoice(desk(h), PodLaunches.CAMP, BlockPos.ZERO);
                    h.assertFalse(FerryDesks.choose(staying.get(1), camp), "someone sent it off from across the berth");
                    h.assertTrue(FerryDesks.choose(going.getLast(), camp), "the ferry did not leave");
                    h.assertFalse(FerryBerth.depart(going.getFirst(), PodLaunches.CAMP, BlockPos.ZERO), "it was sent off twice");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN - 10, () -> {
                    h.assertTrue(LANDED.isEmpty() && berthed(h).orElseThrow().leaves() == FerryFlight.STAYS, "it left early");
                    BlockPos off = berth(h).pos().offset(0, 0, 5);
                    staying.getFirst().teleportTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5);
                })
                .thenWaitUntil(() -> areSeated(h, Stream.concat(going.stream(), leaving.stream()).toList()))
                .thenExecute(() -> {
                    for (ServerPlayer p : staying) h.assertTrue(p.getVehicle() == null, "someone sits in the ferry who should have stayed");
                    ServerPlayer out = leaving.get(0), teleported = leaving.get(1), dead = leaving.get(2), gone = leaving.get(3);
                    out.stopRiding();
                    BlockPos far = berth(h).pos().offset(0, 0, 5);
                    teleported.teleportTo(teleported.serverLevel(), far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0, 0);
                    // As their client would say; until then nothing hurts them.
                    dead.hasChangedDimension();
                    dead.setRespawnPosition(Level.NETHER, far, 0, true, false);
                    dead.kill();
                    h.assertTrue(dead.isDeadOrDying(), "could not kill them");
                    TestPlayers.leave(gone);
                    staying.addAll(List.of(out, teleported, dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED), TestPlayers.rejoin(gone)));
                    for (ServerPlayer p : staying) h.assertTrue(p.getVehicle() == null, "someone is still in the ferry who has left it");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : going) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    h.assertTrue(going.stream().allMatch(p -> p.getVehicle() == null), "someone still sits after landing");
                    NeoForge.EVENT_BUS.unregister(veto);
                    h.assertTrue(going.stream().map(p -> p.blockPosition().atY(0)).distinct().count() == going.size(), "two of them stand on one block");
                    for (ServerPlayer p : going) {
                        BlockPos at = p.blockPosition();
                        h.assertTrue(Math.abs(at.getX() - 256) <= 8 && Math.abs(at.getZ() - 256) <= 8, "landed at " + at + ", not at the camp");
                    }
                    for (ServerPlayer p : staying) h.assertTrue(p.level().dimension() == Level.NETHER && !LANDED.containsKey(p), "someone went who should have stayed: number " + staying.indexOf(p));
                    for (ServerPlayer p : going) {
                        h.assertTrue(TestPlayers.has(p, ArkMilestones.FERRY) && !TestPlayers.has(p, ArkMilestones.SAFEHOUSE), "not the milestones of going to the camp");
                    }
                    for (ServerPlayer p : staying) h.assertFalse(TestPlayers.has(p, ArkMilestones.FERRY), "a milestone for staying");
                    h.assertTrue(berthed(h).orElseThrow().leaves() != FerryFlight.STAYS, "the ferry stays at its berth");
                    h.assertFalse(FerryBerth.depart(staying.get(1), PodLaunches.CAMP, BlockPos.ZERO), "it was sent off while it was away");
                })
                .thenExecuteAfter(2, () -> h.assertTrue(h.getLevel().getServer().getLevel(Level.NETHER)
                        .getEntitiesOfClass(FerrySeat.class, new AABB(berth(h).pos()).inflate(8)).isEmpty(), "their seats stay behind"))
                .thenWaitUntil(() -> waitsAtTheBerth(h))
                .thenSucceed();
    }

    /**
     * To a safehouse: with no pad there, beside its generator indoors; with one, aboard a ferry that stands on it a moment,
     * or beside it once that is full, or one that is there already for a pickup. One that falls as it counts down is not flown to, nor one that is not on.
     */
    @GameTest(template = ROOM, batch = SAFEHOUSE, timeoutTicks = TIMEOUT)
    public static void itFliesToASafehouse(GameTestHelper h) {
        ServerLevel surface = surface(h);
        BlockPos generator = new BlockPos(400, FEET, 400), beacon = generator.offset(20, 5, 0);
        SafehouseQuery.Safehouse safehouse = new SafehouseQuery.Safehouse(generator, 32);
        List<ServerPlayer> players = new ArrayList<>(), caller = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> waitsAtTheBerth(h))
                .thenExecute(() -> {
                    buildRoom(h, surface, generator);
                    // A pad out of the safehouse's reach is not its pad.
                    PADS.add(new PickupQuery.Pad(generator.offset(0, -1, 40), 3));
                    players.add(atTheBerth(h, 0, 0));
                    h.assertFalse(FerryBerth.depart(players.getFirst(), FerryBerth.SAFEHOUSE, generator), "it left for a safehouse that is not on");
                    ON.add(safehouse);
                    h.assertTrue(FerryBerth.depart(players.getFirst(), FerryBerth.SAFEHOUSE, generator), "it did not leave for the safehouse");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN / 2, () -> ON.clear())
                .thenExecuteAfter(FerryBerth.COUNTDOWN, () -> {
                    h.assertTrue(LANDED.isEmpty() && players.getFirst().level().dimension() == Level.NETHER, "it flew to a safehouse that had fallen");
                    waitsAtTheBerth(h);
                    ON.add(safehouse);
                    h.assertTrue(FerryBerth.depart(players.getFirst(), FerryBerth.SAFEHOUSE, generator), "it did not leave for the safehouse again");
                })
                .thenWaitUntil(() -> landedAt(h, players.getFirst(), FerryBerth.SAFEHOUSE))
                .thenExecute(() -> {
                    BlockPos at = players.getFirst().blockPosition();
                    int dx = Math.abs(at.getX() - generator.getX()), dz = Math.abs(at.getZ() - generator.getZ());
                    h.assertTrue(at.getY() == FEET && Math.max(dx, dz) == 3, "landed at " + at + ", not on the open floor round " + generator);
                    h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).isEmpty(), "a ferry stands where there is no pad");
                    h.assertTrue(TestPlayers.has(players.getFirst(), ArkMilestones.FERRY) && TestPlayers.has(players.getFirst(), ArkMilestones.SAFEHOUSE),
                            "not the milestones of going to a safehouse");
                })
                .thenWaitUntil(() -> waitsAtTheBerth(h))
                .thenExecute(() -> {
                    for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-3, 0, -3), beacon.offset(3, 0, 3))) surface.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
                    // The place in the middle of the cabin is taken.
                    surface.setBlock(beacon.above(2), Blocks.STONE.defaultBlockState(), 2);
                    PADS.add(new PickupQuery.Pad(beacon, 3));
                    LANDED.clear();
                    players.clear();
                    for (int i = 0; i < 8; i++) players.add(atTheBerth(h, i % 4, i / 4));
                    h.assertTrue(FerryBerth.depart(players.getFirst(), FerryBerth.SAFEHOUSE, generator), "it did not leave for the pad");
                })
                .thenWaitUntil(() -> areSeated(h, players))
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : players) landedAt(h, p, FerryBerth.SAFEHOUSE);
                })
                .thenExecute(() -> {
                    h.assertTrue(players.stream().map(ServerPlayer::blockPosition).distinct().count() == players.size(), "two of them stand on one block");
                    int aboard = 0;
                    for (ServerPlayer p : players) {
                        // The ferry faces north, as those at the berth did.
                        BlockPos off = p.blockPosition().subtract(beacon);
                        h.assertTrue(p.getDirection() == Direction.SOUTH, "someone does not face the ramp, but " + p.getDirection());
                        boolean inside = off.getY() == 2 && Math.abs(off.getX()) <= 1 && Math.abs(off.getZ()) <= 2 && !off.equals(new BlockPos(0, 2, 0));
                        h.assertTrue(inside || off.getY() == 1 && Math.abs(off.getX()) == 3, "neither aboard the ferry nor beside it, but " + off + " from the beacon");
                        if (inside) aboard++;
                    }
                    h.assertTrue(aboard >= 4 && aboard < players.size(), "aboard: " + aboard + " of " + players.size());
                    FerryFlight there = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).orElseThrow();
                    h.assertTrue(there.stands(surface.getGameTime()) && there.at(surface.getGameTime()).doors() == 0, "no ferry stands on the pad, its doors shut");
                })
                // None of them has moved, yet they see it, and it counts from then.
                .thenWaitUntil(() -> {
                    // Their clients say they have got the chunks sent so far, and more come.
                    players.forEach(p -> p.connection.chunkSender.onChunkBatchReceivedByClient(64));
                    List<Ferry> ferries = surface.getEntitiesOfClass(Ferry.class, new AABB(beacon).inflate(2));
                    h.assertTrue(ferries.size() == 1 && surface.getChunkSource().chunkMap.getPlayersWatching(ferries.getFirst()).containsAll(players),
                            "someone does not see the ferry");
                })
                // Not before they all have seen themselves arrive; and then not at once.
                .thenExecute(() -> players.stream().skip(1).forEach(Ferries::arrived))
                .thenExecuteAfter(10, () -> {
                    FerryFlight there = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).orElseThrow();
                    h.assertTrue(there.leaves() == FerryFlight.STAYS && there.at(surface.getGameTime()).doors() == 0, "it opens, or leaves, though someone has yet to arrive");
                    Ferries.arrived(players.getFirst());
                })
                .thenExecuteAfter(2, () -> {
                    long leaves = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).orElseThrow().leaves() - surface.getGameTime();
                    h.assertTrue(leaves > 100 && leaves < 130, "all arrived, it leaves in " + leaves);
                })
                .thenExecuteAfter(40, () -> h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).orElseThrow().at(surface.getGameTime()).doors() == 1, "all arrived, it does not open"))
                .thenExecuteAfter(10, () -> {
                    for (ServerPlayer p : players) {
                        double y = p.getY();
                        FerryHull.asOnAClient(() -> p.move(MoverType.SELF, new Vec3(0, -0.5, 0)));
                        h.assertTrue(p.getY() == y, "someone who has landed is not standing on anything: " + p.position());
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).isEmpty(), "the ferry is still at the pad"))
                .thenWaitUntil(() -> waitsAtTheBerth(h))
                .thenExecute(() -> {
                    LANDED.clear();
                    caller.add(players.getFirst());
                    players.clear();
                    for (int i = 0; i < 4; i++) players.add(atTheBerth(h, i, 2));
                    h.assertTrue(FerryBerth.depart(players.getFirst(), FerryBerth.SAFEHOUSE, generator), "it did not leave for the pad again");
                })
                .thenWaitUntil(() -> areSeated(h, players))
                // Once they are off, someone down there calls for a pickup.
                .thenExecute(() -> {
                    caller.getFirst().setYRot(Direction.EAST.toYRot());
                    NeoForge.EVENT_BUS.post(new PickupEvent.Called(surface, PADS.getLast(), caller.getFirst(), 0, 400));
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : players) landedAt(h, p, FerryBerth.SAFEHOUSE);
                })
                .thenExecute(() -> {
                    FerryFlight there = Ferries.visiting(GlobalPos.of(Level.OVERWORLD, beacon)).orElseThrow();
                    h.assertTrue(there.leaves() == FerryFlight.STAYS && surface.getEntitiesOfClass(Ferry.class, new AABB(beacon).inflate(2)).size() == 1, "another ferry came to a pad that has one");
                    // That one faces east: aboard it one goes far out to the west only.
                    for (ServerPlayer p : players) {
                        BlockPos off = p.blockPosition().subtract(beacon);
                        h.assertTrue(off.getY() == 2 && Math.abs(off.getZ()) <= 1 && (off.getZ() == 0 || off.getX() == 1), "not aboard the one that is there, but " + off + " from the beacon");
                    }
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(surface, PADS.getLast(), List.of()));
                })
                .thenSucceed();
    }

    /**
     * A room 9 by 9 with a roof, the generator (G) in its middle. Round it lie slabs (s) nobody is set down on; east of
     * it, walled in all round, is a gap (o), two blocks off; the open floor (.) starts three off.
     * <pre>
     * . . . . . . .
     * . s s s s s .
     * . s s s # # #
     * . s s G # o #
     * . s s s # # #
     * . s s s s s .
     * . . . . . . .
     * </pre>
     */
    private static void buildRoom(GameTestHelper h, ServerLevel surface, BlockPos generator) {
        BlockPos gap = generator.east(2);
        BlockState stone = Blocks.STONE.defaultBlockState(), slab = Blocks.STONE_SLAB.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        surface.getChunk(SectionPos.blockToSectionCoord(generator.getX()), SectionPos.blockToSectionCoord(generator.getZ()));
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos floor = generator.offset(dx, 0, dz);
                boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4 || dx >= 1 && dx <= 3 && Math.abs(dz) <= 1 && !floor.equals(gap);
                boolean slabs = Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && !floor.equals(gap);
                for (int y = 0; y < 3; y++) surface.setBlock(floor.above(y), wall ? stone : slabs && y == 0 ? slab : air, 2);
                surface.setBlock(floor.above(3), stone, 2);
            }
        }
        surface.setBlock(generator, Blocks.IRON_BLOCK.defaultBlockState(), 2);
        h.assertTrue(LandingSites.firm(surface, gap.below()), "nobody could stand in the gap anyway: the test shows nothing");
    }

    /** A choice naming a block that is no ferry desk does not count, and a far one is not even looked at. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theDeskMustBeNear(GameTestHelper h) {
        ServerPlayer player = atTheBerth(h, 0, 0);
        MinecraftServer server = player.server;
        FerryPayloads.FerryChoice nowhere = new FerryPayloads.FerryChoice(new BlockPos(30_000, 100, 30_000), PodLaunches.CAMP, BlockPos.ZERO);
        h.assertFalse(FerryDesks.choose(player, nowhere), "a choice from no desk counted");
        h.assertFalse(server.getLevel(Level.NETHER).isLoaded(nowhere.desk()), "looking for the desk loaded its chunk");
        h.assertFalse(FerryDesks.choose(player, new FerryPayloads.FerryChoice(player.blockPosition().below(), PodLaunches.CAMP, BlockPos.ZERO)), "a floor counted as a desk");
        h.succeed();
    }

    /** Only the safehouses in the landing area (x and z 0 to 512, round 256 256) are to fly to, the nearest first. */
    @GameTest(template = ROOM, batch = SAFEHOUSE)
    public static void onlySafehousesUnderTheArkAreOffered(GameTestHelper h) {
        BlockPos far = new BlockPos(500, FEET, 20), near = new BlockPos(270, FEET, 260), outside = new BlockPos(513, FEET, 100);
        List<SafehouseQuery.Safehouse> mine = List.of(far, outside, near).stream().map(g -> new SafehouseQuery.Safehouse(g, 32)).toList();
        ON.addAll(mine);
        try {
            List<BlockPos> offered = Safehouses.underTheArk(h.getLevel().getServer());
            h.assertTrue(offered.contains(far) && offered.indexOf(near) < offered.indexOf(far), "offered, in order: " + offered);
            h.assertFalse(offered.contains(outside), "a safehouse outside the landing area is offered");
            h.assertFalse(FerryBerth.depart(atTheBerth(h, 0, 0), FerryBerth.SAFEHOUSE, outside), "it left for a safehouse outside the landing area");
        } finally {
            ON.removeAll(mine);
        }
        h.succeed();
    }
}
