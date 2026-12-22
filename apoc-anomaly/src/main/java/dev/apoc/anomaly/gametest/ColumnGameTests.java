package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.InvertedColumn;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The inverted column. A player's own way up in it is their client's to work out, and is looked at in the pictures ({@code ColumnScenes}). */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class ColumnGameTests {
    private static final String ROOM = "gametest/field";
    /** On the room's floor, in its middle; the rooms of other tests are beside it and none is over it. */
    private static final Vec3 FOOT = new Vec3(8.5, 2, 8.5);

    private static AnomalyEntity column(GameTestHelper h, float height) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("inverted_column"), h.absoluteVec(FOOT), new Placement(1.5f, height, Optional.empty(), List.of(), Optional.empty()), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static double hangs(AnomalyEntity one) {
        return one.bounds().maxY - ((InvertedColumn) one.kind().behaviour()).hang();
    }

    private static double weight(LivingEntity who) {
        return who.getAttributeValue(Attributes.GRAVITY);
    }

    /**
     * A pig and a stick in it go up to its top, hang there still, and weigh nothing; beside it the pig weighs what it did,
     * and falls as hard as one that never was in it does from there.
     */
    @GameTest(template = ROOM, skyAccess = true, timeoutTicks = 240)
    public static void whatIsInItFallsUp(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = column(h, 12);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8)), beside = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 8));
        Vec3 foot = h.absoluteVec(FOOT);
        ItemEntity stick = new ItemEntity(h.getLevel(), foot.x, foot.y + 0.2, foot.z, new ItemStack(Items.STICK), 0.2, 0, 0);
        h.getLevel().addFreshEntity(stick);
        double[] was = new double[2];
        h.startSequence()
                .thenExecuteAfter(12, () -> h.assertTrue(pig.getY() > foot.y + 1 && beside.getY() < foot.y + 0.1, "after a while it is up by " + (pig.getY() - foot.y) + ", the one beside it by " + (beside.getY() - foot.y)))
                .thenExecuteAfter(70, () -> {
                    h.assertTrue(Math.abs(pig.getY() - hangs(one)) < 0.1 && Math.abs(stick.getY() - hangs(one)) < 0.1, "they hang at " + (pig.getY() - hangs(one)) + " and " + (stick.getY() - hangs(one)));
                    h.assertTrue(weight(pig) == 0 && weight(beside) > 0, "they weigh " + weight(pig) + " and " + weight(beside));
                    was[0] = pig.getY();
                    was[1] = stick.getY();
                })
                .thenExecuteAfter(7, () -> {
                    h.assertTrue(Math.abs(pig.getY() - was[0]) < 0.02 && Math.abs(stick.getY() - was[1]) < 0.02, "they do not hang still: " + (pig.getY() - was[0]) + ", " + (stick.getY() - was[1]));
                    h.assertTrue(pig.fallDistance == 0 && pig.getHealth() == pig.getMaxHealth(), "going up it has fallen by " + pig.fallDistance);
                    pig.moveTo(foot.x + 4, pig.getY(), foot.z);
                    beside.moveTo(foot.x - 4, pig.getY(), foot.z);
                })
                .thenExecuteAfter(60, () -> {
                    h.assertTrue(weight(pig) > 0 && pig.onGround(), "out of it it weighs " + weight(pig));
                    h.assertTrue(beside.getHealth() < beside.getMaxHealth() && pig.getHealth() == beside.getHealth(), "the fall leaves it " + pig.getHealth() + ", one that was not in it " + beside.getHealth());
                    TestPlayers.leave(p);
                    one.discard();
                })
                .thenSucceed();
    }

    /** One that falls into it is held up by it, block for block; what is left of the fall as it hits the ground is what it is hurt by. */
    @GameTest(template = ROOM, skyAccess = true, timeoutTicks = 120)
    public static void aFallIntoItIsUndone(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = column(h, 4);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 13, 8)), beside = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 13, 8));
        h.startSequence().thenExecuteAfter(50, () -> {
            float hurt = beside.getMaxHealth() - beside.getHealth(), less = pig.getMaxHealth() - pig.getHealth();
            h.assertTrue(hurt == 8, "a fall of 11 blocks takes " + hurt);
            // 7 blocks down to its top; of those 4 less at its foot, but for what a tick more or less makes of it.
            h.assertTrue(less <= 2, "with 4 blocks of it at the end it takes " + less);
        }).thenExecuteAfter(50, () -> {
            h.assertTrue(Math.abs(pig.getY() - hangs(one)) < 0.1, "it does not come up again: " + (pig.getY() - hangs(one)));
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /** An arrow through it drops upwards; one stuck in the ground there stays stuck. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void anArrowThroughItRises(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = column(h, 10);
        Vec3 from = h.absoluteVec(new Vec3(7.3, 4, 8.5)), down = h.absoluteVec(new Vec3(8.5, 3, 8.5));
        Arrow across = new Arrow(h.getLevel(), from.x, from.y, from.z, new ItemStack(Items.ARROW), null), stuck = new Arrow(h.getLevel(), down.x, down.y, down.z, new ItemStack(Items.ARROW), null);
        across.setDeltaMovement(0.3, 0, 0);
        stuck.setDeltaMovement(0, -1.5, 0);
        h.startSequence().thenExecuteAfter(12, () -> {
            h.getLevel().addFreshEntity(across);
            h.getLevel().addFreshEntity(stuck);
        }).thenExecuteAfter(7, () -> {
            h.assertTrue(across.getDeltaMovement().y > 0.2 && across.getY() > from.y + 0.5, "it goes at " + across.getDeltaMovement() + ", up by " + (across.getY() - from.y));
            h.assertTrue(stuck.getY() < h.absoluteVec(FOOT).y + 0.2 && Math.abs(stuck.getDeltaMovement().y) < 1.6, "it is up by " + stuck.position().subtract(h.absoluteVec(FOOT)) + " at " + stuck.getDeltaMovement());
            across.discard();
            stuck.discard();
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /**
     * A player in it weighs nothing by the server's word (or they are taken for flying), but not one who looks on or flies by
     * themselves; and nothing of it is left on them once they are out, nor in what is saved of them.
     */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void aPlayerInItWeighsNothing(GameTestHelper h) {
        AnomalyEntity one = column(h, 6);
        ServerPlayer in = TestPlayers.join(h, new Vec3(8.5, 3, 8.5)), looks = TestPlayers.join(h, new Vec3(8.5, 3, 8.5)), flies = TestPlayers.join(h, new Vec3(8.5, 3, 8.5));
        looks.setGameMode(GameType.SPECTATOR);
        flies.setGameMode(GameType.CREATIVE);
        flies.getAbilities().flying = true;
        Vec3 out = h.absoluteVec(new Vec3(3.5, 2, 3.5));
        h.startSequence().thenExecuteAfter(14, () -> {
            h.assertTrue(weight(in) == 0 && weight(looks) > 0 && weight(flies) > 0, "they weigh " + weight(in) + ", " + weight(looks) + ", " + weight(flies));
            CompoundTag saved = in.saveWithoutId(new CompoundTag());
            h.assertFalse(saved.get("attributes").toString().contains("inverted_column"), "it is saved: " + saved.get("attributes"));
            in.moveTo(out.x, out.y, out.z);
        }).thenExecuteAfter(2, () -> {
            h.assertTrue(weight(in) == 0.08, "out of it they weigh " + weight(in));
            in.moveTo(looks.getX(), looks.getY(), looks.getZ());
        }).thenExecuteAfter(2, () -> {
            h.assertTrue(weight(in) == 0, "back in it they weigh " + weight(in));
            // Nothing that it could tell them by itself.
            one.discard();
        }).thenExecuteAfter(2, () -> {
            h.assertTrue(weight(in) == 0.08, "with it gone they weigh " + weight(in));
            List.of(in, looks, flies).forEach(TestPlayers::leave);
        }).thenSucceed();
    }

    /** One who rides goes up with what they ride. */
    @GameTest(template = ROOM, skyAccess = true, timeoutTicks = 120)
    public static void aRiderGoesUpWithTheirMount(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = column(h, 8);
        Pig under = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8)), on = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8));
        on.startRiding(under, true);
        h.startSequence().thenExecuteAfter(80, () -> {
            h.assertTrue(on.getVehicle() == under && Math.abs(under.getY() - hangs(one)) < 0.1 && on.getY() > under.getY(), "they are at " + (under.getY() - hangs(one)) + " and " + (on.getY() - hangs(one)));
            h.assertTrue(weight(on) > 0, "the rider is held as well");
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /** With no player about it takes nothing up. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_alone", timeoutTicks = 60)
    public static void unseenItTakesNothingUp(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AnomalyEntity one = column(h, 8);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8));
        h.runAfterDelay(30, () -> {
            h.assertTrue(pig.getY() < h.absoluteVec(FOOT).y + 0.1 && weight(pig) > 0, "unseen, it is up by " + (pig.getY() - h.absoluteVec(FOOT).y));
            one.discard();
            h.succeed();
        });
    }
}
