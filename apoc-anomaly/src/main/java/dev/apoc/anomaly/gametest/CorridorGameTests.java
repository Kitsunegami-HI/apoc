package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.EndlessCorridor;
import dev.apoc.anomaly.field.Placement;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The corridor without an end: eastwards through the room, over a line at x 12, and back by 8. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class CorridorGameTests {
    private static final String ROOM = "gametest/field";
    private static final double LINE = 12, BACK = 8;

    private CorridorGameTests() {}

    private static AnomalyEntity corridor(GameTestHelper h) {
        AABB area = new AABB(h.absoluteVec(new Vec3(LINE, 2, 7)), h.absoluteVec(new Vec3(LINE + 2, 5, 10)));
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("endless_corridor"), h.absoluteVec(new Vec3(10.5, 2.5, 8.5)),
                new Placement(0, 0, Optional.of(area), List.of(), Optional.of(new Placement.Exit(h.absoluteVec(new Vec3(10.5 - BACK, 2, 8.5)), 0))), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static void go(GameTestHelper h, Entity e, double x) {
        Vec3 to = h.absoluteVec(new Vec3(x, 2, 8.5));
        e.moveTo(to.x, to.y, to.z, -90, 5);
    }

    private static double x(GameTestHelper h, Entity e) {
        return h.relativeVec(e.position()).x;
    }

    private static boolean at(GameTestHelper h, Entity e, double x) {
        return Math.abs(x(h, e) - x) < 1.0e-3;
    }

    /** The times {@code p} was told to be somewhere since the last look. */
    private static List<ClientboundPlayerPositionPacket> told(ServerPlayer p) {
        EmbeddedChannel channel = (EmbeddedChannel) p.connection.getConnection().channel();
        List<ClientboundPlayerPositionPacket> out = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) if (message instanceof ClientboundPlayerPositionPacket at) out.add(at);
        return out;
    }

    /**
     * Going over the line one is so far back, as they were: the client is told how far, not where, and keeps its speed and its
     * view. Every time. Coming the other way over it, or standing past it from the first, one is let be.
     */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void overTheLineIsBackAgain(GameTestHelper h) {
        AnomalyEntity one = corridor(h);
        ServerPlayer p = TestPlayers.join(h, new Vec3(13.5, 2, 8.5));
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    h.assertTrue(at(h, p, 13.5), "one past the line from the first is at " + x(h, p));
                    go(h, p, 11.7);
                })
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(at(h, p, 11.7), "coming back over the line one is at " + x(h, p));
                    told(p);
                    go(h, p, 12.2);
                    p.setDeltaMovement(0.2, 0, 0.03);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, 12.2 - BACK) && p.getYRot() == -90 && p.getXRot() == 5, "over the line one is at " + x(h, p) + ", facing " + p.getYRot());
                    h.assertTrue(p.getDeltaMovement().equals(new Vec3(0.2, 0, 0.03)), "going by " + p.getDeltaMovement());
                    List<ClientboundPlayerPositionPacket> told = told(p);
                    h.assertTrue(told.size() == 1 && told.getFirst().getRelativeArguments().equals(RelativeMovement.ALL), "told " + told.size() + " times");
                    ClientboundPlayerPositionPacket by = told.getFirst();
                    Vec3 moved = h.absoluteVec(new Vec3(-BACK, 0, 0)).subtract(h.absoluteVec(Vec3.ZERO));
                    h.assertTrue(new Vec3(by.getX(), by.getY(), by.getZ()).distanceTo(moved) < 1.0e-6 && by.getYRot() == 0 && by.getXRot() == 0, "told to go by " + by.getX() + ", " + by.getY() + ", " + by.getZ());
                    h.assertTrue(one.phase() == Phase.CALM, "it shows: " + one.phase());
                    go(h, p, 11.9);
                })
                .thenExecuteAfter(2, () -> go(h, p, 12.1))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, 12.1 - BACK), "the second time one is at " + x(h, p));
                    go(h, p, 11);
                })
                // As one whose client was out of touch: past all of the area at once.
                .thenExecuteAfter(2, () -> go(h, p, 15))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, 15 - BACK), "over it by three blocks at once one is at " + x(h, p));
                    Vec3 beside = h.absoluteVec(new Vec3(11.5, 2, 3.5));
                    p.moveTo(beside.x, beside.y, beside.z, -90, 5);
                })
                .thenExecuteAfter(2, () -> {
                    Vec3 beside = h.absoluteVec(new Vec3(12.5, 2, 3.5));
                    p.moveTo(beside.x, beside.y, beside.z, -90, 5);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, p, 12.5), "going by it, not through, one is at " + x(h, p));
                    done(p, one);
                })
                .thenSucceed();
    }

    /**
     * Whoever is in sight goes back with them, as far from each other as before, and goes on where they were going; what lies about
     * does not, nor who is behind a wall, nor who would be in one there.
     */
    @GameTest(template = ROOM, timeoutTicks = 100)
    public static void thoseInSightGoWithThem(GameTestHelper h) {
        AnomalyEntity one = corridor(h);
        ServerPlayer p = TestPlayers.join(h, new Vec3(11.5, 2, 8.5));
        Pig behind = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(9, 2, 8)), hidden = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(9, 2, 13)), inAWall = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(10, 2, 9));
        for (int x = 0; x < 17; x++) for (int y = 2; y < 7; y++) h.setBlock(new BlockPos(x, y, 11), Blocks.STONE);
        h.setBlock(new BlockPos(2, 2, 9), Blocks.STONE);
        Vec3 there = h.absoluteVec(new Vec3(10.5, 2, 7.5));
        ItemEntity lies = new ItemEntity(h.getLevel(), there.x, there.y, there.z, new ItemStack(Items.STICK), 0, 0, 0);
        h.getLevel().addFreshEntity(lies);
        double[] was = new double[4];
        h.startSequence()
                .thenExecuteAfter(15, () -> {
                    was[0] = x(h, behind);
                    was[1] = x(h, hidden);
                    was[2] = x(h, inAWall);
                    was[3] = x(h, lies);
                    behind.setNoAi(false);
                    behind.setOnGround(true);
                    behind.getNavigation().moveTo(behind.getNavigation().createPath(h.absolutePos(new BlockPos(14, 2, 8)), 0), 1);
                    h.assertTrue(behind.getNavigation().getPath() != null, "the pig finds no way");
                    go(h, p, 12.05);
                })
                .thenExecuteAfter(1, () -> {
                    h.assertTrue(at(h, p, 12.05 - BACK), "the player is at " + x(h, p));
                    h.assertTrue(Math.abs(x(h, behind) - (was[0] - BACK)) < 0.6, "the one behind them was at " + was[0] + " and is at " + x(h, behind));
                    BlockPos to = behind.getNavigation().getPath() == null ? null : behind.getNavigation().getPath().getTarget();
                    h.assertTrue(h.absolutePos(new BlockPos(14 - (int) BACK, 2, 8)).equals(to), "it is on its way to " + to);
                    h.assertTrue(at(h, hidden, was[1]) && at(h, inAWall, was[2]), "moved: " + x(h, hidden) + ", " + x(h, inAWall));
                    h.assertTrue(Math.abs(x(h, lies) - was[3]) < 0.2, "what lay there is at " + x(h, lies));
                    done(p, one, behind, hidden, inAWall, lies);
                })
                .thenSucceed();
    }

    /** What comes after them alone, with nobody in sight, goes back just the same; and what it carries. */
    @GameTest(template = ROOM, timeoutTicks = 60)
    public static void aMobGoesBackToo(GameTestHelper h) {
        AnomalyEntity one = corridor(h);
        ServerPlayer p = TestPlayers.join(h, new Vec3(8.5, 2, 1.5));
        for (int x = 0; x < 17; x++) for (int y = 2; y < 7; y++) h.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(10, 2, 8)), rider = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(10, 2, 8));
        rider.setBaby(true);
        rider.startRiding(pig, true);
        h.startSequence()
                .thenExecuteAfter(15, () -> go(h, pig, 12.3))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(at(h, pig, 12.3 - BACK) && rider.getVehicle() == pig && Math.abs(x(h, rider) - x(h, pig)) < 0.5, "it is at " + x(h, pig) + ", what it carries at " + x(h, rider));
                    h.assertTrue(at(h, p, 8.5), "one out of sight is at " + x(h, p));
                    done(p, one, pig, rider);
                })
                .thenSucceed();
    }

    /** What its marker says comes to a line, or to nothing. */
    @GameTest(template = "gametest/empty")
    public static void whatTheMarkerSaysComesToALine(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 64.5, 0.5);
        Optional<AABB> west = Optional.of(new AABB(-5, 64, -1, -2, 67, 2)), over = Optional.of(new AABB(-1, 64, -1, 2, 67, 2));
        EndlessCorridor.Line line = line(at, west, new Vec3(24.5, 68, 0.5)).orElseThrow();
        h.assertTrue(line.axis() == Direction.Axis.X && line.forward() == -1 && line.at() == -2 && line.back().distanceTo(new Vec3(24, 4, 0)) < 1.0e-6, "it is " + line);
        h.assertTrue(line(at, west, new Vec3(24, 64, 0.5)).isEmpty(), "back by half a block");
        h.assertTrue(line(at, west, new Vec3(0.5, 64, 0.5)).isEmpty(), "back by nothing");
        h.assertTrue(line(at, over, new Vec3(24.5, 64, 0.5)).isEmpty(), "from in its area");
        h.assertTrue(line(at, Optional.empty(), new Vec3(24.5, 64, 0.5)).isEmpty() && EndlessCorridor.Line.of(at, new Placement(0, 0, west, List.of(), Optional.empty()), w -> {}).isEmpty(), "without area or exit");
        h.succeed();
    }

    private static Optional<EndlessCorridor.Line> line(Vec3 at, Optional<AABB> area, Vec3 exit) {
        return EndlessCorridor.Line.of(at, new Placement(0, 0, area, List.of(), Optional.of(new Placement.Exit(exit, 0))), w -> {});
    }

    private static void done(ServerPlayer p, Entity... rest) {
        TestPlayers.leave(p);
        for (Entity e : rest) e.discard();
    }
}
