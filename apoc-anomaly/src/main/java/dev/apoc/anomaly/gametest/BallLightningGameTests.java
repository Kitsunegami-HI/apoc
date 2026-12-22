package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.bolt.ThrownBolt;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.BallLightning;
import dev.apoc.anomaly.field.Placement;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Ball lightning. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class BallLightningGameTests {
    private static final String ROOM = "gametest/field";
    private static final Vec3 MIDDLE = new Vec3(8.5, 3, 8.5), CORNER = new Vec3(1.5, 2, 1.5);
    /** More than any strike does. */
    private static final double TOUGH = 500;

    /** One that keeps to {@code at}, give or take its sway. */
    private static AnomalyEntity ball(GameTestHelper h, Vec3 at, List<Vec3> route) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("ball_lightning"), h.absoluteVec(at),
                new Placement(0, 0, Optional.empty(), route.stream().map(h::absoluteVec).toList(), Optional.empty()), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static AnomalyKind kind(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(AnomalyKind.KEY).getOrThrow(ResourceKey.create(AnomalyKind.KEY, ApocAnomaly.id("ball_lightning")));
    }

    private static BallLightning does(GameTestHelper h) {
        return (BallLightning) kind(h).behaviour();
    }

    /** One that lives through it and stays where it is put. */
    private static <T extends Mob> T tough(GameTestHelper h, EntityType<T> type, Vec3 at) {
        T mob = h.spawnWithNoFreeWill(type, at);
        mob.setNoAi(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TOUGH);
        mob.setHealth((float) TOUGH);
        return mob;
    }

    private static double lost(LivingEntity who) {
        return TOUGH - who.getHealth();
    }

    private static void put(LivingEntity who, AnomalyEntity one) {
        who.moveTo(one.getX(), one.getY() - who.getBbHeight() / 2, one.getZ());
    }

    /**
     * Whoever touches it is struck, in armour as without; it leaps to those near, one after another, so many and no further
     * than it does, and not through a wall. A player is struck as a creature is, and who only looks on is not.
     */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void itStrikesAndLeaps(GameTestHelper h) {
        BallLightning does = does(h);
        ServerPlayer about = TestPlayers.join(h, CORNER);
        AnomalyEntity one = ball(h, MIDDLE, List.of());
        ServerPlayer ghost = TestPlayers.join(h, MIDDLE);
        ghost.setGameMode(GameType.SPECTATOR);
        var armed = tough(h, EntityType.HUSK, new Vec3(3.5, 2, 13.5));
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            armed.setItemSlot(slot, new ItemStack(switch (slot) {
                case HEAD -> Items.NETHERITE_HELMET;
                case CHEST -> Items.NETHERITE_CHESTPLATE;
                case LEGS -> Items.NETHERITE_LEGGINGS;
                default -> Items.NETHERITE_BOOTS;
            }));
        }
        // From one to the next within its leap, but the last of them from the ball only by way of the others.
        var second = tough(h, EntityType.PIG, new Vec3(11.5, 2, 8.5));
        var third = tough(h, EntityType.PIG, new Vec3(15.2, 2, 8.5));
        var walled = tough(h, EntityType.PIG, new Vec3(8.5, 2, 5.5));
        for (int x = 7; x <= 9; x++) for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        var far = tough(h, EntityType.PIG, new Vec3(1.5, 2, 15.5));
        h.startSequence()
                .thenExecuteAfter(12, () -> {
                    h.assertTrue(one.phase() == Phase.CALM, "someone who looks on sets it off");
                    put(armed, one);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(one.phase() == Phase.DISCHARGING, "touched, it is " + one.phase());
                    h.assertTrue(Math.abs(lost(armed) - does.damage()) < 0.01, "in armour, whoever touches it loses " + lost(armed));
                    h.assertTrue(Math.abs(lost(second) - does.leapDamage()) < 0.01 && Math.abs(lost(third) - does.leapDamage()) < 0.01, "it leaps to them for " + lost(second) + " and " + lost(third));
                    h.assertTrue(lost(walled) == 0, "it leaps through a wall");
                    h.assertTrue(lost(far) == 0 && about.getHealth() == about.getMaxHealth(), "it leaps too far");
                    TestPlayers.leave(ghost);
                    TestPlayers.leave(about);
                    one.discard();
                })
                .thenSucceed();
    }

    /** It leaps no more often than it may: the nearest first. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void itLeapsSoManyTimes(GameTestHelper h) {
        BallLightning does = does(h);
        ServerPlayer about = TestPlayers.join(h, CORNER);
        AnomalyEntity one = ball(h, MIDDLE, List.of());
        List<LivingEntity> all = new java.util.ArrayList<>();
        for (int i = 0; i < does.leaps() + 3; i++) {
            double way = i * Math.TAU / (does.leaps() + 3), out = 2.6 + 0.1 * i;
            all.add(tough(h, EntityType.CHICKEN, MIDDLE.add(Math.cos(way) * out, -1, Math.sin(way) * out)));
        }
        h.startSequence().thenExecuteAfter(12, () -> {
            h.assertTrue(one.phase() == Phase.CALM && one.goOff(), "it is " + one.phase());
            long struck = all.stream().filter(e -> lost(e) > 0).count();
            h.assertTrue(struck == does.leaps(), "touched by nobody, it leaps to " + struck);
            TestPlayers.leave(about);
            one.discard();
        }).thenSucceed();
    }

    /** Who stands in water is hurt the more. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void theWetAreHurtMore(GameTestHelper h) {
        BallLightning does = does(h);
        ServerPlayer about = TestPlayers.join(h, CORNER);
        BlockPos in = new BlockPos(8, 2, 8);
        h.setBlock(in, Blocks.WATER);
        var pig = tough(h, EntityType.PIG, new Vec3(8.5, 2, 8.5));
        AnomalyEntity[] one = new AnomalyEntity[1];
        // In it for a while: whether one is wet is seen to once a tick.
        h.startSequence()
                .thenExecuteAfter(5, () -> one[0] = ball(h, new Vec3(8.5, 2.6, 8.5), List.of(new Vec3(8.5, 2.6, 8.5))))
                .thenExecuteAfter(12, () -> {
                    h.assertTrue(does.wet() > 1 && Math.abs(lost(pig) - does.damage() * does.wet()) < 0.01, "wet, it loses " + lost(pig));
                    TestPlayers.leave(about);
                    one[0].discard();
                })
                .thenSucceed();
    }

    /** It is nothing but its damage: nothing burns, no creeper is charged, no villager turned, no copper scraped. */
    @GameTest(template = ROOM, timeoutTicks = 80)
    public static void nothingElseComesOfIt(GameTestHelper h) {
        ServerPlayer about = TestPlayers.join(h, CORNER);
        AnomalyEntity one = ball(h, MIDDLE, List.of());
        Creeper creeper = tough(h, EntityType.CREEPER, new Vec3(9.5, 2, 8.5));
        Villager villager = tough(h, EntityType.VILLAGER, new Vec3(7.5, 2, 8.5));
        for (int x = 6; x <= 10; x++) for (int z = 6; z <= 10; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.OXIDIZED_COPPER);
        h.setBlock(new BlockPos(8, 2, 10), Blocks.LIGHTNING_ROD);
        h.setBlock(new BlockPos(8, 2, 6), Blocks.OAK_PLANKS);
        List<BlockState> before = room(h);
        h.startSequence()
                .thenExecuteAfter(30, () -> {
                    if (one.phase() == Phase.CALM) one.goOff();
                    h.assertTrue(lost(creeper) > 0 && lost(villager) > 0, "they are not struck");
                })
                .thenExecuteAfter(20, () -> {
                    h.assertTrue(!creeper.isPowered(), "a creeper is charged");
                    h.assertTrue(villager.isAlive() && h.getEntities(EntityType.WITCH).isEmpty(), "a villager is turned");
                    h.assertTrue(!creeper.isOnFire() && !villager.isOnFire(), "they burn");
                    h.assertTrue(room(h).equals(before), "the room is changed");
                    TestPlayers.leave(about);
                    one.discard();
                })
                .thenSucceed();
    }

    private static List<BlockState> room(GameTestHelper h) {
        return BlockPos.betweenClosedStream(new BlockPos(0, 1, 0), new BlockPos(16, 6, 16)).map(h::getBlockState).toList();
    }

    /** Scattered it harms nobody, though it goes on along its way; gathered again it does, and a bolt thrown into it is enough to scatter it. */
    @GameTest(template = ROOM, timeoutTicks = 420)
    public static void itScattersAndGathers(GameTestHelper h) {
        ServerPlayer about = TestPlayers.join(h, CORNER);
        // Three points: to and fro between two it might be back where it was as it is looked at.
        AnomalyEntity one = ball(h, new Vec3(5, 3, 8.5), List.of(new Vec3(5, 3, 8.5), new Vec3(12, 3, 8.5), new Vec3(8.5, 3, 13)));
        ThrownBolt bolt = new ThrownBolt(h.getLevel(), about);
        var pig = tough(h, EntityType.PIG, new Vec3(14.5, 2, 15.5));
        Vec3[] scattered = new Vec3[1];
        h.startSequence()
                .thenExecuteAfter(12, () -> {
                    bolt.moveTo(one.position());
                    h.getLevel().addFreshEntity(bolt);
                })
                .thenExecuteAfter(2, () -> h.assertTrue(one.phase() == Phase.DISCHARGING, "a bolt does not set it off"))
                .thenExecuteAfter(kind(h).discharge(), () -> {
                    h.assertTrue(one.phase() == Phase.SPENT, "it is " + one.phase());
                    scattered[0] = one.position();
                    put(pig, one);
                })
                .thenExecuteAfter(30, () -> {
                    put(pig, one);
                    h.assertTrue(one.position().distanceTo(scattered[0]) > 0.5, "scattered, it stands still");
                })
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(one.phase() == Phase.SPENT && lost(pig) == 0, "scattered, it strikes: " + one.phase());
                    pig.moveTo(h.absoluteVec(new Vec3(14.5, 2, 15.5)));
                })
                .thenExecuteAfter(kind(h).recover() - 33, () -> {
                    h.assertTrue(one.phase() == Phase.CALM, "it does not gather: " + one.phase());
                    put(pig, one);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(lost(pig) > 0, "gathered, it does not strike");
                    TestPlayers.leave(about);
                    one.discard();
                })
                .thenSucceed();
    }

    /** It is where the time has it, each tick; round its route, it comes by every point. */
    @GameTest(template = ROOM, timeoutTicks = 420)
    public static void itGoesRoundItsRoute(GameTestHelper h) {
        List<Vec3> route = List.of(new Vec3(4.5, 3, 4.5), new Vec3(12.5, 3, 4.5), new Vec3(12.5, 4, 12.5));
        AnomalyEntity one = ball(h, new Vec3(8.5, 3, 8.5), route);
        boolean[] by = new boolean[route.size()];
        Vec3[] last = new Vec3[1];
        double most = does(h).speed() / 20 + 0.05;
        h.onEachTick(() -> {
            if (one.tickCount < 2) return;
            Vec3 at = one.position();
            h.assertTrue(at.distanceTo(one.kind().behaviour().at(one, h.getLevel().getGameTime())) < 1.0e-9, "it is not where the time has it: " + at);
            h.assertTrue(last[0] == null || last[0].distanceTo(at) < most, "it jumps from " + last[0] + " to " + at);
            last[0] = at;
            for (int i = 0; i < by.length; i++) by[i] |= h.absoluteVec(route.get(i)).distanceTo(at) < 0.9;
        });
        h.succeedWhen(() -> {
            for (int i = 0; i < by.length; i++) h.assertTrue(by[i], "it does not come by " + route.get(i));
            one.discard();
        });
    }

    /** With no route it keeps about where it was put; so it does saved and read back, and on a client that comes upon it later. */
    @GameTest(template = ROOM, timeoutTicks = 260)
    public static void withNoRouteItKeepsAboutItsPlace(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        AnomalyEntity one = ball(h, MIDDLE, List.of());
        Vec3 home = h.absoluteVec(MIDDLE);
        double sway = does(h).sway(), most = Math.sqrt(2 + 0.35 * 0.35) * sway;
        double[] strayed = new double[1];
        h.onEachTick(() -> {
            double far = one.position().distanceTo(home);
            h.assertTrue(far <= most + 1.0e-6, "it strays " + far);
            strayed[0] = Math.max(strayed[0], far);
        });
        h.runAfterDelay(200, () -> {
            h.assertTrue(strayed[0] > sway * 0.5, "it hardly moves: " + strayed[0]);
            h.assertTrue(one.home().equals(home), "its place is " + one.home());
            CompoundTag tag = new CompoundTag();
            h.assertTrue(one.save(tag), "it is not saved");
            AnomalyEntity again = (AnomalyEntity) EntityType.create(tag, level).orElseThrow();
            h.assertTrue(again.home().equals(home), "read back, its place is " + again.home());
            RegistryFriendlyByteBuf sent = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            one.writeSpawnData(sent);
            AnomalyEntity there = AnomalyEntity.of(level, ApocAnomaly.id("ball_lightning"), one.position(), one.placement(), null);
            there.readSpawnData(sent);
            long time = level.getGameTime() + 77;
            Vec3 at = one.kind().behaviour().at(one, time);
            h.assertTrue(at.equals(one.kind().behaviour().at(there, time)) && at.equals(one.kind().behaviour().at(again, time)), "it is elsewhere to a client, or read back");
            one.discard();
            h.succeed();
        });
    }
}
