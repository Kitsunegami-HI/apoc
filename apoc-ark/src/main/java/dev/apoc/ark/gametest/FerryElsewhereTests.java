package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryDesks;
import dev.apoc.ark.ferry.FerryPayloads;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.service.FerryDestinations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * The ferry going where another mod has it go (lib 1.56.0, {@link FerryDestinations}). A stand-in lists the places
 * ({@link StandInDestinations}); the End, far from its island, is where they are. The rest as in {@link FerryBerthTests}.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryElsewhereTests {
    private static final String ROOM = "gametest/room", TRIP = "apoc_ark.ferry_elsewhere", NEVER = "apoc_ark.ferry_elsewhere_never";
    private static final ResourceLocation THERE = ApocArk.id("gametest/there");
    /** Where they are set down: feet, over a floor. */
    private static final BlockPos AT = new BlockPos(3000, 80, 3000);
    private static final Map<ServerPlayer, LandingEvent> LANDED = new HashMap<>();
    private static final Consumer<LandingEvent> LISTENER = e -> LANDED.put(e.player(), e);

    private FerryElsewhereTests() {}

    @BeforeBatch(batch = TRIP)
    public static void beforeTrip(ServerLevel level) {
        FerryBerthTests.beforeCamp(level);
        LANDED.clear();
        NeoForge.EVENT_BUS.addListener(LISTENER);
        StandInDestinations.LISTED.clear();
        StandInDestinations.LISTED.add(new FerryDestinations.Destination(THERE, Component.literal("There"), Component.literal("2 inside")));
        StandInDestinations.choice = null;
    }

    @AfterBatch(batch = TRIP)
    public static void afterTrip(ServerLevel level) {
        StandInDestinations.LISTED.clear();
        StandInDestinations.choice = null;
        NeoForge.EVENT_BUS.unregister(LISTENER);
        FerryBerthTests.afterCamp(level);
    }

    @BeforeBatch(batch = NEVER)
    public static void beforeNever(ServerLevel level) {
        beforeTrip(level);
    }

    @AfterBatch(batch = NEVER)
    public static void afterNever(ServerLevel level) {
        afterTrip(level);
    }

    /** A trip there, as the tests have it. */
    private static final class Trip implements FerryDestinations.Trip {
        /** Who may not go, and who has nowhere there. */
        final Set<ServerPlayer> unwelcome = new HashSet<>(), nowhere = new HashSet<>();
        boolean ready;

        @Override
        public ResourceLocation id() {
            return THERE;
        }

        @Override
        public Component name() {
            return Component.literal("There");
        }

        @Override
        public Optional<Component> refusal(ServerPlayer player) {
            return unwelcome.contains(player) ? Optional.of(Component.translatable("gametest.unwelcome")) : Optional.empty();
        }

        @Override
        public boolean ready() {
            return ready;
        }

        @Override
        public Optional<FerryDestinations.Spot> spot(ServerPlayer player) {
            return nowhere.contains(player) ? Optional.empty() : Optional.of(new FerryDestinations.Spot(GlobalPos.of(Level.END, AT), 135));
        }
    }

    private static FerryPayloads.FerryChoice choice(BlockPos desk, ResourceLocation to) {
        return new FerryPayloads.FerryChoice(desk, to, BlockPos.ZERO);
    }

    private static boolean loaded(ServerLevel there) {
        ChunkPos at = new ChunkPos(AT);
        return there.getChunkSource().getChunkNow(at.x, at.z) != null;
    }

    /**
     * It is listed on the ferry's screen as its mod has it, and once chosen that mod is told, with the ferry. That leaves
     * only for one who is still by it, and not with the pod bay down, nor for one the mod has not. Then it counts down,
     * waits at its berth until the place is ready, and takes who may go; with nowhere to go they stay. Those it takes come
     * down where the mod says, facing as it says, their companions with them; and the landing is told of with the trip's
     * id. The ground there is held loaded meanwhile, and let go of after.
     */
    @GameTest(template = ROOM, batch = TRIP, timeoutTicks = 4000)
    public static void itFliesWhereAnotherModHasIt(GameTestHelper h) {
        ServerLevel there = h.getLevel().getServer().getLevel(Level.END);
        Trip trip = new Trip();
        List<ServerPlayer> going = new ArrayList<>(), staying = new ArrayList<>();
        List<Wolf> wolf = new ArrayList<>();
        // Late gets a seat, but by the time they would be set down there is nowhere for them.
        ServerPlayer[] late = new ServerPlayer[1];
        h.startSequence()
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenExecute(() -> {
                    FerryBerthTests.clearBerths(h);
                    for (BlockPos p : BlockPos.betweenClosed(AT.offset(-3, -1, -3), AT.offset(3, -1, 3))) there.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
                    for (int i = 0; i < 2; i++) going.add(FerryBerthTests.atBerth(h, 0, i, 0));
                    late[0] = FerryBerthTests.atBerth(h, 0, 0, 2);
                    for (int i = 0; i < 2; i++) staying.add(FerryBerthTests.atBerth(h, 0, i, -2));
                    trip.unwelcome.add(staying.get(0));
                    trip.nowhere.add(staying.get(1));
                    ServerPlayer player = going.getFirst();
                    BlockPos desk = FerryBerthTests.desk(h, 0);
                    ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(FerryPayloads.OpenFerryScreen.TYPE.id());
                    FerryBerthTests.sent(player);
                    FerryDesks.open(player, desk);
                    h.assertTrue(FerryBerthTests.sent(player).more().equals(List.of(StandInDestinations.LISTED)), "the screen does not list it");

                    h.assertFalse(FerryDesks.choose(player, choice(desk, ApocArk.id("gametest/nowhere"))), "one that is not listed was chosen");
                    h.assertTrue(StandInDestinations.choice == null && FerryBerthTests.sent(player).lines().equals(List.of("apoc_ark.ferry.no_longer")), "the choice of one that is not listed was told, or he was not");
                    h.assertTrue(FerryDesks.choose(player, choice(desk, THERE)), "it could not be chosen");
                    StandInDestinations.Choice chosen = StandInDestinations.choice;
                    h.assertTrue(chosen != null && chosen.player() == player && chosen.id().equals(THERE), "its mod was told " + chosen);
                    FerryDestinations.Ferry ferry = chosen.ferry();
                    FerryBerthTests.sent(player);

                    player.teleportTo(player.getX() + 40, player.getY(), player.getZ());
                    h.assertFalse(ferry.depart(player, trip), "it left for one who has gone from the desk");
                    BlockPos berth = FerryBerthTests.berth(h, 0).pos();
                    player.teleportTo(berth.getX() + 0.5, berth.getY(), berth.getZ() + 0.5);
                    HullModules.set(player.server, HullModule.POD_BAY, 0);
                    try {
                        h.assertFalse(ferry.depart(player, trip), "it left with the pod bay down");
                    } finally {
                        HullModules.set(player.server, HullModule.POD_BAY, HullModules.FULL);
                    }
                    h.assertFalse(ferry.depart(staying.getFirst(), trip), "it left for one its mod refuses");
                    h.assertTrue(FerryBerthTests.sent(player).lines().equals(List.of("apoc_ark.ferry.too_far", "apoc_ark.module.pod_bay_down_ferry")), "he was not told why it stays");
                    h.assertTrue(ferry.depart(player, trip), "it did not leave");
                    h.assertFalse(ferry.depart(player, trip) || FerryBerth.depart(going.get(1), 0, PodLaunches.CAMP, BlockPos.ZERO), "it was sent off twice");
                    wolf.add(FerryAboardTests.wolf(player, berth.offset(1, 0, 1)));
                    FerryBerthTests.sent(staying.get(0));
                    FerryBerthTests.sent(staying.get(1));
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN + 60, () -> {
                    FerryBerthTests.waitsAt(h, 0);
                    h.assertTrue(going.stream().noneMatch(ServerPlayer::isPassenger), "it leaves for a place that is not ready");
                    trip.ready = true;
                })
                .thenWaitUntil(() -> h.assertTrue(going.stream().allMatch(ServerPlayer::isPassenger) && late[0].isPassenger(), "they do not sit in it, once the place is ready"))
                .thenExecute(() -> {
                    h.assertTrue(staying.stream().noneMatch(ServerPlayer::isPassenger), "one who may not go sits in it");
                    h.assertTrue(FerryBerthTests.sent(staying.get(0)).lines().contains("gametest.unwelcome") && FerryBerthTests.sent(staying.get(1)).lines().contains("apoc_ark.ferry.no_site"), "they were not told why");
                    trip.nowhere.add(late[0]);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(loaded(there), "the ground there is not loaded for them")))
                .thenWaitUntil(() -> h.assertTrue(LANDED.keySet().containsAll(going), "they have not landed"))
                .thenExecute(() -> {
                    for (ServerPlayer p : going) {
                        LandingEvent landed = LANDED.get(p);
                        h.assertTrue(p.level() == there && p.blockPosition().equals(AT) && landed.landing().equals(AT) && landed.pod().equals(THERE), "someone landed at " + p.position() + ", told as " + landed.landing() + " by " + landed.pod());
                        h.assertTrue(p.getYRot() == 135 && p.getVehicle() == null, "someone faces " + p.getYRot());
                        h.assertFalse(TestPlayers.has(p, ArkMilestones.FERRY), "it counts as going down to the ground");
                    }
                    h.assertTrue(LANDED.size() == 2 && late[0].level().dimension() == Level.NETHER && late[0].getVehicle() == null, "one with nowhere to go went, or sits there still");
                    h.assertTrue(FerryBerthTests.sent(late[0]).lines().contains("apoc_ark.ferry.no_site"), "one with nowhere to go was not told");
                })
                .thenWaitUntil(Waits.eachTick(() -> {
                    List<Mob> with = FerryAboardTests.theirs(going.getFirst());
                    h.assertTrue(with.size() == 1 && with.getFirst().distanceTo(going.getFirst()) < 5, "his companion is not with him");
                }))
                .thenExecute(() -> {
                    FerryAboardTests.theirs(going.getFirst()).forEach(Mob::discard);
                    StandInDuty.hire(wolf.getFirst(), null);
                    going.forEach(TestPlayers::leave);
                    TestPlayers.leave(late[0]);
                    staying.forEach(TestPlayers::leave);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(loaded(there), "the ground there is held loaded for good")))
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenSucceed();
    }

    /** One that is never ready is not waited for for ever: the ferry stays, whoever stands there is told, and it goes elsewhere again. */
    @GameTest(template = ROOM, batch = NEVER, timeoutTicks = 4000)
    public static void itDoesNotWaitForEver(GameTestHelper h) {
        ServerPlayer[] player = new ServerPlayer[1];
        h.startSequence()
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenExecute(() -> {
                    FerryBerthTests.clearBerths(h);
                    player[0] = FerryBerthTests.atBerth(h, 0, 0, 0);
                    h.assertTrue(FerryDesks.choose(player[0], choice(FerryBerthTests.desk(h, 0), THERE)) && StandInDestinations.choice.ferry().depart(player[0], new Trip()), "it did not leave");
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN + 590, () -> {
                    h.assertFalse(FerryBerth.depart(player[0], 0, PodLaunches.CAMP, BlockPos.ZERO), "it gave up early");
                    FerryBerthTests.sent(player[0]);
                })
                .thenExecuteAfter(20, () -> {
                    h.assertTrue(LANDED.isEmpty() && !player[0].isPassenger(), "it left for a place that never was ready");
                    h.assertTrue(FerryBerthTests.sent(player[0]).lines().equals(List.of("apoc_ark.ferry.no_site")), "nobody was told that it stays");
                    h.assertTrue(FerryBerth.depart(player[0], 0, PodLaunches.CAMP, BlockPos.ZERO), "it goes nowhere now");
                    TestPlayers.leave(player[0]);
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN + 5, () -> FerryBerthTests.waitsAt(h, 0))
                .thenSucceed();
    }
}
