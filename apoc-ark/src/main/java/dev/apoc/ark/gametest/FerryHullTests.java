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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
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
    private record Scene(GameTestHelper h, PickupQuery.Pad pad, Direction facing, ServerPlayer player) {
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
