package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramSeat;
import dev.apoc.ark.tram.TramShape;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.Trams;
import dev.apoc.lib.service.Trams.Onward;
import dev.apoc.lib.service.Trams.Side;
import dev.apoc.lib.service.Trams.Track;
import dev.apoc.lib.service.Trams.Trip;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The tram: coming, standing, taking people on to another track in the same places, and what is in its way. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class TramTests {
    private static final int BEFORE = 30, AFTER = 30;

    private TramTests() {}

    /** A trip by what is given; it counts who it brought, and whether it is over. */
    private static final class Told implements Trip {
        final List<ServerPlayer> brought = new ArrayList<>();
        final Predicate<Trams.Tram> goes;
        final Supplier<Optional<Onward>> onward;
        /** The place all companions leave with it; nowhere by default. */
        AABB place = new AABB(0, 0, 0, 0, 0, 0);
        boolean over;

        Told(Predicate<Trams.Tram> goes, Supplier<Optional<Onward>> onward) {
            this.goes = goes;
            this.onward = onward;
        }

        @Override
        public Component board() {
            return Component.literal("test");
        }

        @Override
        public boolean goes(Trams.Tram tram) {
            return goes.test(tram);
        }

        @Override
        public Optional<Onward> onward(Trams.Tram tram) {
            return onward.get();
        }

        @Override
        public void brought(ServerPlayer player, Trams.Tram tram) {
            brought.add(player);
        }

        @Override
        public boolean leaves(Entity one) {
            return place.contains(one.position());
        }

        @Override
        public void over(Trams.Tram tram) {
            over = true;
        }
    }

    /** A track {@code up} over the test's room, along +z, a platform on its left: +x. */
    private static Track track(GameTestHelper h, int up) {
        ServerLevel level = h.getLevel();
        BlockPos stop = h.absolutePos(new BlockPos(3, up, 3));
        level.getEntitiesOfClass(Tram.class, new AABB(stop).inflate(60)).forEach(Entity::discard);
        level.players().forEach(BoatTests::hears);
        for (BlockPos p : BlockPos.betweenClosed(stop.offset(-3, -1, -BEFORE), stop.offset(6, 5, AFTER))) {
            boolean platform = p.getX() >= stop.getX() + 2 && p.getY() == stop.getY() && Math.abs(p.getZ() - stop.getZ()) <= 9;
            level.setBlock(p, (platform || p.getY() < stop.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int x = stop.getX() - 16 >> 4; x <= stop.getX() + 16 >> 4; x++) for (int z = stop.getZ() - BEFORE >> 4; z <= stop.getZ() + AFTER >> 4; z++) level.setChunkForced(x, z, true);
        return new Track(stop, Direction.SOUTH, Side.LEFT, BEFORE, AFTER);
    }

    private static void free(GameTestHelper h, Track track) {
        ServerLevel level = h.getLevel();
        for (int x = track.stop().getX() - 16 >> 4; x <= track.stop().getX() + 16 >> 4; x++) for (int z = track.stop().getZ() - BEFORE >> 4; z <= track.stop().getZ() + AFTER >> 4; z++) level.setChunkForced(x, z, false);
    }

    private static Tram of(Trams.Tram tram) {
        return (Tram) tram.entity();
    }

    private static Vec3 in(Entity e, Tram tram) {
        return Carrying.place(e, tram);
    }

    /** One stands in it and one sits; they come out of the dark in the same places in another, which lets them out at its own platform. */
    @GameTest(template = BoatTests.ROOM, batch = "tram-trip", timeoutTicks = 1400)
    public static void itTakesThemOn(GameTestHelper h) {
        Track from = track(h, 60), to = track(h, 90);
        ServerLevel level = h.getLevel();
        ServerPlayer stands = BoatTests.hears(TestPlayers.join(level, p -> {})), sits = BoatTests.hears(TestPlayers.join(level, p -> {}));
        Told there = new Told(tram -> tram.riders().isEmpty() && tram.stood() > 20, Optional::empty), here = new Told(tram -> tram.stood() > 30, () -> Optional.of(new Onward(level, to, there)));
        Tram tram = of(Trams.get().send(level, from, here).orElseThrow());
        Vec3 place = new Vec3(0.3, TramShape.FLOOR, 1.7);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(tram.stood() > 0, "it does not stand yet"))
                .thenExecute(() -> {
                    h.assertTrue(tram.pose().in(Vec3.atBottomCenterOf(from.stop())).length() < 1e-6, "it stands at " + tram.position());
                    h.assertTrue(tram.openSide() == Side.LEFT && tram.seats().size() == TramShape.SEATS, "its doors are shut");
                    Carrying.put(stands, tram, place, 30);
                    Carrying.put(sits, tram, new Vec3(0, TramShape.FLOOR, 0), 0);
                    h.assertTrue(sits.startRiding(tram.seats().get(6)), "they cannot sit down");
                    h.assertTrue(tram.riders().size() == 2 && CraftCabin.get().aboard(stands) && CraftCabin.get().aboard(sits), "in it are " + tram.riders());
                })
                .thenWaitUntil(() -> h.assertTrue(!there.brought.isEmpty(), "they are nowhere yet"))
                .thenExecute(() -> {
                    h.assertTrue(there.brought.containsAll(List.of(stands, sits)), "it brought " + there.brought);
                    Tram next = (Tram) Aboard.deck(stands);
                    h.assertTrue(next != null && next != tram && Aboard.deck(sits) == next, "they are not in the next");
                    h.assertTrue(in(stands, next).distanceTo(place) < 1e-3, "one stands at " + in(stands, next));
                    h.assertTrue(sits.getVehicle() instanceof TramSeat seat && seat.tram() == next && next.seats().indexOf(seat) == 6, "one does not sit where they did");
                    h.assertTrue(!next.open() && !next.lit(), "it is there already, or its lamps are on");
                })
                .thenWaitUntil(() -> h.assertTrue(Aboard.deck(stands) instanceof Tram next && next.stood() > 0, "it does not stand yet"))
                .thenExecute(() -> {
                    Tram next = (Tram) Aboard.deck(stands);
                    h.assertTrue(next.lit() && next.pose().in(Vec3.atBottomCenterOf(to.stop())).length() < 1e-6, "it stands at " + next.position());
                    h.assertTrue(in(stands, next).distanceTo(place) < 1e-3, "on the way they came to " + in(stands, next));
                    sits.stopRiding();
                    for (ServerPlayer player : List.of(stands, sits)) player.teleportTo(to.stop().getX() + 4.5, to.stop().getY() + 1, to.stop().getZ() + 0.5);
                    h.assertTrue(Aboard.deck(stands) == null && Aboard.deck(sits) == null, "they are still in it");
                })
                .thenWaitUntil(() -> h.assertTrue(here.over && there.over && tram.isRemoved(), "they are still about"))
                .thenExecute(() -> {
                    h.assertTrue(level.getEntitiesOfClass(TramSeat.class, new AABB(from.stop()).inflate(80)).isEmpty(), "its seats are still there");
                    for (ServerPlayer player : List.of(stands, sits)) TestPlayers.leave(player);
                    free(h, from);
                    free(h, to);
                }).thenSucceed();
    }

    /** Out in the world those who go with a player anywhere do: one told to wait far off stays, and holds the place. */
    @GameTest(template = BoatTests.ROOM, batch = "tram-companions", timeoutTicks = 1400)
    public static void thoseFarOffStay(GameTestHelper h) {
        companions(h, false);
    }

    /** From within the dream all do, wherever they are, whatever they were told and however they are; but not one whose own player stays there. */
    @GameTest(template = BoatTests.ROOM, batch = "tram-everybody", timeoutTicks = 1400)
    public static void allOfThemCome(GameTestHelper h) {
        companions(h, true);
    }

    private static void companions(GameTestHelper h, boolean everybody) {
        Track from = track(h, 60), to = track(h, 90);
        ServerLevel level = h.getLevel();
        ServerPlayer player = BoatTests.hears(TestPlayers.join(level, p -> {}));
        player.teleportTo(from.stop().getX() + 3.5, from.stop().getY() + 1, from.stop().getZ() + 0.5);
        Wolf near = hired(level, player, from.stop().offset(4, 1, 3)), far = hired(level, player, from.stop().offset(-2, 0, -28)), down = hired(level, player, from.stop().offset(-2, 0, -25));
        far.setOrderedToSit(true);
        ServerPlayer stays = BoatTests.hears(TestPlayers.join(level, p -> {}));
        stays.teleportTo(from.stop().getX() + 5.5, from.stop().getY() + 1, from.stop().getZ() + 0.5);
        Wolf theirs = hired(level, stays, from.stop().offset(5, 1, 2)), left = hired(level, player, from.stop().offset(-2, 0, -22));
        // Whose player is nowhere.
        StandInDuty.hire(left, java.util.UUID.randomUUID());
        StandInMedical.down(down, true);
        Told there = new Told(tram -> false, Optional::empty), here = new Told(tram -> !tram.riders().isEmpty() && tram.stood() > 30, () -> Optional.of(new Onward(level, to, there)));
        if (everybody) here.place = new AABB(from.stop()).inflate(50, 12, 50);
        Tram tram = of(Trams.get().send(level, from, here).orElseThrow());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(tram.stood() > 0, "it does not stand yet"))
                .thenExecute(() -> {
                    Carrying.put(player, tram, new Vec3(0, TramShape.FLOOR, 0), 0);
                    h.assertTrue(CraftCabin.get().placeWith(player).filter(at -> Math.abs(tram.pose().in(at).x - 2.2) < 1e-6).isPresent(), "nobody finds its door");
                    near.moveTo(CraftCabin.get().placeWith(player).orElseThrow());
                    h.assertTrue(CraftCabin.get().takePlace(player, near) && CraftCabin.get().placedWith(player, near), "she cannot sit down");
                    h.assertFalse(CraftCabin.get().takePlace(player, far), "one sits down from far off");
                })
                .thenWaitUntil(() -> h.assertTrue(!there.brought.isEmpty(), "they are nowhere yet"))
                .thenExecute(() -> {
                    Tram next = (Tram) Aboard.deck(player);
                    h.assertTrue(near.getVehicle() instanceof TramSeat seat && seat.tram() == next, "she who sat with them sits in " + near.getVehicle());
                    h.assertTrue((Aboard.deck(far) == next) == everybody, "one who was to wait is in " + Aboard.deck(far));
                    h.assertTrue((Aboard.deck(down) == next) == everybody, "one who is down is in " + Aboard.deck(down));
                    h.assertTrue((Aboard.deck(left) == next) == everybody, "one whose player is gone is in " + Aboard.deck(left));
                    h.assertTrue(Aboard.deck(theirs) != next, "one whose player has stayed is taken from them");
                    h.assertTrue(!everybody || !down.isPassenger() && Math.abs(in(down, next).y - TramShape.FLOOR) < 1e-3, "she who is down does not lie on its floor, but at " + in(down, next));
                })
                .thenWaitUntil(() -> h.assertTrue(Aboard.deck(player) instanceof Tram next && next.stood() > 0, "it does not stand yet"))
                .thenExecute(() -> {
                    Tram next = (Tram) Aboard.deck(player);
                    near.stopRiding();
                    Vec3 off = next.pose().in(near.position());
                    h.assertTrue(off.x > TramShape.HALF && Math.abs(off.y - TramShape.FLOOR) < 0.1, "she gets off to " + off);
                    for (Wolf wolf : List.of(near, far, down, theirs, left)) {
                        StandInDuty.hire(wolf, null);
                        StandInMedical.down(wolf, false);
                        wolf.discard();
                    }
                    next.discard();
                    TestPlayers.leave(player);
                    TestPlayers.leave(stays);
                    free(h, from);
                    free(h, to);
                }).thenSucceed();
    }

    private static Wolf hired(ServerLevel level, ServerPlayer player, BlockPos at) {
        Wolf wolf = new Wolf(EntityType.WOLF, level);
        wolf.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        wolf.tame(player);
        wolf.setNoAi(true);
        level.addFreshEntity(wolf);
        StandInDuty.hire(wolf, player.getUUID());
        return wolf;
    }

    /** What stands on the track is struck and thrown off it; on the platform nobody is touched. */
    @GameTest(template = BoatTests.ROOM, batch = "tram-strikes", timeoutTicks = 700)
    public static void itStopsForNobody(GameTestHelper h) {
        Track track = track(h, 60);
        ServerLevel level = h.getLevel();
        Husk on = husk(level, track.stop().getBottomCenter().add(0, 0, -12)), beside = husk(level, track.stop().getBottomCenter().add(2.2, 1, -6));
        Told trip = new Told(tram -> tram.stood() > 10, Optional::empty);
        Trams.get().send(level, track, trip).orElseThrow();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!on.isAlive(), "nothing has struck it"))
                .thenWaitUntil(() -> h.assertTrue(trip.over, "it is still there"))
                .thenExecute(() -> {
                    h.assertTrue(beside.getHealth() == beside.getMaxHealth() && beside.position().distanceTo(track.stop().getBottomCenter().add(2.2, 1, -6)) < 0.3, "it struck one on the platform, who is at " + beside.position());
                    beside.discard();
                    free(h, track);
                }).thenSucceed();
    }

    private static Husk husk(ServerLevel level, Vec3 at) {
        Husk husk = new Husk(EntityType.HUSK, level);
        husk.moveTo(at.x, at.y, at.z, 0, 0);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        level.addFreshEntity(husk);
        return husk;
    }

    /** With nowhere to go it does not keep them in the dark for ever: they are back on the platform. */
    @GameTest(template = BoatTests.ROOM, batch = "tram-nowhere", timeoutTicks = 1000)
    public static void fromNowhereTheyComeBack(GameTestHelper h) {
        Track track = track(h, 60);
        ServerLevel level = h.getLevel();
        ServerPlayer player = BoatTests.hears(TestPlayers.join(level, p -> {}));
        Told trip = new Told(tram -> tram.stood() > 10, Optional::empty);
        Tram tram = of(Trams.get().send(level, track, trip).orElseThrow());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(tram.stood() > 0, "it does not stand yet"))
                .thenExecute(() -> Carrying.put(player, tram, new Vec3(0, TramShape.FLOOR, 0), 0))
                .thenWaitUntil(() -> h.assertTrue(trip.over, "it is still there"))
                .thenExecute(() -> {
                    Vec3 off = player.position().subtract(track.stop().getBottomCenter());
                    h.assertTrue(Math.abs(off.x - 2.5) < 0.6 && Math.abs(off.z) < 1 && off.y > 0.9 && off.y < 1.2, "they are at " + off);
                    TestPlayers.leave(player);
                    free(h, track);
                }).thenSucceed();
    }
}
