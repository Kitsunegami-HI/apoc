package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryDesks;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.ferry.FerryPayloads;
import dev.apoc.ark.ferry.FerrySeat;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.CraftCabin;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * What one does aboard a ferry that stands: sit down on its benches, work the panel at its helm, have one's companions
 * come in and sit too; and going down in it with them. Wolves stand in for those (apoc-companion is not there).
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryAboardTests {
    private static final String ROOM = "gametest/room";
    /** Each has a berth, and those on both, to itself. */
    static final String CREW = "apoc_ark.ferry_crew", PANEL = "apoc_ark.ferry_panel", LEFT = "apoc_ark.ferry_left";
    private static final int DOWN = 8;

    private FerryAboardTests() {}

    @BeforeBatch(batch = CREW)
    public static void beforeCrew(ServerLevel level) {
        FerryBerthTests.beforeCamp(level);
    }

    @AfterBatch(batch = CREW)
    public static void afterCrew(ServerLevel level) {
        FerryBerthTests.afterCamp(level);
    }

    @AfterBatch(batch = PANEL)
    public static void afterPanel(ServerLevel level) {
        FerryBerthTests.afterCamp(level);
    }

    @BeforeBatch(batch = PANEL)
    public static void beforePanel(ServerLevel level) {
        FerryBerthTests.beforeCamp(level);
    }

    @BeforeBatch(batch = LEFT)
    public static void beforeLeft(ServerLevel level) {
        FerryBerthTests.beforeCamp(level);
    }

    @AfterBatch(batch = LEFT)
    public static void afterLeft(ServerLevel level) {
        FerryBerthTests.afterCamp(level);
    }

    /** What {@code ferry} has to use that says {@code key}: a bench has a piece for each place, in their order. */
    private static List<FerryHull> used(Ferry ferry, String key) {
        return ferry.level().getEntitiesOfClass(FerryHull.class, AABB.ofSize(ferry.position(), 12, 12, 12),
                p -> p.partOf(ferry) && p.use() != null && p.use().getString().equals(Component.translatable(key).getString()))
                .stream().sorted(Comparator.comparingInt(Entity::getId)).toList();
    }

    private static boolean uses(FerryHull piece, ServerPlayer player) {
        return piece.interact(player, InteractionHand.MAIN_HAND) == InteractionResult.CONSUME;
    }

    /** Someone else there, in the cabin. */
    private static ServerPlayer another(FerryHullTests.Scene s, double left, double up, double stern) {
        ServerPlayer player = TestPlayers.join(s.h().getLevel(), p -> {});
        Vec3 at = s.place(left, up, stern);
        player.teleportTo(at.x, at.y, at.z);
        return player;
    }

    /**
     * Six sit on its benches, three to a side, facing each other, a place each: one taken is not to be had, nor any by
     * someone outside. Whoever crouches gets up, onto the floor before it; as it leaves without them, all do.
     */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void sixSitOnItsBenches(GameTestHelper h) {
        FerryHullTests.Scene s = FerryHullTests.Scene.call(h, Direction.EAST, 0);
        List<ServerPlayer> sit = new ArrayList<>();
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    List<FerryHull> benches = used(s.ferry(), "apoc_ark.ferry.bench");
                    h.assertTrue(benches.size() == 6, "places on its benches: " + benches.size());
                    ServerPlayer outside = another(s, 3, 0, 0);
                    h.assertFalse(uses(benches.getFirst(), outside) || outside.isPassenger(), "someone outside sat down in it");
                    for (FerryHull bench : benches) {
                        ServerPlayer player = another(s, 0, 1, 0);
                        h.assertTrue(uses(bench, player) && player.getVehicle() instanceof FerrySeat && player.getVehicle().shouldRiderSit(), "someone could not sit down");
                        h.assertTrue(Math.abs(s.off(player).x) > 1 && s.off(player).closerThan(s.off(bench), 0.8), "they sit at " + s.off(player) + ", not on " + s.off(bench));
                        sit.add(player);
                    }
                    ServerPlayer late = another(s, 0, 1, 0);
                    h.assertFalse(uses(benches.getFirst(), late) || late.isPassenger(), "two sit in one place");
                    h.assertTrue(sit.stream().map(Entity::position).distinct().count() == 6 && sit.stream().filter(p -> s.off(p).x > 0).count() == 3, "not three to a side");
                    for (ServerPlayer p : sit) {
                        double turn = Math.abs(Mth.wrapDegrees(p.getYRot() - s.facing().toYRot() - (s.off(p).x > 0 ? 90 : -90)));
                        h.assertTrue(turn < 1, "someone does not face the other bench, but " + p.getYRot());
                        h.assertFalse(p.isInvulnerableTo(p.damageSources().generic()), "nothing hurts someone who only sits there");
                    }
                    sit.getFirst().setShiftKeyDown(true);
                })
                .thenExecuteAfter(3, () -> {
                    ServerPlayer up = sit.getFirst();
                    up.doTick();
                    h.assertTrue(!up.isPassenger() && Math.abs(s.off(up).y - 1) < 0.02 && Math.abs(s.off(up).x) < 0.7, "one who crouches does not get up onto its floor: " + s.off(up));
                    h.assertTrue(sit.subList(1, 6).stream().allMatch(Entity::isPassenger), "others got up too");
                    s.leave();
                })
                .thenExecuteAfter(3, () -> h.assertTrue(sit.stream().noneMatch(Entity::isPassenger), "someone it leaves without still sits in it"))
                .thenSucceed();
    }

    /**
     * Those who come aboard after someone (lib {@link CraftCabin}): each is shown to a free place, takes it once beside it,
     * and leaves benches for the players who stand; the benches full, they stand by the doors. As it leaves they get out.
     */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void followersTakePlaces(GameTestHelper h) {
        FerryHullTests.Scene s = FerryHullTests.Scene.call(h, Direction.NORTH, 0);
        CraftCabin cabin = CraftCabin.get();
        List<Vindicator> all = new ArrayList<>();
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    s.put(3, 0, 0);
                    h.assertTrue(!cabin.aboard(s.player()) && cabin.placeWith(s.player()).isEmpty(), "someone beside it is aboard");
                    s.put(0, 1, 0);
                    h.assertTrue(cabin.aboard(s.player()), "someone in it is not aboard");
                    for (int i = 0; i < 7; i++) {
                        Vindicator mob = s.mob(EntityType.VINDICATOR, 4, 0, 0);
                        all.add(mob);
                        h.assertFalse(cabin.takePlace(s.player(), mob), "one far off took a place");
                        Vec3 to = cabin.placeWith(s.player()).orElseThrow(() -> new GameTestAssertException("no place for them"));
                        mob.moveTo(to);
                        h.assertTrue(cabin.takePlace(s.player(), mob) && cabin.placed(mob) && cabin.placedWith(s.player(), mob) && !cabin.takenAlong(mob), "one beside a place did not take it");
                    }
                    // One bench is left for him.
                    h.assertTrue(all.stream().filter(m -> m.getVehicle().shouldRiderSit()).count() == 5, "not five of them sit");
                    h.assertTrue(all.stream().map(Entity::position).distinct().count() == 7, "two of them are in one place");
                    s.put(3, 0, 0);
                    h.assertTrue(cabin.placed(all.getFirst()) && !cabin.placedWith(s.player(), all.getFirst()), "one in it has a place with someone who has gone out");
                    all.getFirst().stopRiding();
                    h.assertTrue(!cabin.placed(all.getFirst()) && cabin.aboard(all.getFirst()), "one who gets up is not in the cabin: " + s.off(all.getFirst()));
                    s.leave();
                })
                .thenExecuteAfter(3, () -> h.assertTrue(all.stream().noneMatch(Entity::isPassenger), "someone it leaves without is still in it"))
                .thenExecute(() -> all.forEach(Entity::discard))
                .thenSucceed();
    }

    /**
     * The world is saved and read back with one sitting there: they are saved with their seat, which the ferry is not, and
     * back in the world they are off it at once.
     */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void whoeverSitsThereIsSaved(GameTestHelper h) {
        FerryHullTests.Scene s = FerryHullTests.Scene.call(h, Direction.SOUTH, 0);
        Vindicator[] mob = new Vindicator[1];
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    s.put(0, 1, 0);
                    mob[0] = s.mob(EntityType.VINDICATOR, 0, 1, 0);
                    mob[0].moveTo(CraftCabin.get().placeWith(s.player()).orElseThrow());
                    h.assertTrue(CraftCabin.get().takePlace(s.player(), mob[0]), "it could not sit down");
                    Entity seat = mob[0].getVehicle();
                    CompoundTag saved = new CompoundTag();
                    h.assertTrue(seat.shouldBeSaved() && seat.save(saved), "its seat is not saved, nor is it");
                    seat.getSelfAndPassengers().toList().forEach(Entity::discard);
                    Entity back = EntityType.loadEntityRecursive(saved, h.getLevel(), e -> e);
                    h.assertTrue(back != null && h.getLevel().tryAddFreshEntityWithPassengers(back), "its seat did not come back");
                    h.assertTrue(h.getLevel().getEntity(mob[0].getUUID()) instanceof Vindicator there && there.getVehicle() == back, "it did not come back in it");
                })
                .thenExecuteAfter(3, () -> {
                    Entity there = h.getLevel().getEntity(mob[0].getUUID());
                    h.assertTrue(there != null && there.isAlive() && !there.isPassenger() && CraftCabin.get().aboard(there), "it is not up again in the cabin");
                    there.discard();
                    s.leave();
                })
                .thenSucceed();
    }

    /**
     * The panel at the helm: at its berth it opens the ferry's screen, for its own berth, and what is chosen there sends
     * it off, as long as one is in it; on a pad it only says that it goes nowhere from there.
     */
    @GameTest(template = ROOM, batch = PANEL, timeoutTicks = 400)
    public static void thePanelSendsOffItsOwnFerry(GameTestHelper h) {
        ServerPlayer[] pilot = new ServerPlayer[1];
        h.startSequence()
                .thenWaitUntil(() -> {
                    FerryBerthTests.waitsAt(h, 0);
                    FerryBerthTests.waitsAt(h, 1);
                })
                .thenExecute(() -> {
                    FerryBerthTests.clearBerths(h);
                    pilot[0] = aboard(h, 1);
                })
                .thenWaitUntil(() -> ferryAt(pilot[0].serverLevel(), FerryBerthTests.berth(h, 1).pos()))
                .thenExecute(() -> {
                    ServerPlayer player = pilot[0];
                    ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(FerryPayloads.OpenFerryScreen.TYPE.id());
                    FerryBerthTests.sent(player);
                    BlockPos two = FerryBerthTests.berth(h, 1).pos(), one = FerryBerthTests.berth(h, 0).pos();
                    h.assertTrue(uses(used(ferryAt(player.serverLevel(), two), "apoc_ark.ferry.panel").getFirst(), player), "the panel does nothing");
                    h.assertTrue(FerryBerthTests.sent(player).screens().equals(List.of(2)), "it did not open the screen for berth 2");
                    h.assertFalse(FerryDesks.choose(player, new FerryPayloads.FerryChoice(one.below(), PodLaunches.CAMP, BlockPos.ZERO)), "they sent off a ferry they are not in");
                    player.teleportTo(two.getX() + 3.5, two.getY(), two.getZ() + 3.5);
                    h.assertFalse(FerryDesks.choose(player, new FerryPayloads.FerryChoice(two.below(), PodLaunches.CAMP, BlockPos.ZERO)), "someone beside the ferry sent it off by its panel");
                    player.teleportTo(two.getX() + 0.5, two.getY() + 1, two.getZ() + 0.5);
                    h.assertTrue(FerryDesks.choose(player, new FerryPayloads.FerryChoice(two.below(), PodLaunches.CAMP, BlockPos.ZERO)), "the one at the helm did not send it off");
                    TestPlayers.leave(player);
                })
                .thenExecuteAfter(FerryBerth.COUNTDOWN + 5, () -> FerryBerthTests.waitsAt(h, 1))
                .thenSucceed();
    }

    @GameTest(template = ROOM)
    public static void onAPadThePanelGoesNowhere(GameTestHelper h) {
        FerryHullTests.Scene s = FerryHullTests.Scene.call(h, Direction.WEST, 0);
        h.runAfterDelay(DOWN, () -> {
            s.put(0, 1, -2);
            FerryBerthTests.sent(s.player());
            h.assertTrue(uses(used(s.ferry(), "apoc_ark.ferry.panel").getFirst(), s.player()), "the panel does nothing");
            FerryBerthTests.Sent sent = FerryBerthTests.sent(s.player());
            h.assertTrue(sent.screens().isEmpty() && sent.lines().equals(List.of("apoc_ark.ferry.panel_away")), "it says " + sent);
            s.leave();
            h.succeed();
        });
    }

    /**
     * Going down with companions: those on duty go wherever aboard they are, not one off duty nor somebody else's. They
     * sit with him as it takes off, a place each, whoever sat there already keeping theirs, and stay in it; and they sit
     * in the ferry down there as he gets out of it, not on top of him.
     */
    @GameTest(template = ROOM, batch = CREW, timeoutTicks = 2400)
    public static void companionsGoDownWithHim(GameTestHelper h) {
        List<Wolf> crew = new ArrayList<>(), others = new ArrayList<>();
        ServerPlayer[] him = new ServerPlayer[1], neighbour = new ServerPlayer[1];
        Vec3[] sat = new Vec3[1];
        h.startSequence()
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenExecute(() -> {
                    FerryBerthTests.clearBerths(h);
                    FerryBerthTests.campPad(FerryBerthTests.surface(h), true);
                    him[0] = aboard(h, 0);
                })
                .thenWaitUntil(() -> ferryAt(him[0].serverLevel(), FerryBerthTests.berth(h, 0).pos()))
                .thenExecute(() -> {
                    ServerPlayer player = him[0];
                    BlockPos berth = FerryBerthTests.berth(h, 0).pos();
                    for (int i = 0; i < 3; i++) crew.add(wolf(player, berth.offset(0, 0, i == 2 ? 14 : 0)));
                    others.add(wolf(player, berth.offset(0, 0, 0)));
                    StandInDuty.offDuty(others.getFirst(), true);
                    // Beside the berth: they stay, and what stays there stays loaded.
                    neighbour[0] = FerryBerthTests.atBerth(h, 0, 0, 5);
                    others.add(wolf(neighbour[0], berth.offset(1, 0, 3)));
                    h.assertTrue(uses(used(ferryAt(player.serverLevel(), berth), "apoc_ark.ferry.bench").get(4), player), "he could not sit down");
                    sat[0] = player.position();
                    h.assertTrue(FerryDesks.choose(player, new FerryPayloads.FerryChoice(berth.below(), PodLaunches.CAMP, BlockPos.ZERO)), "the ferry did not leave");
                })
                .thenWaitUntil(() -> h.assertTrue(crew.stream().allMatch(w -> CraftCabin.get().takenAlong(w)), "his companions are not all seated"))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(him[0].position().equals(sat[0]) && CraftCabin.get().takenAlong(him[0]), "he did not keep his place");
                    h.assertTrue(Stream.concat(crew.stream(), Stream.of(him[0])).map(Entity::position).distinct().count() == 4, "two of them are in one place");
                    h.assertTrue(crew.stream().allMatch(w -> w.getVehicle().shouldRiderSit()), "one of them stands with room on the benches");
                    h.assertTrue(others.stream().noneMatch(Entity::isPassenger), "one who does not go sits in it");
                })
                .thenWaitUntil(() -> FerryBerthTests.landedAt(h, him[0], PodLaunches.CAMP))
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(theirs(him[0]).size() == 3, "with him are " + theirs(him[0]).size() + " of his 3 companions")))
                .thenExecuteAfter(2, () -> {
                    List<Mob> there = theirs(him[0]);
                    h.assertTrue(there.stream().allMatch(w -> CraftCabin.get().placed(w) && !CraftCabin.get().takenAlong(w)), "they do not sit in the ferry down there");
                    h.assertTrue(there.stream().map(Entity::position).distinct().count() == 3, "two of them came down in one place");
                    h.assertTrue(others.stream().noneMatch(Entity::isRemoved), "one who should have stayed went along");
                    there.forEach(Entity::discard);
                    StandInDuty.offDuty(others.getFirst(), false);
                    Stream.concat(crew.stream(), others.stream()).forEach(w -> {
                        StandInDuty.hire(w, null);
                        w.discard();
                    });
                    TestPlayers.leave(neighbour[0]);
                    Ferries.arrived(him[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(Ferries.visiting(GlobalPos.of(Level.OVERWORLD, FerryBerthTests.CAMP_PAD)).isEmpty(), "the ferry is still at the pad"))
                .thenExecute(() -> FerryBerthTests.campPad(FerryBerthTests.surface(h), false))
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenSucceed();
    }

    /** Nobody it took is left to go down: his companion is off its seat too, on the ark, and not flown away with the ferry. */
    @GameTest(template = ROOM, batch = LEFT, timeoutTicks = 1200)
    public static void companionsOfOneWhoLeavesItStay(GameTestHelper h) {
        ServerPlayer[] him = new ServerPlayer[1];
        Wolf[] wolf = new Wolf[1];
        BlockPos berth = FerryBerthTests.berth(h, 0).pos();
        h.startSequence()
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenExecute(() -> {
                    FerryBerthTests.clearBerths(h);
                    him[0] = aboard(h, 0);
                })
                .thenWaitUntil(() -> ferryAt(him[0].serverLevel(), berth))
                .thenExecute(() -> {
                    wolf[0] = wolf(him[0], berth);
                    h.assertTrue(FerryBerth.depart(him[0], 0, PodLaunches.CAMP, BlockPos.ZERO), "the ferry did not leave");
                })
                .thenWaitUntil(() -> h.assertTrue(CraftCabin.get().takenAlong(wolf[0]) && CraftCabin.get().takenAlong(him[0]), "they are not seated"))
                .thenExecute(() -> {
                    him[0].stopRiding();
                    him[0].teleportTo(berth.getX() + 0.5, berth.getY(), berth.getZ() + 5.5);
                })
                .thenWaitUntil(() -> h.assertFalse(CraftCabin.get().placed(wolf[0]), "his companion is still in its seat"))
                .thenExecute(() -> {
                    h.assertFalse(him[0].serverLevel().getEntitiesOfClass(Ferry.class, new AABB(berth).inflate(1)).isEmpty(), "it was let off only once the ferry had gone");
                    h.assertTrue(wolf[0].isAlive() && wolf[0].level() == him[0].level() && wolf[0].distanceToSqr(Vec3.atBottomCenterOf(berth)) < 9, "his companion is not on the berth");
                    StandInDuty.hire(wolf[0], null);
                    wolf[0].discard();
                })
                .thenWaitUntil(() -> FerryBerthTests.waitsAt(h, 0))
                .thenSucceed();
    }

    /** A pickup takes those who go with whom it takes: they sit in it too as it flies off, down to the last of a file behind him. */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void aPickupSeatsCompanionsToo(GameTestHelper h) {
        FerryHullTests.Scene s = FerryHullTests.Scene.call(h, Direction.NORTH, 0);
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    s.put(0, 1, 0);
                    ServerPlayer player = s.player();
                    Wolf near = wolf(player, BlockPos.containing(s.place(3, 0, 0))), last = wolf(player, BlockPos.containing(s.place(0, 0, 17))), far = wolf(player, BlockPos.containing(s.place(0, 0, 23)));
                    NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(h.getLevel(), s.pad(), List.of(player)));
                    h.assertTrue(CraftCabin.get().takenAlong(player) && CraftCabin.get().takenAlong(near), "he and his companion do not sit in it");
                    h.assertTrue(CraftCabin.get().takenAlong(last), "the last of the file, seventeen blocks off, does not sit in it");
                    h.assertFalse(far.isPassenger(), "one twenty-three blocks off sits in it");
                    for (Wolf w : List.of(near, last, far)) {
                        StandInDuty.hire(w, null);
                        w.discard();
                    }
                    s.leave();
                })
                .thenSucceed();
    }

    /** A player in the cabin of the ferry at berth {@code index + 1}. */
    private static ServerPlayer aboard(GameTestHelper h, int index) {
        ServerPlayer player = FerryBerthTests.atBerth(h, index, 0, 0);
        player.teleportTo(player.getX(), player.getY() + 1, player.getZ());
        return player;
    }

    /** The ferry on {@code pad}, with all its pieces; fails while it is not there. */
    private static Ferry ferryAt(ServerLevel level, BlockPos pad) {
        List<Ferry> there = level.getEntitiesOfClass(Ferry.class, new AABB(pad).inflate(1));
        if (there.isEmpty() || used(there.getFirst(), "apoc_ark.ferry.panel").isEmpty()) throw new GameTestAssertException("no ferry at " + pad);
        return there.getFirst();
    }

    /** A wolf {@code owner} has taken on, as a companion. */
    private static Wolf wolf(ServerPlayer owner, BlockPos at) {
        Wolf wolf = EntityType.WOLF.create(owner.serverLevel());
        wolf.moveTo(Vec3.atBottomCenterOf(at));
        wolf.tame(owner);
        wolf.setOrderedToSit(false);
        wolf.setPersistenceRequired();
        wolf.removeFreeWill();
        owner.serverLevel().addFreshEntity(wolf);
        StandInDuty.hire(wolf, owner.getUUID());
        return wolf;
    }

    private static List<Mob> theirs(ServerPlayer player) {
        return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8), e -> player.getUUID().equals(CompanionQuery.get().ownerOf(e)));
    }
}
