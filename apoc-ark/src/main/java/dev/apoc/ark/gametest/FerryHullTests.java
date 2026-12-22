package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupQuery;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Walking in and out of a ferry that stands on its pad. Each test has a stone pad of its own, well over its room, so the
 * ferries stand in nobody's way. The players have no clients to move them: the tests walk them.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryHullTests {
    private static final String ROOM = "gametest/room";
    /** Ticks until the server has a ferry that has just come down stand there. */
    private static final int DOWN = 8;
    private static final double NEAR = 0.02;

    private FerryHullTests() {}

    /** A ferry on its pad, or on its way there, and someone to walk round it. */
    record Scene(GameTestHelper h, PickupQuery.Pad pad, Direction facing, ServerPlayer player) {
        /** Calls a ferry, to be down in {@code in} ticks; the player stands in the middle of the pad. */
        static Scene call(GameTestHelper h, Direction facing, int in) {
            BlockPos beacon = h.absolutePos(new BlockPos(3, 40, 3));
            for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-7, 0, -7), beacon.offset(7, 0, 7))) h.getLevel().setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
            Scene scene = new Scene(h, new PickupQuery.Pad(beacon, 3), facing, player);
            scene.put(0, 0, 0);
            player.setYRot(facing.toYRot());
            NeoForge.EVENT_BUS.post(new PickupEvent.Called(h.getLevel(), scene.pad, player, in, in + 400));
            return scene;
        }

        private Vec3 left() {
            return Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal());
        }

        private Vec3 stern() {
            return Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        }

        private Vec3 middle() {
            return Vec3.atBottomCenterOf(pad.beacon().above());
        }

        /** Puts the player so far to the left, up and to the stern from the middle of the pad, standing still. */
        void put(double left, double up, double stern) {
            Vec3 at = middle().add(left().scale(left)).add(0, up, 0).add(stern().scale(stern));
            player.teleportTo(h.getLevel(), at.x, at.y, at.z, Set.of(), facing.toYRot(), 0);
            fall(0.2);
        }

        /** Walks the player that far to the left and to the stern, in small steps, gravity pulling. */
        void walk(double left, double stern) {
            int steps = (int) Math.ceil(Math.max(Math.abs(left), Math.abs(stern)) / 0.1);
            Vec3 step = left().scale(left / steps).add(stern().scale(stern / steps)).add(0, -0.3, 0);
            FerryHull.asOnAClient(() -> {
                for (int i = 0; i < steps; i++) player.move(MoverType.SELF, step);
            });
        }

        void fall(double by) {
            FerryHull.asOnAClient(() -> player.move(MoverType.SELF, new Vec3(0, -by, 0)));
        }

        /** What the player's client does as the ferry stands there. */
        void lift() {
            ferry().lift(player);
        }

        Ferry ferry() {
            return h.getLevel().getEntitiesOfClass(Ferry.class, AABB.ofSize(middle(), 2, 2, 2)).getFirst();
        }

        /** Where the player is from the middle of the pad: left, up, stern. */
        Vec3 at() {
            Vec3 off = player.position().subtract(middle());
            return new Vec3(off.dot(left()), off.y, off.dot(stern()));
        }

        void at(String what, double left, double up, double stern) {
            h.assertTrue(at().closerThan(new Vec3(left, up, stern), NEAR), what + ": at " + at() + " instead of " + left + " " + up + " " + stern);
        }

        /** A place so far to the left, up and to the stern from the middle of the pad. */
        Vec3 place(double left, double up, double stern) {
            return middle().add(left().scale(left)).add(0, up, 0).add(stern().scale(stern));
        }

        /** Where {@code who} is from the middle of the pad: left, up, stern. */
        Vec3 off(Entity who) {
            Vec3 off = who.position().subtract(middle());
            return new Vec3(off.dot(left()), off.y, off.dot(stern()));
        }

        /** A mob with no will of its own, there. */
        <M extends Mob> M mob(EntityType<M> type, double left, double up, double stern) {
            M mob = h.spawnWithNoFreeWill(type, h.relativeVec(place(left, up, stern)));
            mob.setPersistenceRequired();
            return mob;
        }

        /** The player is out of the way and goes with {@code mob}: past the test's own chunks, only the one a player is in has mobs move. */
        void watch(Mob mob) {
            player.setGameMode(GameType.SPECTATOR);
            h.onEachTick(() -> {
                player.moveTo(mob.position());
                h.getLevel().getChunkSource().move(player);
            });
        }

        void leave() {
            NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad, List.of()));
        }
    }

    @GameTest(template = ROOM)
    public static void peopleWalkInAndOutFacingNorth(GameTestHelper h) {
        walkInAndOut(h, Direction.NORTH);
    }

    @GameTest(template = ROOM)
    public static void peopleWalkInAndOutFacingEast(GameTestHelper h) {
        walkInAndOut(h, Direction.EAST);
    }

    /** Up the ramp, through to the pilots, against the walls, out by one side door and in by the other. */
    private static void walkInAndOut(GameTestHelper h, Direction facing) {
        Scene s = Scene.call(h, facing, 0);
        h.runAfterDelay(DOWN, () -> {
            s.put(0, 0, 5);
            s.at("behind the ferry", 0, 0, 5);
            s.walk(0, -5);
            s.at("up the ramp", 0, 1, 0);
            s.walk(0, -6);
            s.at("at the nose", 0, 1, -50 / 16.0 + 0.3);
            // The wall, behind the side doors, from inside and from outside.
            s.put(0, 1, 1);
            s.walk(4, 0);
            s.at("at the left wall", 23 / 16.0 - 0.3, 1, 1);
            s.walk(-6, 0);
            s.at("at the right wall", -23 / 16.0 + 0.3, 1, 1);
            s.put(4, 0, 1);
            s.walk(-4, 0);
            s.at("against the hull", 25 / 16.0 + 0.3, 0, 1);
            // Out by the left door, and in again; and so through the right one.
            s.put(0, 1, -1.3);
            s.walk(4, 0);
            s.at("out by the left door", 4, 0, -1.3);
            s.walk(-4, 0);
            s.at("in by the left door", 0, 1, -1.3);
            s.walk(-4, 0);
            s.at("out by the right door", -4, 0, -1.3);
            s.walk(4, 0);
            s.at("in by the right door", 0, 1, -1.3);
            // The roof.
            s.fall(-3);
            s.at("against the roof", 0, 52 / 16.0 - 1.8, -1.3);
            s.leave();
            h.succeed();
        });
    }

    /** It is solid only as it stands: coming down, it lifts whoever is under it onto its floor; leaving, it lets them down. */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void solidOnlyWhileItStands(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 20);
        List<FerryHull> all = new ArrayList<>();
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    s.fall(0.2);
                    s.at("as it comes", 0, 0, 0);
                    s.walk(4, 0);
                    s.at("through where its wall will be", 4, 0, 0);
                    s.put(1.4, 0, 0.5);
                })
                .thenExecuteAfter(DOWN + 5, () -> {
                    s.lift();
                    s.fall(0.2);
                    s.at("on its floor", 1.4, 1, 0.5);
                    all.addAll(pieces(s));
                    s.leave();
                })
                .thenExecuteAfter(FerryFlight.SHUTTING, () -> {
                    s.fall(3);
                    s.at("on the pad again", 1.4, 0, 0.5);
                    s.walk(3, 0);
                    s.at("through where its wall was", 4.4, 0, 0.5);
                })
                .thenExecuteAfter(FerryFlight.CLIMBING + 3, () -> h.assertTrue(all.size() == FerryHull.COUNT && all.stream().allMatch(Entity::isRemoved), "pieces of it are left"))
                .thenSucceed();
    }

    /** Its doors are in the way while they are shut: down, it opens them in a moment. */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void shutDoorsAreInTheWay(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.EAST, 20);
        h.startSequence()
                .thenExecuteAfter(24, () -> {
                    s.put(0, 1, 0);
                    s.walk(0, 5);
                    s.at("at the shut ramp", 0, 1, 31 / 16.0 - 0.3);
                    s.put(0, 1, -1.3);
                    s.walk(4, 0);
                    s.at("at the shut left door", 23 / 16.0 - 0.3, 1, -1.3);
                    s.put(-4, 0, -1.3);
                    s.walk(4, 0);
                    s.at("outside the shut right door", -25 / 16.0 - 0.3, 0.5, -1.3);
                })
                .thenExecuteAfter(30, () -> {
                    s.walk(2, 0);
                    s.at("in by the right door", -25 / 16.0 - 0.3 + 2, 1, -1.3);
                    s.put(0, 1, 0);
                    s.walk(0, 5);
                    s.at("down the ramp", 0, 0, 5);
                    s.leave();
                })
                .thenSucceed();
    }

    /** A piece that goes (with its chunk) comes back; meanwhile the rest of the ferry stays. */
    @GameTest(template = ROOM)
    public static void aPieceThatGoesComesBack(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 0);
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> pieces(s).forEach(p -> p.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK)))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(pieces(s).size() == FerryHull.COUNT, "pieces of it: " + pieces(s).size());
                    s.put(0, 1.2, 0);
                    s.at("aboard", 0, 1, 0);
                    s.leave();
                })
                .thenSucceed();
    }

    /** A client told of a piece has it where the server has, whichever way the ferry faces. */
    @GameTest(template = ROOM)
    public static void clientsHaveThePiecesWhereTheServerHas(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.EAST, 0);
        h.runAfterDelay(DOWN, () -> {
            for (FerryHull piece : pieces(s)) {
                FerryHull copy = new FerryHull(Ferries.HULL.get(), h.getLevel());
                copy.recreateFromPacket(new ClientboundAddEntityPacket(piece.getId(), piece.getUUID(), piece.getX(), piece.getY(), piece.getZ(),
                        piece.getXRot(), piece.getYRot(), piece.getType(), 0, Vec3.ZERO, 0));
                List<SynchedEntityData.DataValue<?>> data = piece.getEntityData().getNonDefaultValues();
                if (data != null) copy.getEntityData().assignValues(data);
                AABB here = piece.getBoundingBox(), there = copy.getBoundingBox();
                h.assertTrue(here.getMinPosition().closerThan(there.getMinPosition(), NEAR) && here.getMaxPosition().closerThan(there.getMaxPosition(), NEAR),
                        "a piece at " + here + " is at " + there + " on clients");
            }
            s.leave();
            h.succeed();
        });
    }

    /** Only those where the floor is are lifted onto it, not those on the step beside it. */
    @GameTest(template = ROOM)
    public static void theStepIsNotTheFloor(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 0);
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    s.put(1.72, 0.5, -1.3);
                    s.lift();
                    s.at("on the step", 1.72, 0.5, -1.3);
                    s.leave();
                })
                .thenSucceed();
    }

    private static List<FerryHull> pieces(Scene s) {
        Ferry ferry = s.ferry();
        return s.h.getLevel().getEntitiesOfClass(FerryHull.class, AABB.ofSize(s.middle(), 12, 12, 12), piece -> piece.partOf(ferry));
    }

    /** The server holds nobody to it: whoever's client has not got it yet walks through, and is not put back. */
    @GameTest(template = ROOM)
    public static void theServerHoldsNobodyToIt(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 0);
        h.runAfterDelay(DOWN, () -> {
            s.put(0, 1, 0);
            s.at("aboard", 0, 1, 0);
            s.player.move(MoverType.SELF, new Vec3(0, -1, 0));
            s.player.move(MoverType.SELF, new Vec3(4, 0, 0));
            s.at("out through the wall", -4, 0, 0);
            s.leave();
            h.succeed();
        });
    }

    // ---- Mobs, which the server moves.

    @GameTest(template = ROOM, timeoutTicks = 600)
    public static void mobsFindTheirWayInAndOutFacingNorth(GameTestHelper h) {
        mobsFindTheirWay(h, Direction.NORTH);
    }

    @GameTest(template = ROOM, timeoutTicks = 600)
    public static void mobsFindTheirWayInAndOutFacingEast(GameTestHelper h) {
        mobsFindTheirWay(h, Direction.EAST);
    }

    /**
     * To the middle of the cabin from beside its wall, by the side door, up the step without a jump; out over the other
     * side's; in again by the ramp and through to the pilots; and past the ferry, round it.
     */
    private static void mobsFindTheirWay(GameTestHelper h, Direction facing) {
        Scene s = Scene.call(h, facing, 0);
        Vindicator[] mob = new Vindicator[1];
        double[] highest = {0};
        h.onEachTick(() -> {
            if (mob[0] != null) highest[0] = Math.max(highest[0], s.off(mob[0]).y);
        });
        h.startSequence()
                .thenExecuteAfter(DOWN, () -> {
                    mob[0] = s.mob(EntityType.VINDICATOR, 4, 0, 1);
                    s.watch(mob[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(mob[0].onGround(), "it does not stand yet"))
                .thenExecute(() -> goes(s, mob[0], 0, 1, 0))
                .thenWaitUntil(() -> isAt(s, mob[0], 0, 1, 0))
                .thenExecute(() -> goes(s, mob[0], -4, 0, 1))
                .thenWaitUntil(() -> isAt(s, mob[0], -4, 0, 1))
                .thenExecute(() -> {
                    h.assertTrue(highest[0] < 1.05, "it jumped: " + highest[0] + " over the pad");
                    mob[0].moveTo(s.place(0, 0, 6));
                    goes(s, mob[0], 0, 1, -2);
                })
                .thenWaitUntil(() -> isAt(s, mob[0], 0, 1, -2))
                .thenExecute(() -> {
                    h.assertTrue(highest[0] < 1.05, "it jumped on the ramp: " + highest[0] + " over the pad");
                    mob[0].moveTo(s.place(4, 0, 0));
                    highest[0] = 0;
                    goes(s, mob[0], -4, 0, 2);
                })
                .thenWaitUntil(() -> isAt(s, mob[0], -4, 0, 2))
                .thenExecute(s::leave)
                .thenSucceed();
    }

    private static void goes(Scene s, Mob mob, double left, double up, double stern) {
        Vec3 to = s.place(left, up, stern);
        Path path = mob.getNavigation().createPath(to.x, to.y, to.z, 0);
        s.h.assertTrue(path != null && path.canReach(), "no way to " + left + " " + up + " " + stern + " from " + s.off(mob) + ": " + path);
        mob.getNavigation().moveTo(path, 1);
    }

    private static void isAt(Scene s, Mob mob, double left, double up, double stern) {
        s.h.assertTrue(s.off(mob).closerThan(new Vec3(left, up, stern), 0.6) && Math.abs(s.off(mob).y - up) < NEAR, "at " + s.off(mob) + " instead of " + left + " " + up + " " + stern);
    }

    /**
     * The server holds mobs, and what is dropped, to its floor and walls; it lifts them onto its floor as it comes down
     * round them. Shut, there is no way in or out for them.
     */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void mobsAndThingsAreHeldToIt(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 20);
        Vindicator under = s.mob(EntityType.VINDICATOR, 0, 0, 1), beside = s.mob(EntityType.VINDICATOR, 4, 0, 1);
        s.watch(beside);
        h.startSequence()
                .thenExecuteAfter(24, () -> {
                    h.assertTrue(Math.abs(s.off(under).y - 1) < NEAR, "one under it is at " + s.off(under));
                    under.move(MoverType.SELF, s.left().scale(4));
                    h.assertTrue(Math.abs(s.off(under).x - (23 / 16.0 - 0.3)) < NEAR, "one inside went through the wall: " + s.off(under));
                    beside.move(MoverType.SELF, s.left().scale(-4));
                    h.assertTrue(Math.abs(s.off(beside).x - (25 / 16.0 + 0.3)) < NEAR, "one outside went through the wall: " + s.off(beside));
                    Vec3 in = s.place(0, 1, 0);
                    Path path = beside.getNavigation().createPath(in.x, in.y, in.z, 0);
                    h.assertFalse(path != null && path.canReach(), "there is a way in though it is shut");
                })
                .thenExecuteAfter(30, () -> {
                    Vec3 in = s.place(0, 1, 0);
                    Path path = beside.getNavigation().createPath(in.x, in.y, in.z, 0);
                    h.assertTrue(path != null && path.canReach(), "there is no way in though it is open");
                    ItemEntity dropped = new ItemEntity(h.getLevel(), in.x, in.y + 1, in.z, new ItemStack(Items.APPLE), 0, 0, 0);
                    h.getLevel().addFreshEntity(dropped);
                    h.runAfterDelay(20, () -> {
                        h.assertTrue(Math.abs(s.off(dropped).y - 1) < NEAR, "what is dropped in it is at " + s.off(dropped));
                        dropped.discard();
                        s.leave();
                    });
                })
                .thenExecuteAfter(20 + FerryFlight.SHUTTING + 10, () -> h.assertTrue(Math.abs(s.off(under).y) < NEAR, "one it leaves behind is at " + s.off(under)))
                .thenSucceed();
    }

    /** Standing on its floor is standing on the ground: the server does not throw people out for flying. */
    @GameTest(template = ROOM)
    public static void standingAboardIsNotFlying(GameTestHelper h) {
        Scene s = Scene.call(h, Direction.NORTH, 0);
        h.runAfterDelay(DOWN, () -> {
            s.put(0, 1, 0);
            s.at("aboard", 0, 1, 0);
            h.assertFalse(inTheAir(s.player), "someone standing aboard is taken for flying");
            s.player.teleportTo(h.getLevel(), s.player.getX(), s.player.getY() + 5, s.player.getZ(), Set.of(), 0, 0);
            h.assertTrue(inTheAir(s.player), "someone in the air over the ferry is not");
            s.leave();
            h.succeed();
        });
    }

    /** What the server's check for flying asks. */
    private static boolean inTheAir(ServerPlayer player) {
        try {
            Method check = ServerGamePacketListenerImpl.class.getDeclaredMethod("noBlocksAround", Entity.class);
            check.setAccessible(true);
            return (boolean) check.invoke(player.connection, player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
