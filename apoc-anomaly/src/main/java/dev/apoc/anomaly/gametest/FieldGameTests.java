package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.bolt.ThrownBolt;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.Crusher;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.field.Shape;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.lib.tag.ApocTags;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What anomalies have in common, and the death zone. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class FieldGameTests {
    private static final String ROOM = "gametest/field";
    /** The middle of the room, a block and a half over its floor: a template's lowest layer is at a height of 1. */
    private static final Vec3 MIDDLE = new Vec3(8.5, 3.5, 8.5);
    private static final java.util.Map<java.util.UUID, Vec3> DIED = new java.util.concurrent.ConcurrentHashMap<>();

    @SubscribeEvent
    static void died(LivingDeathEvent event) {
        if (event.getSource().is(Crusher.CRUSHED)) DIED.put(event.getEntity().getUUID(), event.getEntity().position());
    }

    private static AnomalyEntity crusher(GameTestHelper h, Vec3 at) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("crusher"), h.absoluteVec(at), Placement.NONE, null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static AnomalyKind kind(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(AnomalyKind.KEY).getOrThrow(net.minecraft.resources.ResourceKey.create(AnomalyKind.KEY, ApocAnomaly.id("crusher")));
    }

    /**
     * Whoever walks into the death zone, whatever they wear and with a totem in hand, is dead at the end of it and lies outside it; it is spent then,
     * and who walks in is let alone, until it has recovered.
     */
    @GameTest(template = ROOM, timeoutTicks = 260)
    public static void theDeathZoneCrushes(GameTestHelper h) {
        AnomalyEntity one = crusher(h, MIDDLE);
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 8.5));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
        Vec3 from = h.absoluteVec(new Vec3(7.5, 2, 8.5));
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    h.assertTrue(one.phase() == Phase.CALM, "it goes off with nobody in it: " + one.phase());
                    p.moveTo(from.x, from.y, from.z, 0, 0);
                })
                .thenExecuteAfter(3, () -> h.assertTrue(one.phase() == Phase.DISCHARGING && p.isAlive(), "with one in it: " + one.phase()))
                .thenExecuteAfter(kind(h).discharge() + 1, () -> {
                    h.assertTrue(p.isDeadOrDying(), "still alive, at " + p.getHealth());
                    Vec3 lies = DIED.remove(p.getUUID());
                    h.assertTrue(lies != null && one.outside(lies) > 0.2 && one.outside(lies) < 3, "they lie at " + lies + ", it is at " + one.position());
                    h.assertTrue(lies.x < one.getX() - 1, "not on the side they came from: " + lies);
                    h.assertTrue(one.phase() == Phase.SPENT, "after it: " + one.phase());
                    pig.moveTo(from.x, from.y, from.z);
                })
                .thenExecuteAfter(40, () -> h.assertTrue(pig.isAlive() && one.phase() == Phase.SPENT, "one that is spent kills, or is not: " + one.phase()))
                // Somebody has to be about, or it stands still.
                .thenExecute(() -> TestPlayers.leave(p))
                .thenExecute(() -> TestPlayers.join(h, new Vec3(1.5, 2, 1.5)))
                .thenExecuteAfter(kind(h).recover() - 40 + kind(h).discharge() + 12, () -> {
                    h.assertTrue(pig.isDeadOrDying() || pig.isRemoved(), "recovered, it lets the pig be: " + one.phase());
                    one.discard();
                })
                .thenSucceed();
    }

    /** What it does to them is beyond rescue, and goes by no armour, effect or shield. */
    @GameTest(template = "gametest/empty")
    public static void crushedIsBeyondRescue(GameTestHelper h) {
        var type = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(Crusher.CRUSHED);
        h.assertTrue(type.is(ApocTags.DamageTypes.BEYOND_RESCUE), "not beyond rescue");
        for (var tag : List.of(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR, net.minecraft.tags.DamageTypeTags.BYPASSES_EFFECTS, net.minecraft.tags.DamageTypeTags.BYPASSES_ENCHANTMENTS,
                net.minecraft.tags.DamageTypeTags.BYPASSES_RESISTANCE, net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD, net.minecraft.tags.DamageTypeTags.BYPASSES_COOLDOWN)) {
            h.assertTrue(type.is(tag), "not in " + tag.location());
        }
        h.succeed();
    }

    /** A bolt thrown in sets it off, and is gone; what lies there on the ground does not. */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void aBoltSetsItOff(GameTestHelper h) {
        AnomalyEntity one = crusher(h, MIDDLE);
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        Vec3 in = h.absoluteVec(new Vec3(8.5, 2.1, 8.5)), from = h.absoluteVec(new Vec3(4.5, 3.5, 8.5));
        ItemEntity lies = new ItemEntity(h.getLevel(), in.x, in.y, in.z, new ItemStack(Items.STICK), 0, 0, 0);
        h.getLevel().addFreshEntity(lies);
        ThrownBolt bolt = new ThrownBolt(h.getLevel(), p);
        h.startSequence()
                .thenExecuteAfter(12, () -> {
                    h.assertTrue(one.phase() == Phase.CALM, "a stick on the ground sets it off");
                    bolt.moveTo(from.x, from.y, from.z);
                    bolt.setDeltaMovement(1, 0.05, 0);
                    h.getLevel().addFreshEntity(bolt);
                })
                .thenExecuteAfter(6, () -> h.assertTrue(one.phase() == Phase.DISCHARGING, "a bolt does not set it off"))
                .thenExecuteAfter(kind(h).discharge() + 2, () -> {
                    h.assertTrue(one.phase() == Phase.SPENT && bolt.isRemoved(), "the bolt is still there");
                    h.assertTrue(lies.isAlive(), "the stick is not");
                    TestPlayers.leave(p);
                    one.discard();
                })
                .thenSucceed();
    }

    /** Bolts are cheap: an iron ingot and a nugget make eight. */
    @GameTest(template = "gametest/empty")
    public static void boltsAreMadeOfIron(GameTestHelper h) {
        CraftingInput in = CraftingInput.of(1, 2, List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.IRON_NUGGET)));
        ItemStack made = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, h.getLevel())
                .map(r -> r.value().assemble(in, h.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
        h.assertTrue(made.is(RelicItems.BOLT.get()) && made.getCount() == 8, "an ingot and a nugget make " + made);
        h.succeed();
    }

    /** On bare ground a bolt lies as it was, to be picked up. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void aBoltCanBePickedUp(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        ThrownBolt bolt = new ThrownBolt(h.getLevel(), p);
        Vec3 from = h.absoluteVec(new Vec3(8.5, 4.5, 8.5));
        bolt.moveTo(from.x, from.y, from.z);
        h.getLevel().addFreshEntity(bolt);
        h.succeedWhen(() -> {
            var there = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(from, from).inflate(3), e -> e.getItem().getItem() instanceof dev.apoc.anomaly.bolt.BoltItem);
            h.assertTrue(bolt.isRemoved() && there.size() == 1 && there.getFirst().getItem().getCount() == 1, "of the bolt there is " + there);
            TestPlayers.leave(p);
        });
    }

    /** With no player about nothing happens in one, whoever walks in. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_alone", timeoutTicks = 60)
    public static void nothingHappensUnseen(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AnomalyEntity one = crusher(h, MIDDLE);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(8, 2, 8));
        h.runAfterDelay(30, () -> {
            h.assertTrue(one.phase() == Phase.CALM && pig.isAlive(), "unseen, it is " + one.phase());
            one.discard();
            h.succeed();
        });
    }

    /** Who is wary of anomalies goes round one in the way, and through once it is spent; the rest go straight on. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void theWaryGoRound(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = crusher(h, new Vec3(8.5, 3, 8.5));
        Pig walker = h.spawn(EntityType.PIG, new BlockPos(3, 2, 8));
        walker.setNoAi(true);
        BlockPos to = h.absolutePos(new BlockPos(13, 2, 8));
        h.startSequence().thenExecuteAfter(5, () -> {
            walker.setOnGround(true);
            h.assertTrue(goesThrough(walker, to, one), "one that knows nothing of it goes round it");
            walker.addTag(AnomalyTags.WARY_TAG);
            h.assertFalse(goesThrough(walker, to, one), "one wary of it goes through it");
            h.assertTrue(About.harmful(h.getLevel(), h.absolutePos(new BlockPos(8, 2, 8)), null) && !About.harmful(h.getLevel(), h.absolutePos(new BlockPos(12, 2, 8)), null), "where it is harmful");
            one.goOff();
        }).thenExecuteAfter(kind(h).discharge() + 2, () -> {
            h.assertTrue(one.phase() == Phase.SPENT && goesThrough(walker, to, one), "spent, it is still gone round");
            TestPlayers.leave(p);
            one.discard();
        }).thenSucceed();
    }

    /** One who is wary and in it all the same finds the way out; and one who stands in it while it is spent is out before it is itself again. */
    @GameTest(template = ROOM, timeoutTicks = 300)
    public static void theWaryGetOut(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 1.5));
        AnomalyEntity one = crusher(h, new Vec3(8.5, 3, 8.5));
        one.goOff();
        Pig walker = h.spawn(EntityType.PIG, new BlockPos(13, 2, 13));
        walker.setNoAi(true);
        walker.addTag(AnomalyTags.WARY_TAG);
        Vec3 in = h.absoluteVec(new Vec3(8.5, 2, 8.5));
        h.startSequence().thenExecuteAfter(kind(h).discharge() + 2, () -> {
            h.assertTrue(one.phase() == Phase.SPENT, "it is " + one.phase());
            walker.moveTo(in.x, in.y, in.z);
            walker.setOnGround(true);
        }).thenExecuteAfter(kind(h).recover() - AnomalyEntity.SOON + 2, () -> {
            h.assertTrue(one.spentFor() > 0 && one.spentFor() <= AnomalyEntity.SOON, "spent for " + one.spentFor());
            h.assertTrue(goesThrough(walker, h.absolutePos(new BlockPos(13, 2, 8)), one), "it cannot get out");
            h.assertTrue(About.harmful(h.getLevel(), h.absolutePos(new BlockPos(8, 2, 8)), null), "nearly itself again, it is walked into");
            walker.goalSelector.removeAllGoals(g -> true);
            walker.setNoAi(false);
        }).thenExecuteAfter(AnomalyEntity.SOON + kind(h).discharge() + 5, () -> {
            h.assertTrue(one.phase() == Phase.CALM && walker.isAlive() && !one.touches(walker), "it stood there: " + one.phase() + ", at " + walker.position().subtract(in));
            TestPlayers.leave(p);
            walker.discard();
            one.discard();
        }).thenSucceed();
    }

    private static boolean goesThrough(Pig who, BlockPos to, AnomalyEntity one) {
        Path path = who.getNavigation().createPath(to, 0);
        if (path == null || !path.canReach()) throw new net.minecraft.gametest.framework.GameTestAssertException("no way there: " + path + (path == null ? "" : " to " + path.getEndNode() + " from " + path.getNode(0) + " wanted " + to));
        for (int i = 0; i < path.getNodeCount(); i++) if (one.outside(Vec3.atBottomCenterOf(path.getNodePos(i))) == 0) return true;
        return false;
    }

    /** What the three shapes take up. */
    @GameTest(template = "gametest/empty")
    public static void shapes(GameTestHelper h) {
        Vec3 at = new Vec3(10, 20, 30);
        AABB area = new AABB(8, 20, 28, 12, 23, 40);
        Shape ball = new Shape(Shape.Form.BALL, 2, 1), column = new Shape(Shape.Form.COLUMN, 1.5f, 6), room = new Shape(Shape.Form.AREA, 1, 1);
        h.assertTrue(ball.outside(at, area, at.add(3, 0, 0)) == 1 && ball.outside(at, area, at.add(0, 1.9, 0)) == 0, "a ball");
        // The corner of its box, though not of the ball.
        AABB corner = new AABB(11.6, 21.6, 31.6, 12, 22, 32);
        h.assertTrue(ball.bounds(at, area).intersects(corner) && !ball.touches(at, area, corner), "a ball has corners");
        h.assertTrue(column.outside(at, area, at.add(0, 5.9, 1.4)) == 0 && column.outside(at, area, at.add(0, 8, 0)) == 2 && column.outside(at, area, at.add(0, -1, 0)) == 1, "a column");
        h.assertTrue(column.touches(at, area, AABB.ofSize(at.add(1.6, 3, 0), 0.6, 1.8, 0.6)) && !column.touches(at, area, AABB.ofSize(at.add(1.6, 8, 0), 0.6, 1.8, 0.6)), "who touches a column");
        h.assertTrue(room.outside(at, area, new Vec3(9, 21, 39)) == 0 && room.outside(at, area, new Vec3(9, 21, 43)) == 3 && room.middle(at, area).equals(new Vec3(10, 21.5, 34)), "an area");
        h.succeed();
    }

    /** One summoned is saved with what it was doing. */
    @GameTest(template = "gametest/empty")
    public static void oneSummonedIsSaved(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Placement placement = new Placement(3, 0, Optional.of(new AABB(1, 2, 3, 4, 5, 6)), List.of(new Vec3(1, 2, 3), new Vec3(4, 5, 6.5)), Optional.of(new Placement.Exit(new Vec3(7, 8, 9), 90)));
        AnomalyEntity one = AnomalyEntity.of(level, ApocAnomaly.id("crusher"), h.absoluteVec(new Vec3(1, 2, 1)), placement, null);
        one.goOff();
        var tag = new net.minecraft.nbt.CompoundTag();
        h.assertTrue(one.shouldBeSaved() && one.save(tag), "it is not saved");
        AnomalyEntity again = (AnomalyEntity) EntityType.create(tag, level).orElseThrow();
        h.assertTrue(again.kindId().equals("apoc_anomaly:crusher") && again.placement().equals(placement) && again.phase() == Phase.DISCHARGING && again.shape().radius() == 3, "read back: " + again.placement());
        h.succeed();
    }
}
