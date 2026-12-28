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
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.FerryDestinations;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.lib.service.SafehouseQuery;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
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
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Going down by the ferry (#222). As in {@link ArkDimensionTests#SHIP}, the nether is the ark with the placeholder hull
 * and the flat overworld the surface, the landing area x and z 0 to 512. There is no apoc-raid or apoc-facility here,
 * so the tests bring their own pads and safehouses. The hull has two berths, and those who go down come up in the
 * same places, so each test that sends a ferry off has a batch to itself.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryBerthTests {
    private static final String ROOM = "gametest/room";
    static final String CAMP = "apoc_ark.ferry_camp", SAFEHOUSE = "apoc_ark.ferry_safehouse";
    static final String BERTHS = "apoc_ark.ferry_berths", SHARED_PAD = "apoc_ark.ferry_shared_pad";
    static final String LEFT_SEAT = "apoc_ark.ferry_left_seat", OPEN_PAD = "apoc_ark.ferry_open_pad";
    static final String PICKUP_PAD = "apoc_ark.ferry_pickup_pad", LATE_PAD = "apoc_ark.ferry_late_pad";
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

    @BeforeBatch(batch = BERTHS)
    public static void beforeBerths(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = BERTHS)
    public static void afterBerths(ServerLevel level) {
        afterCamp(level);
    }

    @BeforeBatch(batch = SHARED_PAD)
    public static void beforeSharedPad(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = SHARED_PAD)
    public static void afterSharedPad(ServerLevel level) {
        afterCamp(level);
    }

    @BeforeBatch(batch = LEFT_SEAT)
    public static void beforeLeftSeat(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = LEFT_SEAT)
    public static void afterLeftSeat(ServerLevel level) {
        afterCamp(level);
    }

    @BeforeBatch(batch = PICKUP_PAD)
    public static void beforePickupPad(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = PICKUP_PAD)
    public static void afterPickupPad(ServerLevel level) {
        afterCamp(level);
    }

    @BeforeBatch(batch = LATE_PAD)
    public static void beforeLatePad(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = LATE_PAD)
    public static void afterLatePad(ServerLevel level) {
        afterCamp(level);
    }

    @BeforeBatch(batch = OPEN_PAD)
    public static void beforeOpenPad(ServerLevel level) {
        beforeCamp(level);
    }

    @AfterBatch(batch = OPEN_PAD)
    public static void afterOpenPad(ServerLevel level) {
        afterCamp(level);
    }

    static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    /** Berth 1. */
    private static ArkState.Spot berth(GameTestHelper h) {
        return berth(h, 0);
    }

    /** The berth numbered {@code index + 1}. */
    static ArkState.Spot berth(GameTestHelper h, int index) {
        List<ArkState.Spot> berths = FerryBerth.berths(h.getLevel().getServer());
        if (index >= berths.size()) throw new IllegalStateException("no berth " + (index + 1));
        return berths.get(index);
    }

    /** The flight of the ferry at berth 1, or off from it. */
    private static Optional<FerryFlight> berthed(GameTestHelper h) {
        return berthed(h, 0);
    }

    private static Optional<FerryFlight> berthed(GameTestHelper h, int index) {
        return Ferries.visiting(GlobalPos.of(Level.NETHER, berth(h, index).pos().below()));
    }

    /** A player aboard, {@code dx, dz} from the middle of berth 1. */
    private static ServerPlayer atTheBerth(GameTestHelper h, int dx, int dz) {
        return atBerth(h, 0, dx, dz);
    }

    /** A player aboard, {@code dx, dz} from the middle of berth {@code index + 1}, facing the way its ferry does. */
    static ServerPlayer atBerth(GameTestHelper h, int index, int dx, int dz) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        if (!ArkTravel.bringAboard(player, berth(h, index), ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        BlockPos at = berth(h, index).pos().offset(dx, 0, dz);
        player.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return player;
    }

    /** The ferry desk by berth 1. */
    private static BlockPos desk(GameTestHelper h) {
        return desk(h, 0);
    }

    /** The ferry desk by berth {@code index + 1}. */
    static BlockPos desk(GameTestHelper h, int index) {
        BlockPos berth = berth(h, index).pos();
        ServerLevel ark = h.getLevel().getServer().getLevel(Level.NETHER);
        return BlockPos.betweenClosedStream(berth.offset(-6, 0, -6), berth.offset(6, 2, 6)).filter(p -> ark.getBlockState(p).is(ArkBlocks.FERRY_DESK.get()))
                .findFirst().map(BlockPos::immutable).orElseThrow(() -> new IllegalStateException("no ferry desk by berth " + (index + 1)));
    }

    /** Fails until a ferry stands at berth 1. */
    private static void waitsAtTheBerth(GameTestHelper h) {
        waitsAt(h, 0);
    }

    /** Fails until a ferry stands at berth {@code index + 1}. */
    static void waitsAt(GameTestHelper h, int index) {
        h.assertTrue(standsAt(h, index), "no ferry stands at berth " + (index + 1));
    }

    private static boolean standsAt(GameTestHelper h, int index) {
        long now = h.getLevel().getServer().getLevel(Level.NETHER).getGameTime();
        return berthed(h, index).filter(f -> f.leaves() == FerryFlight.STAYS && f.down() <= now).isPresent();
    }

    /** Fails until they are all in the ferry at berth 1, each in their own place: six on its benches, the others on their feet. */
    private static void areSeated(GameTestHelper h, List<ServerPlayer> players) {
        areSeated(h, 0, players);
    }

    /** Fails until they are all in the ferry at berth {@code index + 1}, as {@link #areSeated(GameTestHelper, List)}. */
    private static void areSeated(GameTestHelper h, int index, List<ServerPlayer> players) {
        Vec3 middle = Vec3.atBottomCenterOf(berth(h, index).pos());
        for (ServerPlayer p : players) {
            h.assertTrue(p.getVehicle() instanceof FerrySeat && Math.abs(p.getX() - middle.x) < 2 && Math.abs(p.getZ() - middle.z) < 2, "someone is not in the ferry as it takes off");
        }
        h.assertTrue(players.stream().map(Entity::position).distinct().count() == players.size(), "two of them are in one place");
        h.assertTrue(players.stream().filter(p -> p.getVehicle().shouldRiderSit()).count() == Math.min(6, players.size()), "not six of them sit");
    }

    /** Those left standing on the berths by tests before (that run in any order) log out: they would go along. */
    static void clearBerths(GameTestHelper h) {
        List<ArkState.Spot> berths = FerryBerth.berths(h.getLevel().getServer());
        for (ServerPlayer p : List.copyOf(h.getLevel().getServer().getLevel(Level.NETHER).players())) {
            boolean on = berths.stream().anyMatch(b -> Math.abs(p.getX() - b.pos().getX() - 0.5) <= 3.5 && Math.abs(p.getZ() - b.pos().getZ() - 0.5) <= 3.5);
            if (on) TestPlayers.leave(p);
        }
    }

    /** What has been sent to {@code player} since the last call: the berth each ferry screen showed and where other mods have it go, and the keys of the lines on their action bar. */
    record Sent(List<Integer> screens, List<List<FerryDestinations.Destination>> more, List<String> lines) {}

    static Sent sent(ServerPlayer player) {
        // While the server ticks it holds back what it sends to those who were there before.
        player.connection.resumeFlushing();
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<Integer> screens = new ArrayList<>();
        List<List<FerryDestinations.Destination>> more = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) {
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof FerryPayloads.OpenFerryScreen screen) {
                screens.add(screen.berth());
                more.add(screen.more());
            }
            if (message instanceof ClientboundSystemChatPacket chat && chat.overlay() && chat.content().getContents() instanceof TranslatableContents line) lines.add(line.getKey());
        }
        return new Sent(screens, more, lines);
    }

    static void landedAt(GameTestHelper h, ServerPlayer player, ResourceLocation to) {
        LandingEvent landed = LANDED.get(player);
        h.assertTrue(landed != null, "someone has not landed");
        h.assertTrue(player.level() == surface(h) && player.blockPosition().equals(landed.landing()) && landed.pod().equals(to),
                "the landing event does not say where and how they landed: " + landed.landing() + " for " + player.blockPosition());
    }

    /**
     * Everyone on the berth goes to the camp, a block each, but not one who has stepped off it, nor one who may not; nor
     * one who has left their seat before it has got there: been got out of it, been teleported, died or logged out and in
     * again. One who crouches as it leaves goes all the same. Nobody else sends the ferry off meanwhile, nor before it is back.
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
                    clearBerths(h);
                    going.add(atTheBerth(h, 0, 0));
                    going.add(atTheBerth(h, 3, -3));
                    going.add(atTheBerth(h, -3, 2));
                    for (int i = 0; i < 4; i++) leaving.add(atTheBerth(h, i - 2, 3));
                    staying.add(atTheBerth(h, 0, 0));
                    staying.add(atTheBerth(h, 4, 0));
                    refused[0] = atTheBerth(h, 1, 1);
                    staying.add(refused[0]);
                    h.assertFalse(FerryBerth.depart(refused[0], 0, PodLaunches.CAMP, BlockPos.ZERO), "someone refused sent the ferry off");
                    FerryPayloads.FerryChoice camp = new FerryPayloads.FerryChoice(desk(h), PodLaunches.CAMP, BlockPos.ZERO);
                    h.assertFalse(FerryDesks.choose(staying.get(1), camp), "someone sent it off from across the berth");
                    h.assertTrue(FerryDesks.choose(going.getLast(), camp), "the ferry did not leave");
                    h.assertFalse(FerryBerth.depart(going.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "it was sent off twice");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN - 10, () -> {
                    h.assertTrue(LANDED.isEmpty() && berthed(h).orElseThrow().leaves() == FerryFlight.STAYS, "it left early");
                    BlockPos off = berth(h).pos().offset(0, 0, 5);
                    staying.getFirst().teleportTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5);
                    going.getFirst().setShiftKeyDown(true);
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
                    for (ServerPlayer p : staying) h.assertFalse(p.getVehicle() instanceof FerrySeat seat && seat.bound(), "someone is still in the ferry who has left it");
                })
                // One who logs in again comes back on the seat they had, which is in no ferry now: it lets them off as soon
                // as it ticks, which under load its chunk may not yet do.
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : staying) h.assertTrue(p.getVehicle() == null, "someone still sits who has left the ferry");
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
                    h.assertFalse(FerryBerth.depart(staying.get(1), 0, PodLaunches.CAMP, BlockPos.ZERO), "it was sent off while it was away");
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
                    clearBerths(h);
                    buildRoom(h, surface, generator);
                    // A pad out of the safehouse's reach is not its pad.
                    PADS.add(new PickupQuery.Pad(generator.offset(0, -1, 40), 3));
                    players.add(atTheBerth(h, 0, 0));
                    h.assertFalse(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it left for a safehouse that is not on");
                    ON.add(safehouse);
                    // With the pod bay out of action the ferry goes to the camp only.
                    MinecraftServer server = h.getLevel().getServer();
                    HullModules.set(server, HullModule.POD_BAY, 0);
                    try {
                        h.assertFalse(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it left for a safehouse with the pod bay down");
                    } finally {
                        HullModules.set(server, HullModule.POD_BAY, HullModules.FULL);
                    }
                    h.assertTrue(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it did not leave for the safehouse");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN / 2, () -> ON.clear())
                .thenExecuteAfter(FerryBerth.COUNTDOWN, () -> {
                    h.assertTrue(LANDED.isEmpty() && players.getFirst().level().dimension() == Level.NETHER, "it flew to a safehouse that had fallen");
                    waitsAtTheBerth(h);
                    ON.add(safehouse);
                    h.assertTrue(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it did not leave for the safehouse again");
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
                    h.assertTrue(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it did not leave for the pad");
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
                    // Those set down before have walked off the pad: nobody would be set down where they stood.
                    for (int i = 0; i < players.size(); i++) players.get(i).teleportTo(beacon.getX() + 6.5 + i, FEET, beacon.getZ() + 0.5);
                    caller.add(players.getFirst());
                    players.clear();
                    for (int i = 0; i < 4; i++) players.add(atTheBerth(h, i, 2));
                    h.assertTrue(FerryBerth.depart(players.getFirst(), 0, FerryBerth.SAFEHOUSE, generator), "it did not leave for the pad again");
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
            h.assertFalse(FerryBerth.depart(atTheBerth(h, 0, 0), 0, FerryBerth.SAFEHOUSE, outside), "it left for a safehouse outside the landing area");
        } finally {
            ON.removeAll(mine);
        }
        h.succeed();
    }

    // ---- Several berths.

    /**
     * The hull has two berths, each with its desk, the second mirroring the first across the diagonal between them, so
     * each desk has the other berth in reach too: it sends off the nearer. A desk halfway sends off berth 1; one
     * {@link FerryBerth#DESK_REACH} blocks off still sends one off, one a block further none, and that one says there is
     * no berth and sends nothing off. The screen says which berth.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void eachDeskSendsOffItsNearestBerth(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = server.getLevel(Level.NETHER);
        h.assertTrue(FerryBerth.berths(server).size() == 2, "the hull has " + FerryBerth.berths(server).size() + " berths, not 2");
        BlockPos one = berth(h, 0).pos(), two = berth(h, 1).pos(), deskOne = desk(h, 0), deskTwo = desk(h, 1);
        int reach = FerryBerth.DESK_REACH * FerryBerth.DESK_REACH;
        h.assertTrue(one.getZ() < two.getZ(), "berth 1 is not the northern one");
        h.assertTrue(deskOne.distSqr(two) <= reach && deskTwo.distSqr(one) <= reach, "a desk has only its own berth in reach: the test shows nothing");
        BlockPos halfway = new BlockPos((one.getX() + two.getX()) / 2, one.getY(), (one.getZ() + two.getZ()) / 2);
        h.assertTrue(halfway.distSqr(one) == halfway.distSqr(two) && halfway.distSqr(one) <= reach, "halfway is not as near the one as the other");
        BlockPos edge = one.west(FerryBerth.DESK_REACH), beyond = edge.west();
        h.assertTrue(edge.distSqr(two) > reach, "berth 2 is in reach of the edge: the test shows nothing");
        Map<BlockPos, OptionalInt> sends = Map.of(deskOne, OptionalInt.of(0), deskTwo, OptionalInt.of(1), halfway, OptionalInt.of(0),
                edge, OptionalInt.of(0), beyond, OptionalInt.empty());
        sends.forEach((desk, berth) -> h.assertTrue(FerryBerth.deskBerth(server, desk).equals(berth),
                "the desk at " + desk + " sends off " + FerryBerth.deskBerth(server, desk) + ", not " + berth));

        ServerPlayer player = atBerth(h, 0, 0, 0);
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(FerryPayloads.OpenFerryScreen.TYPE.id());
        ark.setBlock(beyond, ArkBlocks.FERRY_DESK.get().defaultBlockState(), 3);
        try {
            sent(player);
            for (BlockPos desk : List.of(deskOne, deskTwo, halfway)) FerryDesks.open(player, desk);
            Sent opened = sent(player);
            List<Integer> screens = opened.screens();
            h.assertTrue(screens.equals(List.of(1, 2, 1)), "the screens show berths " + screens + ", not [1, 2, 1]");
            h.assertTrue(opened.more().stream().allMatch(List::isEmpty), "with nobody else having it go anywhere, the screens list " + opened.more());
            player.teleportTo(beyond.getX() + 0.5, beyond.getY(), beyond.getZ() + 1.5);
            FerryDesks.open(player, beyond);
            h.assertFalse(FerryDesks.choose(player, new FerryPayloads.FerryChoice(beyond, PodLaunches.CAMP, BlockPos.ZERO)), "the desk with no berth in reach sent a ferry off");
            Sent out = sent(player);
            h.assertTrue(out.screens().isEmpty() && out.lines().equals(List.of("apoc_ark.ferry.no_berth", "apoc_ark.ferry.no_berth")),
                    "the desk with no berth in reach does not say so, but " + out);
        } finally {
            ark.setBlock(beyond, Blocks.AIR.defaultBlockState(), 3);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Both berths to the camp, the second while the first counts down: each takes only those on it, and tells only them
     * how long it has; one counting down or away does not keep the other. Each flies off and comes back in its own time;
     * and those from the second are not set down where those from the first stand.
     */
    @GameTest(template = ROOM, batch = BERTHS, timeoutTicks = TIMEOUT)
    public static void eachBerthGoesItsOwnWay(GameTestHelper h) {
        List<ServerPlayer> first = new ArrayList<>(), second = new ArrayList<>(), neither = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    for (int i = 0; i < 3; i++) first.add(atBerth(h, 0, i - 1, 0));
                    for (int i = 0; i < 3; i++) second.add(atBerth(h, 1, 0, i - 1));
                    // Halfway between the two.
                    neither.add(atBerth(h, 0, 7, 7));
                    Stream.of(first, second, neither).flatMap(List::stream).forEach(FerryBerthTests::sent);
                    FerryPayloads.FerryChoice camp = new FerryPayloads.FerryChoice(desk(h, 0), PodLaunches.CAMP, BlockPos.ZERO);
                    h.assertTrue(FerryDesks.choose(first.getFirst(), camp), "berth 1 did not leave");
                    h.assertFalse(FerryDesks.choose(first.get(1), camp), "berth 1 was sent off twice");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN / 2, () -> {
                    for (ServerPlayer p : first) h.assertTrue(sent(p).lines().contains("apoc_ark.ferry.leaving_in"), "someone on berth 1 is not told when it leaves");
                    for (ServerPlayer p : Stream.concat(second.stream(), neither.stream()).toList()) {
                        h.assertFalse(sent(p).lines().contains("apoc_ark.ferry.leaving_in"), "someone not on berth 1 is told when it leaves");
                    }
                    h.assertTrue(FerryDesks.choose(second.getLast(), new FerryPayloads.FerryChoice(desk(h, 1), PodLaunches.CAMP, BlockPos.ZERO)),
                            "berth 1 counting down kept berth 2 from leaving");
                })
                .thenWaitUntil(() -> areSeated(h, 0, first))
                .thenExecute(() -> {
                    for (ServerPlayer p : second) h.assertTrue(p.getVehicle() == null, "someone from berth 2 sits in berth 1's ferry");
                    h.assertTrue(berthed(h, 1).orElseThrow().leaves() == FerryFlight.STAYS, "berth 2's ferry took off with berth 1's");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    for (ServerPlayer p : second) h.assertFalse(LANDED.containsKey(p), "someone from berth 2 landed with berth 1's");
                    areSeated(h, 1, second);
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : second) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    List<ServerPlayer> all = Stream.concat(first.stream(), second.stream()).toList();
                    h.assertTrue(all.stream().map(p -> p.blockPosition().atY(0)).distinct().count() == all.size(), "two of them stand on one block");
                    for (ServerPlayer p : neither) h.assertTrue(p.level().dimension() == Level.NETHER && !LANDED.containsKey(p), "someone on neither berth went");
                })
                .thenWaitUntil(() -> waitsAt(h, 0))
                .thenExecute(() -> {
                    h.assertFalse(standsAt(h, 1), "berth 2's ferry came back with berth 1's");
                    h.assertFalse(FerryBerth.depart(neither.getFirst(), 1, PodLaunches.CAMP, BlockPos.ZERO), "berth 2 was sent off while its ferry was away");
                })
                .thenWaitUntil(() -> waitsAt(h, 1))
                .thenSucceed();
    }

    /**
     * Both berths at once to the same pad at the camp: the first brings a ferry, and those from the second are set down
     * in it or beside it where those from the first are not, nobody on another's block while there is room. It opens
     * once all of them have seen themselves arrive, those from the second too.
     */
    @GameTest(template = ROOM, batch = SHARED_PAD, timeoutTicks = TIMEOUT)
    public static void twoTripsShareAPad(GameTestHelper h) {
        ServerLevel surface = surface(h);
        BlockPos beacon = CAMP_PAD;
        GlobalPos pad = GlobalPos.of(Level.OVERWORLD, beacon);
        List<ServerPlayer> first = new ArrayList<>(), second = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    campPad(surface, true);
                    for (int i = 0; i < 6; i++) first.add(atBerth(h, 0, i % 3 - 1, i / 3));
                    for (int i = 0; i < 6; i++) second.add(atBerth(h, 1, i / 3, i % 3 - 1));
                    h.assertTrue(FerryBerth.depart(first.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "berth 1 did not leave");
                    h.assertTrue(FerryBerth.depart(second.getFirst(), 1, PodLaunches.CAMP, BlockPos.ZERO), "berth 2 did not leave");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                    for (ServerPlayer p : second) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    List<ServerPlayer> all = Stream.concat(first.stream(), second.stream()).toList();
                    h.assertTrue(all.stream().map(ServerPlayer::blockPosition).distinct().count() == all.size(), "two of them stand on one block");
                    for (ServerPlayer p : all) {
                        // The ferry faces north, as those at berth 1 did.
                        BlockPos off = p.blockPosition().subtract(beacon);
                        boolean inside = off.getY() == 2 && Math.abs(off.getX()) <= 1 && Math.abs(off.getZ()) <= 2;
                        h.assertTrue(inside || off.getY() == 1 && Math.abs(off.getX()) == 3, "neither aboard the ferry nor beside it, but " + off + " from the beacon");
                    }
                    h.assertTrue(surface.getEntitiesOfClass(Ferry.class, new AABB(beacon).inflate(2)).size() == 1, "not one ferry stands on the pad");
                    first.forEach(Ferries::arrived);
                })
                .thenExecuteAfter(10, () -> {
                    FerryFlight there = Ferries.visiting(pad).orElseThrow();
                    h.assertTrue(there.leaves() == FerryFlight.STAYS && there.at(surface.getGameTime()).doors() == 0, "it opens, or leaves, though those from berth 2 have yet to arrive");
                    second.forEach(Ferries::arrived);
                })
                .thenExecuteAfter(2, () -> h.assertTrue(Ferries.visiting(pad).orElseThrow().leaves() != FerryFlight.STAYS, "all arrived, it does not open"))
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(pad).isEmpty(), "the ferry is still at the pad"))
                .thenExecute(() -> campPad(surface, false))
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenSucceed();
    }

    /** A pad at the camp, raised, clear of anyone set down there before. */
    static final BlockPos CAMP_PAD = new BlockPos(ArkDimensionTests.ANCHOR, FEET + 5, ArkDimensionTests.ANCHOR);

    /**
     * Builds the pad at {@link #CAMP_PAD} and has it be one, those left standing on it by tests before logging out; or
     * takes it away again.
     */
    static void campPad(ServerLevel surface, boolean there) {
        surface.getChunk(SectionPos.blockToSectionCoord(CAMP_PAD.getX()), SectionPos.blockToSectionCoord(CAMP_PAD.getZ()));
        for (ServerPlayer p : List.copyOf(surface.players())) {
            boolean on = Math.abs(p.getX() - CAMP_PAD.getX() - 0.5) <= 3.5 && Math.abs(p.getZ() - CAMP_PAD.getZ() - 0.5) <= 3.5
                    && p.getY() >= CAMP_PAD.getY() && p.getY() <= CAMP_PAD.getY() + 4;
            if (there && on) TestPlayers.leave(p);
        }
        BlockState floor = (there ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(CAMP_PAD.offset(-3, 0, -3), CAMP_PAD.offset(3, 0, 3))) surface.setBlock(p, floor, 2);
        PADS.clear();
        if (there) PADS.add(new PickupQuery.Pad(CAMP_PAD, 3));
    }

    /**
     * A second trip to the pad where the ferry the first brought stands open, about to leave: those from it are set
     * down in that ferry and no other comes; it stays open until they too have seen themselves arrive, and then its
     * while again before it shuts.
     */
    @GameTest(template = ROOM, batch = OPEN_PAD, timeoutTicks = TIMEOUT)
    public static void aLaterTripSitsInTheFerryAboutToLeave(GameTestHelper h) {
        ServerLevel surface = surface(h);
        GlobalPos pad = GlobalPos.of(Level.OVERWORLD, CAMP_PAD);
        List<ServerPlayer> first = new ArrayList<>(), second = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    campPad(surface, true);
                    for (int i = 0; i < 3; i++) first.add(atBerth(h, 0, i - 1, 0));
                    for (int i = 0; i < 3; i++) second.add(atBerth(h, 1, 0, i - 1));
                    h.assertTrue(FerryBerth.depart(first.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "berth 1 did not leave");
                })
                .thenExecuteAfter(40, () -> h.assertTrue(FerryBerth.depart(second.getFirst(), 1, PodLaunches.CAMP, BlockPos.ZERO), "berth 2 did not leave"))
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    for (ServerPlayer p : second) h.assertFalse(LANDED.containsKey(p), "berth 2's landed with berth 1's: the test shows nothing");
                    first.forEach(Ferries::arrived);
                })
                .thenExecuteAfter(2, () -> {
                    FerryFlight there = Ferries.visiting(pad).orElseThrow();
                    h.assertTrue(there.leaves() != FerryFlight.STAYS && there.leaves() > surface.getGameTime(), "the ferry is not about to leave: the test shows nothing");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : second) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    h.assertTrue(surface.getEntitiesOfClass(Ferry.class, new AABB(CAMP_PAD).inflate(2)).size() == 1, "not one ferry stands on the pad");
                    FerryFlight there = Ferries.visiting(pad).orElseThrow();
                    h.assertTrue(there.leaves() == FerryFlight.STAYS && there.at(surface.getGameTime()).doors() == 1, "it does not stay open for those from berth 2");
                    List<ServerPlayer> all = Stream.concat(first.stream(), second.stream()).toList();
                    h.assertTrue(all.stream().map(ServerPlayer::blockPosition).distinct().count() == all.size(), "two of them stand on one block");
                    for (ServerPlayer p : second) {
                        BlockPos off = p.blockPosition().subtract(CAMP_PAD);
                        h.assertTrue(off.getY() == 2 && Math.abs(off.getX()) <= 1 && Math.abs(off.getZ()) <= 2, "not aboard the ferry that is there, but " + off + " from the beacon");
                    }
                })
                .thenExecuteAfter(10, () -> {
                    h.assertTrue(Ferries.visiting(pad).orElseThrow().leaves() == FerryFlight.STAYS, "it leaves though those from berth 2 have yet to arrive");
                    second.forEach(Ferries::arrived);
                })
                .thenExecuteAfter(2, () -> {
                    FerryFlight there = Ferries.visiting(pad).orElseThrow();
                    long leaves = there.leaves() - surface.getGameTime();
                    h.assertTrue(leaves > 100 && leaves < 130, "all arrived, it leaves in " + leaves);
                    h.assertTrue(there.at(surface.getGameTime()).doors() == 1, "its doors shut and open again");
                })
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(pad).isEmpty(), "the ferry is still at the pad"))
                .thenExecute(() -> campPad(surface, false))
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenSucceed();
    }

    /** The ferry on the camp pad that faces {@code facing}; none if there is not one only. */
    private static Optional<Ferry> ferryFacing(ServerLevel surface, Direction facing) {
        List<Ferry> ferries = surface.getEntitiesOfClass(Ferry.class, new AABB(CAMP_PAD).inflate(2), f -> f.getDirection() == facing);
        return ferries.size() == 1 ? Optional.of(ferries.getFirst()) : Optional.empty();
    }

    /**
     * A pickup is called to the pad where the ferry berth 1 brought stands, waiting for its people to arrive: the pickup
     * comes in its own ferry, and only that one does as the pickup says. Those in the ferry that brought them are not
     * aboard the pickup's; the pickup leaves with its own, its ascent in its own ferry; and its leaving, departing or
     * calling off does not move the other, which opens once its people have arrived and stays its while.
     */
    @GameTest(template = ROOM, batch = PICKUP_PAD, timeoutTicks = TIMEOUT)
    public static void aPickupOnTheSamePadLeavesTheDeployFerryBe(GameTestHelper h) {
        ServerLevel surface = surface(h);
        List<ServerPlayer> first = new ArrayList<>(), raiders = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    campPad(surface, true);
                    for (int i = 0; i < 3; i++) first.add(atBerth(h, 0, i - 1, 0));
                    h.assertTrue(FerryBerth.depart(first.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "berth 1 did not leave");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    h.assertTrue(ferryFacing(surface, Direction.NORTH).isPresent(), "no ferry brought them, facing north");
                    // The one in the middle of its cabin.
                    h.assertTrue(first.getFirst().blockPosition().equals(CAMP_PAD.above(2)), "the first is not in the middle of the cabin: the test shows nothing");
                    h.assertFalse(Ferries.aboard(PADS.getLast(), first.getFirst()), "someone in the ferry that brought them is aboard for a pickup");
                    // Someone down there calls, facing east; the pickup's ferry is there at once.
                    ServerPlayer caller = TestPlayers.join(surface, p -> {});
                    caller.teleportTo(surface, CAMP_PAD.getX() + 0.5, CAMP_PAD.getY() + 1, CAMP_PAD.getZ() + 3.5, Direction.EAST.toYRot(), 0);
                    raiders.add(caller);
                    NeoForge.EVENT_BUS.post(new PickupEvent.Called(surface, PADS.getLast(), caller, 0, 400));
                })
                .thenExecuteAfter(30, () -> {
                    Ferry pickup = ferryFacing(surface, Direction.EAST).orElseThrow(() -> new IllegalStateException("no pickup ferry, facing east"));
                    Ferry brought = ferryFacing(surface, Direction.NORTH).orElseThrow();
                    h.assertTrue(pickup.flight().stands(surface.getGameTime()) && brought.flight().leaves() == FerryFlight.STAYS, "the two do not stand there");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(surface, PADS.getLast(), raiders));
                    h.assertTrue(pickup.flight().leaves() != FerryFlight.STAYS, "the pickup's ferry does not leave");
                    h.assertTrue(brought.flight().leaves() == FerryFlight.STAYS, "the ferry that brought them leaves with the pickup");
                    h.assertTrue(raiders.getFirst().getVehicle() instanceof FerrySeat && raiders.getFirst().getDirection().getAxis() == Direction.Axis.Z,
                            "the one going up does not sit across the pickup's ferry, facing east, but faces " + raiders.getFirst().getDirection());
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(surface, PADS.getLast(), raiders));
                    NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(surface, PADS.getLast()));
                    h.assertTrue(brought.flight().leaves() == FerryFlight.STAYS, "the pickup's departing or calling off moves the ferry that brought them");
                    first.forEach(Ferries::arrived);
                })
                .thenExecuteAfter(2, () -> {
                    Ferry brought = ferryFacing(surface, Direction.NORTH).orElseThrow();
                    long leaves = brought.flight().leaves() - surface.getGameTime();
                    h.assertTrue(leaves > 100 && leaves < 130, "all arrived, the ferry that brought them leaves in " + leaves);
                })
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, CAMP_PAD)).isEmpty(), "a ferry is still at the pad"))
                .thenExecute(() -> {
                    raiders.forEach(TestPlayers::leave);
                    campPad(surface, false);
                })
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenSucceed();
    }

    /**
     * Berth 2's countdown ends while the ferry berth 1 brought stands open on the pad, about to leave; by the time those
     * from berth 2 are set down it has gone up. So berth 2 brings its own, facing the way its first passenger did.
     */
    @GameTest(template = ROOM, batch = LATE_PAD, timeoutTicks = TIMEOUT)
    public static void aTripBringsItsOwnFerryOnceTheOneThereHasLeft(GameTestHelper h) {
        ServerLevel surface = surface(h);
        List<ServerPlayer> first = new ArrayList<>(), second = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    campPad(surface, true);
                    for (int i = 0; i < 3; i++) first.add(atBerth(h, 0, i - 1, 0));
                    for (int i = 0; i < 3; i++) second.add(atBerth(h, 1, 0, i - 1));
                    h.assertTrue(FerryBerth.depart(first.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "berth 1 did not leave");
                })
                // So that berth 2 leaves 50 ticks after berth 1's have landed.
                .thenExecuteAfter(FerryBerth.SETS_DOWN + 50 - FerryBerth.COUNTDOWN, () ->
                        h.assertTrue(FerryBerth.depart(second.getFirst(), 1, PodLaunches.CAMP, BlockPos.ZERO), "berth 2 did not leave"))
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> first.forEach(Ferries::arrived))
                .thenWaitUntil(() -> areSeated(h, 1, second))
                .thenExecute(() -> {
                    long now = surface.getGameTime();
                    FerryFlight there = ferryFacing(surface, Direction.NORTH).orElseThrow().flight();
                    h.assertTrue(there.leaves() != FerryFlight.STAYS && now < there.leaves(), "the ferry there is not open and about to leave as berth 2 leaves: the test shows nothing");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : second) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> {
                    h.assertTrue(ferryFacing(surface, Direction.EAST).isPresent(), "berth 2 did not bring its own ferry, facing east as its first passenger did");
                    for (ServerPlayer p : second) {
                        BlockPos off = p.blockPosition().subtract(CAMP_PAD);
                        h.assertTrue(p.getDirection() == Direction.WEST, "someone does not face the ramp of the ferry facing east, but " + p.getDirection());
                        h.assertTrue(off.getY() == 2 && Math.abs(off.getZ()) <= 1 && Math.abs(off.getX()) <= 2, "not aboard the ferry facing east, but " + off + " from the beacon");
                    }
                    second.forEach(Ferries::arrived);
                })
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, CAMP_PAD)).isEmpty(), "a ferry is still at the pad"))
                .thenExecute(() -> campPad(surface, false))
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenSucceed();
    }

    /**
     * One who leaves their seat as berth 1's ferry takes off and steps onto berth 2 goes with berth 2's ferry, while
     * berth 1's is still on its way; and not with berth 1's.
     */
    @GameTest(template = ROOM, batch = LEFT_SEAT, timeoutTicks = TIMEOUT)
    public static void oneWhoLeftTheirSeatGoesFromAnotherBerth(GameTestHelper h) {
        List<ServerPlayer> first = new ArrayList<>();
        ServerPlayer[] off = new ServerPlayer[1];
        h.startSequence()
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    clearBerths(h);
                    for (int i = 0; i < 3; i++) first.add(atBerth(h, 0, i - 1, 0));
                    h.assertTrue(FerryBerth.depart(first.getFirst(), 0, PodLaunches.CAMP, BlockPos.ZERO), "berth 1 did not leave");
                })
                .thenWaitUntil(() -> areSeated(h, 0, first))
                .thenExecute(() -> {
                    off[0] = first.removeLast();
                    off[0].stopRiding();
                    BlockPos two = berth(h, 1).pos();
                    off[0].teleportTo(two.getX() + 0.5, two.getY(), two.getZ() + 0.5);
                    h.assertTrue(FerryBerth.depart(off[0], 1, PodLaunches.CAMP, BlockPos.ZERO), "berth 2 did not leave");
                })
                .thenWaitUntil(() -> areSeated(h, 1, List.of(off[0])))
                .thenExecute(() -> {
                    for (ServerPlayer p : first) h.assertFalse(LANDED.containsKey(p), "berth 1's landed before berth 2 left: the test shows nothing");
                })
                .thenWaitUntil(() -> {
                    for (ServerPlayer p : first) landedAt(h, p, PodLaunches.CAMP);
                })
                .thenExecute(() -> h.assertFalse(LANDED.containsKey(off[0]), "the one who left their seat landed with berth 1's"))
                .thenWaitUntil(() -> landedAt(h, off[0], PodLaunches.CAMP))
                .thenWaitUntil(() -> {
                    waitsAt(h, 0);
                    waitsAt(h, 1);
                })
                .thenSucceed();
    }

    /** The berths are kept with the world, in their order; one from before there could be several reads its one berth. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theBerthsAreKept(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkState state = ArkState.get(server);
        CompoundTag saved = state.save(new CompoundTag(), server.registryAccess());
        ArkState read = ArkState.load(saved, server.registryAccess());
        h.assertTrue(state.berths().size() == 2 && read.berths().equals(state.berths()), "saved and read back, the berths are " + read.berths() + ", not " + state.berths());
        h.assertTrue(read.points().equals(state.points()), "saved and read back, the points are " + read.points());
        // In any order, they are numbered as before.
        ListTag berths = saved.getList("berths", Tag.TAG_COMPOUND);
        berths.add(berths.removeFirst());
        h.assertTrue(ArkState.load(saved, server.registryAccess()).berths().equals(state.berths()), "saved in another order, the berths are numbered otherwise");
        // A world from before kept its one berth among the points.
        ArkState.Spot one = new ArkState.Spot(new BlockPos(5, 201, -7), Direction.EAST.toYRot());
        saved.remove("berths");
        CompoundTag spot = new CompoundTag();
        spot.putLong("pos", one.pos().asLong());
        spot.putFloat("yaw", one.yaw());
        saved.getCompound("points").put(ArkPoint.BERTH.serializedName(), spot);
        ArkState old = ArkState.load(saved, server.registryAccess());
        h.assertTrue(old.berths().equals(List.of(one)) && old.spot(ArkPoint.BERTH).equals(Optional.of(one)), "a world from before has the berths " + old.berths());
        h.assertTrue(old.points().equals(state.points()), "a world from before has the points " + old.points());
        h.succeed();
    }
}
