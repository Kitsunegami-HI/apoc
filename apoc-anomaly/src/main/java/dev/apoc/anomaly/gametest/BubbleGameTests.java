package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.field.SlowBubble;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The slow bubble. How a player moves in it is their client's to work out, and is looked at in the pictures ({@code BubbleScenes}). */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class BubbleGameTests {
    private static final String ROOM = "gametest/field";
    /** Over the room, so that what comes from its side is well outside it at first. */
    private static final Vec3 MIDDLE = new Vec3(8.5, 6, 8.5);
    private static final float RADIUS = 3;

    private static AnomalyEntity bubble(GameTestHelper h, Vec3 at) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("slow_bubble"), h.absoluteVec(at), new Placement(RADIUS, 0, Optional.empty(), List.of(), Optional.empty()), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static SlowBubble does(AnomalyEntity one) {
        return (SlowBubble) one.kind().behaviour();
    }

    private static ItemEntity stick(GameTestHelper h, Vec3 at) {
        Vec3 to = h.absoluteVec(at);
        ItemEntity stick = new ItemEntity(h.getLevel(), to.x, to.y, to.z, new ItemStack(Items.STICK), 0, 0, 0);
        h.getLevel().addFreshEntity(stick);
        return stick;
    }

    private static <P extends Projectile> P shot(GameTestHelper h, P what, Vec3 from, Vec3 speed) {
        Vec3 at = h.absoluteVec(from);
        what.moveTo(at.x, at.y, at.z);
        what.setDeltaMovement(speed);
        h.getLevel().addFreshEntity(what);
        return what;
    }

    private static Arrow arrow(GameTestHelper h) {
        return new Arrow(h.getLevel(), 0, 0, 0, new ItemStack(Items.ARROW), null);
    }

    /** Whatever ticks in it does so at its pace: a pig and a stick age and fall so much slower, and are as they were once below it. */
    @GameTest(template = ROOM, timeoutTicks = 140)
    public static void allIsSlowInIt(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = bubble(h, MIDDLE);
        double top = h.absoluteVec(MIDDLE).y + 2;
        Pig[] pigs = new Pig[2];
        ItemEntity[] sticks = new ItemEntity[2];
        h.startSequence().thenExecuteAfter(12, () -> {
            pigs[0] = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 8, 8));
            pigs[1] = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 8, 8));
            sticks[0] = stick(h, new Vec3(8.5, 8, 9.5));
            sticks[1] = stick(h, new Vec3(2.5, 8, 9.5));
        }).thenExecuteAfter(12, () -> {
            double slow = top - pigs[0].getY(), fast = top - pigs[1].getY();
            h.assertTrue(slow > 0.1 && slow < fast / 5, "in 12 ticks the pig in it fell " + slow + ", the one beside it " + fast);
            float pace = does(one).pace();
            h.assertTrue(Math.abs(pigs[0].tickCount - 12 * pace) <= 1 && pigs[1].tickCount >= 11, "they are " + pigs[0].tickCount + " and " + pigs[1].tickCount + " ticks old");
            h.assertTrue(Math.abs(sticks[0].getAge() - 12 * pace) <= 1 && sticks[1].getAge() >= 11, "the sticks are " + sticks[0].getAge() + " and " + sticks[1].getAge());
        }).thenExecuteAfter(70, () -> {
            h.assertTrue(pigs[0].onGround() && !one.touches(pigs[0]), "it never gets through: " + (pigs[0].getY() - top));
            pigs[1].tickCount = pigs[0].tickCount;
        }).thenExecuteAfter(10, () -> {
            h.assertTrue(pigs[1].tickCount == pigs[0].tickCount, "below it the pig is still slow: " + pigs[0].tickCount + " against " + pigs[1].tickCount);
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /**
     * An arrow as fast as a bullet, that is past the bubble within a tick, is stopped at its edge, goes through by short
     * steps, and is out on the other side as fast as it was and the same way.
     */
    @GameTest(template = ROOM, timeoutTicks = 120)
    public static void aBulletIsHeldUp(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = bubble(h, MIDDLE);
        Vec3 speed = new Vec3(14, 0.4, 0);
        Arrow[] fast = new Arrow[1];
        int[] ticks = new int[1];
        Vec3[] last = new Vec3[1];
        h.startSequence().thenExecuteAfter(12, () -> {
            fast[0] = shot(h, arrow(h), new Vec3(3, 5.6, 8.5), speed);
            last[0] = fast[0].position();
        }).thenExecuteFor(40, () -> {
            Arrow a = fast[0];
            if (a.isRemoved() || ticks[0] < 0) return;
            double step = a.position().distanceTo(last[0]);
            last[0] = a.position();
            if (one.outside(a.position()) == 0) {
                ticks[0]++;
                h.assertTrue(step <= (ticks[0] == 1 ? 3 : does(one).fastest() + 0.01), "in it it goes " + step + " in a tick");
            } else if (ticks[0] > 0) {
                // Out again; as fast as outside from the next tick on.
                h.assertTrue(ticks[0] >= RADIUS * 2 / does(one).fastest() - 3, "it is through in " + ticks[0] + " ticks");
                Vec3 now = a.getDeltaMovement();
                h.assertTrue(now.length() > speed.length() * 0.97 && now.normalize().dot(speed.normalize()) > 0.9998, "it leaves with " + now + " of " + speed);
                a.discard();
                ticks[0] = -1;
            }
        }).thenExecute(() -> {
            h.assertTrue(ticks[0] == -1, "it is still in it, after " + ticks[0]);
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /** What is hit in it is hit as hard: an arrow's damage goes by its speed. And a thrown snowball flies slower, but as far. */
    @GameTest(template = ROOM, timeoutTicks = 120)
    public static void itHitsAsHard(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = bubble(h, new Vec3(8.5, 3.5, 11.5));
        Pig in = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 11)), beside = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 3));
        Snowball[] ball = new Snowball[1];
        h.startSequence().thenExecuteAfter(12, () -> {
            for (double z : new double[] {11.5, 3.5}) shot(h, arrow(h), new Vec3(2.5, 2.6, z), new Vec3(2.6, 0, 0));
            ball[0] = shot(h, new Snowball(EntityType.SNOWBALL, h.getLevel()), new Vec3(8.5, 4, 10), new Vec3(0, 0.1, 1));
        }).thenExecuteAfter(4, () -> {
            h.assertTrue(beside.getHealth() < beside.getMaxHealth() && in.getHealth() == in.getMaxHealth(), "after 4 ticks they have " + in.getHealth() + " and " + beside.getHealth());
            double way = ball[0].getZ() - h.absoluteVec(new Vec3(0, 0, 10)).z;
            h.assertTrue(way > 0.6 && way < 1.4, "the snowball has gone " + way);
        }).thenExecuteAfter(40, () -> {
            h.assertTrue(in.getHealth() == beside.getHealth(), "the one in it has " + in.getHealth() + ", the other " + beside.getHealth());
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    private static boolean slowed(ServerPlayer who, Holder<Attribute> what) {
        AttributeModifier one = who.getAttribute(what).getModifier(ApocAnomaly.id("slow_bubble"));
        return one != null;
    }

    /** A player in it is slowed in all its data says, and in nothing once out: by walking, by leaving the level, or dead. */
    @GameTest(template = ROOM, timeoutTicks = 140)
    public static void aPlayerIsSlowedInIt(GameTestHelper h) {
        AnomalyEntity one = bubble(h, new Vec3(8.5, 3, 8.5));
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), far = TestPlayers.join(h, new Vec3(2.5, 2, 2.5));
        Vec3 in = h.absoluteVec(new Vec3(8.5, 2, 8.5)), out = p.position();
        double walk = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Runnable enter = () -> p.moveTo(in.x, in.y, in.z);
        Runnable slow = () -> does(one).people().forEach((what, times) -> h.assertTrue(slowed(p, what), "it does not slow " + what));
        Runnable free = () -> does(one).people().forEach((what, times) -> h.assertFalse(slowed(p, what), "it still slows " + what));
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.startSequence().thenExecuteAfter(12, free).thenExecute(enter)
                .thenExecuteAfter(2, slow)
                .thenExecute(() -> {
                    double now = p.getAttributeValue(Attributes.MOVEMENT_SPEED), says = does(one).people().get(Attributes.MOVEMENT_SPEED);
                    h.assertTrue(Math.abs(now / walk - says) < 1.0e-3, "they walk at " + now + " of " + walk);
                    h.assertFalse(p.saveWithoutId(new CompoundTag()).get("attributes").toString().contains("slow_bubble"), "it is saved");
                    p.moveTo(out.x, out.y, out.z);
                })
                .thenExecuteAfter(2, free).thenExecute(enter)
                .thenExecuteAfter(2, slow)
                .thenExecute(() -> p.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(p.level() == nether, "they are still in " + p.level().dimension().location());
                    free.run();
                    p.changeDimension(new DimensionTransition(h.getLevel(), in, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
                })
                .thenExecuteAfter(3, slow)
                .thenExecute(() -> {
                    p.kill();
                    ServerPlayer again = h.getLevel().getServer().getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
                    does(one).people().forEach((what, times) -> h.assertFalse(slowed(again, what), "it slows them after death: " + what));
                    TestPlayers.leave(again);
                    TestPlayers.leave(p);
                    TestPlayers.leave(far);
                    one.discard();
                })
                .thenSucceed();
    }

    /** What is ridden and who rides it go by the same time; other anomalies in it by their own; and those who are wary keep out. */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void whatIsNotSlowedByItself(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5)), drives = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = bubble(h, new Vec3(8.5, 3, 8.5)), other = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("inverted_column"), h.absoluteVec(new Vec3(9.5, 40, 9.5)), Placement.NONE, null);
        other.setPos(h.absoluteVec(new Vec3(8.5, 3, 8.5)));
        Pig[] pigs = new Pig[2];
        Minecart[] cart = new Minecart[1];
        int[] was = new int[1];
        h.startSequence().thenExecuteAfter(12, () -> {
            pigs[0] = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(7, 2, 8));
            pigs[1] = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(7, 2, 8));
            pigs[1].startRiding(pigs[0], true);
            Vec3 at = h.absoluteVec(new Vec3(9.5, 2, 9.5));
            cart[0] = new Minecart(h.getLevel(), at.x, at.y, at.z);
            h.getLevel().addFreshEntity(cart[0]);
            drives.startRiding(cart[0], true);
        }).thenExecuteAfter(1, () -> was[0] = pigs[1].tickCount - pigs[0].tickCount).thenExecuteAfter(20, () -> {
            h.assertTrue(pigs[0].tickCount <= 7 && pigs[1].tickCount - pigs[0].tickCount == was[0], "they are " + pigs[0].tickCount + " and " + pigs[1].tickCount + " ticks old");
            h.assertTrue(cart[0].tickCount >= 20 && drives.getVehicle() == cart[0], "a cart with a player in it is " + cart[0].tickCount);
            h.assertTrue(one.tickCount >= 30, "it slows itself: " + one.tickCount);
            h.assertTrue(About.harmful(h.getLevel(), h.absolutePos(new BlockPos(8, 2, 8)), null), "companions walk into it");
            cart[0].discard();
            TestPlayers.leave(p);
            TestPlayers.leave(drives);
            one.discard();
        }).thenSucceed();
    }

    /** With no player about it slows nothing. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_alone", timeoutTicks = 60)
    public static void unseenItSlowsNothing(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AnomalyEntity one = bubble(h, new Vec3(8.5, 3, 8.5));
        ItemEntity lies = stick(h, new Vec3(8.5, 2, 8.5));
        h.runAfterDelay(30, () -> {
            h.assertTrue(lies.getAge() >= 29, "unseen, a stick in it is " + lies.getAge() + " ticks old");
            one.discard();
            h.succeed();
        });
    }
}
