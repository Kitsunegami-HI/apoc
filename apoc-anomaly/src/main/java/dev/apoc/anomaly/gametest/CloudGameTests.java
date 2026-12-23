package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.bolt.ThrownBolt;
import dev.apoc.anomaly.field.Adrift;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.relic.BottledCloudItem;
import dev.apoc.anomaly.relic.RelicItems;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The two black clouds, and the one in a bottle. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class CloudGameTests {
    private static final String ROOM = "gametest/field";
    /** Two clouds at either end of the room, a ball's middle over its floor, and a place before each. */
    private static final Vec3 ONE = new Vec3(4.5, 3.2, 12.5), OTHER = new Vec3(12.5, 3.2, 12.5), BEFORE_ONE = new Vec3(4.5, 2, 9.5), BEFORE_OTHER = new Vec3(12.5, 2, 9.5);
    private static final Vec3 CORNER = new Vec3(1.5, 2, 1.5);

    private CloudGameTests() {}

    private static AnomalyEntity put(GameTestHelper h, String kind, Vec3 at, Vec3 exit, float turn) {
        Optional<Placement.Exit> to = exit == null ? Optional.empty() : Optional.of(new Placement.Exit(h.absoluteVec(exit), turn));
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id(kind), h.absoluteVec(at), new Placement(0, 0, Optional.empty(), List.of(), to), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static AnomalyKind torn(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(AnomalyKind.KEY).getOrThrow(ResourceKey.create(AnomalyKind.KEY, ApocAnomaly.id("torn_cloud")));
    }

    /** Where {@code e} is, from the test's corner. */
    private static Vec3 at(GameTestHelper h, Entity e) {
        return h.relativeVec(e.position());
    }

    private static boolean at(GameTestHelper h, Entity e, Vec3 where) {
        return at(h, e).distanceTo(where) < 0.6;
    }

    private static void go(GameTestHelper h, Entity e, Vec3 where, float yaw) {
        Vec3 to = h.absoluteVec(where);
        e.moveTo(to.x, to.y, to.z, yaw, 10);
    }

    private static float yaw(Entity e) {
        return Mth.wrapDegrees(e.getYRot());
    }

    /** Whoever walks into the stable one is at its exit, turned; and back again by the other there, once they walk into that. */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void aBlackCloudLeadsToItsExit(GameTestHelper h) {
        AnomalyEntity one = put(h, "black_cloud", ONE, BEFORE_OTHER, 180), other = put(h, "black_cloud", OTHER, BEFORE_ONE, 180);
        ServerPlayer p = TestPlayers.join(h, CORNER);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 3));
        h.startSequence()
                .thenExecuteAfter(15, () -> go(h, p, new Vec3(4.5, 2, 11.3), 0))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, BEFORE_OTHER) && Math.abs(yaw(p)) > 179 && p.getXRot() == 10, "the player is at " + at(h, p) + ", facing " + yaw(p));
                    h.assertTrue(one.phase() == Phase.DISCHARGING && other.phase() == Phase.DISCHARGING, "nothing is seen of it: " + one.phase() + ", " + other.phase());
                    go(h, pig, new Vec3(4.5, 2, 11.3), 0);
                })
                .thenExecuteAfter(2, () -> h.assertTrue(at(h, pig, BEFORE_OTHER), "a pig close behind is at " + at(h, pig)))
                .thenExecuteAfter(20, () -> {
                    h.assertTrue(at(h, p, BEFORE_OTHER) && at(h, pig, BEFORE_OTHER), "they do not stay there: " + at(h, p) + ", " + at(h, pig));
                    go(h, p, new Vec3(12.5, 2, 11.3), 0);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, BEFORE_ONE), "there is no way back: " + at(h, p));
                    h.assertTrue(p.getHealth() == p.getMaxHealth() && pig.isAlive(), "it hurts them");
                    done(p, one, other, pig);
                })
                .thenSucceed();
    }

    /** One brought out inside another stays there while they stand; that takes them once they have left it and come again. */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void whoComesOutInACloudStays(GameTestHelper h) {
        Vec3 inOne = ONE.add(0, -1.2, 0), inOther = OTHER.add(0, -1.2, 0);
        AnomalyEntity one = put(h, "black_cloud", ONE, inOther, 0), other = put(h, "black_cloud", OTHER, inOne, 0);
        ServerPlayer p = TestPlayers.join(h, CORNER);
        // There before it was: it has not come into it.
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 12));
        h.startSequence()
                .thenExecuteAfter(20, () -> {
                    h.assertTrue(at(h, pig).distanceTo(inOne) < 1, "it takes one that was there: " + at(h, pig));
                    go(h, p, inOne, 0);
                })
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(at(h, p, inOther), "standing where they came out they are at " + at(h, p));
                    go(h, p, BEFORE_OTHER, 0);
                })
                .thenExecuteAfter(3, () -> go(h, p, inOther, 0))
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(at(h, p, inOne), "come again, they are at " + at(h, p));
                    done(p, one, other, pig);
                })
                .thenSucceed();
    }

    /** What is thrown in comes out flying, the way its exit is turned. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void aBoltComesOutFlying(GameTestHelper h) {
        AnomalyEntity one = put(h, "black_cloud", ONE, new Vec3(12.5, 2, 12.5), 90);
        ServerPlayer p = TestPlayers.join(h, CORNER);
        ThrownBolt bolt = new ThrownBolt(h.getLevel(), p);
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    go(h, bolt, new Vec3(4.5, 3.2, 9.5), 0);
                    bolt.setDeltaMovement(0, 0.1, 0.7);
                    h.getLevel().addFreshEntity(bolt);
                })
                // South it went, and to the west it goes on.
                .thenWaitUntil(() -> h.assertTrue(at(h, bolt).x > 8, "it is at " + at(h, bolt)))
                .thenExecute(() -> {
                    Vec3 on = bolt.getDeltaMovement();
                    h.assertTrue(on.x < -0.4 && Math.abs(on.z) < 0.05, "it goes on by " + on);
                    done(p, one, bolt);
                })
                .thenSucceed();
    }

    /** Without an exit it is only to look at; and who looks on is not taken by one that has one. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void withoutAnExitItDoesNothing(GameTestHelper h) {
        AnomalyEntity one = put(h, "black_cloud", ONE, null, 0), other = put(h, "black_cloud", OTHER, BEFORE_ONE, 0);
        ServerPlayer p = TestPlayers.join(h, CORNER), ghost = TestPlayers.join(h, CORNER);
        ghost.setGameMode(GameType.SPECTATOR);
        Vec3 in = new Vec3(4.5, 2, 12.5), there = new Vec3(12.5, 2, 12.5);
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    go(h, p, in, 0);
                    go(h, ghost, there, 0);
                })
                .thenExecuteAfter(10, () -> {
                    h.assertTrue(at(h, p, in) && one.phase() == Phase.CALM, "it takes them to " + at(h, p));
                    h.assertTrue(at(h, ghost, there), "a spectator is taken to " + at(h, ghost));
                    TestPlayers.leave(ghost);
                    done(p, one, other);
                })
                .thenSucceed();
    }

    /** The companions who go with a player go through with them, and stand beside them after; those told to keep to a place do not. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void companionsGoThroughWithTheirOwn(GameTestHelper h) {
        AnomalyEntity one = put(h, "black_cloud", ONE, BEFORE_OTHER, 0);
        ServerPlayer p = TestPlayers.join(h, CORNER);
        Pig with = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(6, 2, 7)), keeps = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 9)), holds = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 7)), nobodys = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 8));
        keeps.restrictTo(keeps.blockPosition(), 4);
        for (Pig pig : List.of(with, keeps, holds)) StandIns.COMPANIONS.put(pig.getUUID(), p.getUUID());
        StandIns.HOLDING.add(holds.getUUID());
        h.startSequence()
                .thenExecuteAfter(15, () -> go(h, p, new Vec3(4.5, 2, 11.3), 0))
                .thenExecuteAfter(12, () -> {
                    for (Pig pig : List.of(with, keeps, holds)) StandIns.COMPANIONS.remove(pig.getUUID());
                    StandIns.HOLDING.remove(holds.getUUID());
                    h.assertTrue(at(h, p, BEFORE_OTHER), "the player is at " + at(h, p));
                    double beside = at(h, with).distanceTo(BEFORE_OTHER);
                    h.assertTrue(beside > 0.7 && beside < 1.4, "their companion is at " + at(h, with));
                    h.assertTrue(at(h, keeps).x < 4 && at(h, holds).x < 4 && at(h, nobodys).x < 5, "taken along: " + at(h, keeps) + ", " + at(h, holds) + ", " + at(h, nobodys));
                    done(p, one, with, keeps, holds, nobodys);
                })
                .thenSucceed();
    }

    /**
     * Where the torn one lets go: near, it is within its bounds, on a floor with room to stand, never behind a lock; far off,
     * within what the ark sets down in; and with nowhere to go nobody goes. Alone, for what it says of the ark and the locks.
     */
    @GameTest(template = ROOM, batch = "apoc_anomaly_adrift", timeoutTicks = 200)
    public static void whereATornCloudLetsGo(GameTestHelper h) {
        var level = h.getLevel();
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8));
        try {
            int x = pig.getBlockX();
            StandIns.locked = p -> p.getX() < x;
            Adrift near = new Adrift(1, 6, 24, 12, 64);
            for (int i = 0; i < 60; i++) {
                Vec3 to = near.place(level, pig).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("nowhere near"));
                double off = to.subtract(pig.position()).horizontalDistance();
                h.assertTrue(off > 5 && off < 25 && Math.abs(to.y - pig.getY()) <= 13, "near is " + to.subtract(pig.position()));
                h.assertTrue(BlockPos.containing(to).getX() >= x, "behind a lock: " + to.subtract(pig.position()));
                stands(h, pig, to);
            }
            BlockPos ark = pig.blockPosition().offset(300, 0, 200);
            StandIns.anchorage = GlobalPos.of(level.dimension(), ark);
            Adrift far = new Adrift(0, 6, 24, 12, 40);
            for (int i = 0; i < 12; i++) {
                Vec3 to = far.place(level, pig).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("nowhere far off"));
                h.assertTrue(Math.abs(to.x - ark.getX()) <= 41 && Math.abs(to.z - ark.getZ()) <= 41, "far off is " + to.subtract(Vec3.atLowerCornerOf(ark)) + " from the ark");
                stands(h, pig, to);
            }
            StandIns.locked = p -> true;
            Vec3 was = pig.position();
            h.assertFalse(near.send(level, pig), "sent behind a lock");
            h.assertTrue(pig.position().equals(was), "with nowhere to go it is at " + pig.position());
        } finally {
            StandIns.locked = p -> false;
            StandIns.anchorage = null;
        }
        pig.discard();
        h.succeed();
    }

    private static void stands(GameTestHelper h, Entity who, Vec3 to) {
        var level = h.getLevel();
        h.assertTrue(level.noCollision(who, who.getDimensions(Pose.STANDING).makeBoundingBox(to).deflate(1.0e-3)), "no room at " + to);
        h.assertFalse(level.noBlockCollision(who, who.getDimensions(Pose.STANDING).makeBoundingBox(to.add(0, -0.1, 0))), "no floor at " + to);
    }

    /** Whoever touches the torn one is gone somewhere else, all at once; what walks through while it is apart is not, and is once it has gathered. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_torn", timeoutTicks = 330)
    public static void aTornCloudScatters(GameTestHelper h) {
        AnomalyEntity one = put(h, "torn_cloud", new Vec3(8.5, 3.2, 8.5), null, 0);
        ServerPlayer p = TestPlayers.join(h, CORNER), looksOn = TestPlayers.join(h, CORNER);
        Vec3 in = new Vec3(8.5, 2, 8.5);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 13)), later = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(13, 2, 3));
        ThrownBolt bolt = new ThrownBolt(h.getLevel(), looksOn);
        int discharge = torn(h).discharge(), recover = torn(h).recover();
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    h.assertTrue(one.phase() == Phase.CALM && torn(h).behaviour().harms(), "it goes off by itself: " + one.phase());
                    go(h, p, in, 0);
                    go(h, pig, in, 0);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(one.phase() == Phase.DISCHARGING, "with two in it: " + one.phase());
                    for (Entity e : List.of(p, pig)) h.assertTrue(at(h, e).subtract(in).horizontalDistance() > 7, "still there: " + at(h, e));
                    h.assertTrue(p.position().distanceTo(pig.position()) > 0.5, "both in one place");
                    h.assertTrue(p.isAlive() && p.level() == h.getLevel(), "dead, or elsewhere");
                })
                .thenExecuteAfter(discharge + 2, () -> {
                    h.assertTrue(one.phase() == Phase.SPENT, "after it: " + one.phase());
                    go(h, later, in, 0);
                })
                .thenExecuteAfter(recover - 20, () -> h.assertTrue(one.phase() == Phase.SPENT && at(h, later, in), "apart, it takes one to " + at(h, later)))
                .thenExecuteAfter(25, () -> h.assertTrue(at(h, later).subtract(in).horizontalDistance() > 7, "gathered, it lets one be: " + one.phase()))
                .thenExecuteAfter(discharge + 2, () -> {
                    TestPlayers.leave(looksOn);
                    done(p, one, pig, later);
                })
                .thenSucceed();
    }

    /** Aboard the ark it takes nobody, and the bottle will not open. Alone: it is aboard for all. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_aboard", timeoutTicks = 60)
    public static void nobodyLeavesTheArkByOne(GameTestHelper h) {
        AnomalyEntity one = put(h, "torn_cloud", new Vec3(8.5, 3.2, 8.5), null, 0);
        ServerPlayer p = TestPlayers.join(h, CORNER);
        Vec3 in = new Vec3(8.5, 2, 8.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RelicItems.BOTTLED_CLOUD.get()));
        StandIns.aboard = true;
        h.startSequence()
                .thenExecuteAfter(15, () -> go(h, p, in, 0))
                .thenExecuteAfter(10, () -> {
                    boolean stays = at(h, p, in) && one.phase() == Phase.CALM;
                    boolean shut = !p.getMainHandItem().use(h.getLevel(), p, InteractionHand.MAIN_HAND).getResult().consumesAction() && !p.isUsingItem();
                    StandIns.aboard = false;
                    h.assertTrue(stays, "it takes them to " + at(h, p));
                    h.assertTrue(shut, "the bottle opens");
                    done(p, one);
                })
                .thenSucceed();
    }

    /** 瓶中黑云 takes a second to break, whoever holds it and nobody else, and is gone. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_bottle", timeoutTicks = 60)
    public static void aBottledCloudTakesWhoHoldsIt(GameTestHelper h) {
        Vec3 from = new Vec3(8.5, 2, 8.5);
        ServerPlayer p = TestPlayers.join(h, from);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(9, 2, 8));
        StandIns.COMPANIONS.put(pig.getUUID(), p.getUUID());
        ItemStack bottle = new ItemStack(RelicItems.BOTTLED_CLOUD.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, bottle);
        h.assertTrue(bottle.use(h.getLevel(), p, InteractionHand.MAIN_HAND).getResult().consumesAction() && p.isUsingItem(), "it is not used");
        h.assertTrue(p.getUseItemRemainingTicks() == BottledCloudItem.HOLD && BottledCloudItem.HOLD == 20, "it takes " + p.getUseItemRemainingTicks() + " ticks");
        h.assertTrue(at(h, p, from), "gone already");
        // They do not tick by themselves; this is what the last tick of it does.
        p.setItemInHand(InteractionHand.MAIN_HAND, bottle.finishUsingItem(h.getLevel(), p));
        StandIns.COMPANIONS.remove(pig.getUUID());
        h.assertTrue(at(h, p).subtract(from).horizontalDistance() > 7 && p.level() == h.getLevel(), "they are at " + at(h, p));
        h.assertTrue(p.getMainHandItem().isEmpty(), "it is still there");
        h.assertTrue(at(h, pig).distanceTo(from) < 2, "it takes who stands beside them, too");
        done(p, pig);
        h.succeed();
    }

    private static void done(ServerPlayer p, Entity... rest) {
        TestPlayers.leave(p);
        for (Entity e : rest) e.discard();
    }
}
