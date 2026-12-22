package dev.apoc.companion.gametest;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.trade.senryou.SenryouBlocks;
import dev.apoc.trade.senryou.SenryouTruckBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 千两 and her stall together: herself in apoc-trade's truck 千両屋 (design doc: the trader). Keeping shop she stays in its
 * aisle behind shut doors; taken on by a player at the counter, she opens the rear doors, walks out by them and follows
 * him, whichever way the truck faces. In {@link CompatTests}' group.
 */
@PrefixGameTestTemplate(false)
public final class TruckGameTests {
    /** Where the template stands in the field; its shop lane is its first column, the truck the three after. */
    private static final int X = 18, Z = 16;
    /** Following him she is within this of him (blocks), as in {@link RecruitGameTests}. */
    private static final double NEAR = 6.5;

    private TruckGameTests() {}

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "truck_north", timeoutTicks = 600)
    public static void takenOnSheWalksOut(GameTestHelper h) {
        walksOut(h);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "truck_east", rotationSteps = 1, timeoutTicks = 600)
    public static void takenOnSheWalksOutEast(GameTestHelper h) {
        walksOut(h);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "truck_south", rotationSteps = 2, timeoutTicks = 600)
    public static void takenOnSheWalksOutSouth(GameTestHelper h) {
        walksOut(h);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "truck_west", rotationSteps = 3, timeoutTicks = 600)
    public static void takenOnSheWalksOutWest(GameTestHelper h) {
        walksOut(h);
    }

    /**
     * Her keeping shop at her post, a player at the counter: the doors stay shut and she in the aisle. Taken on, she has the
     * doors open, and again when they are shut on her, and comes to him, out by the doorway, down behind the truck and round
     * it, never more than a step a tick; he walks off, and she follows him. The doors stay open behind her.
     */
    private static void walksOut(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerLevel level = h.getLevel();
        BlockPos origin = truck(h);
        Direction facing = h.getTestRotation().rotate(Direction.NORTH), shopSide = facing.getCounterClockWise();
        CompanionEntity her = ShopkeeperGameTests.senryou(h, X + 2.5, Z + 4.5);
        ServerPlayer player = Squaddies.player(h, X + 0.5, Z + 4.5, facing.getClockWise().toYRot());
        boolean[] byTheDoors = {false}, shutOnHer = {false};
        double[] last = {her.getX(), her.getZ()}, most = {0};
        h.onEachTick(() -> {
            if (her.isRemoved()) return;
            if (!shutOnHer[0] && open(level, origin)) {
                shutOnHer[0] = SenryouTruckBlock.setOpen(level, origin, level.getBlockState(origin), false, player);
            }
            Vec3 at = cells(origin, facing, her);
            byTheDoors[0] |= at.x > 1 && at.x < 2 && at.z > 6 && at.z < 7;
            most[0] = Math.max(most[0], Math.hypot(her.getX() - last[0], her.getZ() - last[1]));
            last[0] = her.getX();
            last[1] = her.getZ();
        });
        Runnable withHim = () -> {
            Vec3 at = cells(origin, facing, her);
            h.assertTrue(at.x < 0 || at.x > 3 || at.z < 0 || at.z > 7, "she is in the truck still, at " + at + "; " + her.body().describe());
            h.assertTrue(byTheDoors[0], "she is out, but not by the doors, at " + at);
            h.assertTrue(her.distanceTo(player) <= NEAR, "she is " + her.distanceTo(player) + " blocks from him; " + her.body().describe());
        };
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    Vec3 at = cells(origin, facing, her);
                    h.assertTrue(!open(level, origin) && at.x > 1 && at.x < 2 && at.z > 2 && at.z < 6 && Math.abs(at.y - 0.75) < 0.01,
                            "keeping shop, she is not in the aisle behind shut doors: at " + at + ", the doors " + (open(level, origin) ? "open" : "shut"));
                    Recruiting.join(her, player.getUUID());
                })
                .thenWaitUntil(withHim)
                .thenExecuteFor(60, () -> Squaddies.step(player, Vec3.atLowerCornerOf(shopSide.getNormal()), FollowGameTests.WALKING))
                .thenWaitUntil(withHim)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(most[0] < 1, "she went " + most[0] + " blocks in a tick");
                        h.assertTrue(shutOnHer[0] && open(level, origin), "the doors were not shut on her, or are not open behind her");
                    } finally {
                        RecruitGameTests.noHires(h);
                        Squaddies.leave(player);
                        her.discard();
                    }
                })
                .thenSucceed();
    }

    /** Where she is in the truck's cells: x from its left, y up, z back from its nose. */
    private static Vec3 cells(BlockPos origin, Direction facing, CompanionEntity her) {
        return SenryouTruckBlock.local(origin, facing, her.position()).scale(1 / 16.0);
    }

    private static boolean open(ServerLevel level, BlockPos cell) {
        return level.getBlockState(cell).getValue(SenryouTruckBlock.OPEN);
    }

    /** apoc-trade's 千両屋 at {@link #X}, {@link #Z} of the test, turned as the test is, its post clear for her; the truck's first cell. */
    private static BlockPos truck(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        StructureTemplate template = level.getStructureManager().get(ResourceLocation.fromNamespaceAndPath("apoc_trade", "senryou_ya")).orElseThrow();
        BlockPos corner = h.absolutePos(new BlockPos(X, 0, Z));
        template.placeInWorld(level, corner, corner, new StructurePlaceSettings().setRotation(h.getTestRotation()), level.getRandom(), Block.UPDATE_CLIENTS);
        level.setBlock(h.absolutePos(new BlockPos(X + 2, 1, Z + 4)), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos origin = h.absolutePos(new BlockPos(X + 1, 0, Z));
        BlockState cell = level.getBlockState(origin);
        h.assertTrue(cell.is(SenryouBlocks.TRUCK.get()) && SenryouTruckBlock.origin(origin, cell).equals(origin), "the truck does not stand at " + origin + ": " + cell);
        return origin;
    }
}
