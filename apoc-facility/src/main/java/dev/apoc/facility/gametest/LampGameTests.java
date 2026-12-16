package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.light.FacilityLights;
import dev.apoc.facility.light.LampBlockEntity;
import dev.apoc.facility.military.MastPoleBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The lamps that light what is far from them (#264): searchlights and light masts. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class LampGameTests {
    private static final String YARD = "gametest/empty_48";
    /** By when a lamp has looked: a few ticks after it loads. */
    private static final int LOOKED = 15;
    /** How long a test may wait for the light: with a rest of 5 ms a tick, two seconds at least. */
    private static final int LIT = 400;
    /** On a floor of its own, facing along +x: its beam runs the length of the yard. */
    private static final BlockPos LAMP = new BlockPos(4, 10, 24);

    private LampGameTests() {}

    private static BlockState lamp(Block block, PowerState state) {
        return block.defaultBlockState().setValue(PowerStateBlock.FACING, Direction.EAST).setValue(PowerState.STATE, state);
    }

    private static void searchlight(GameTestHelper h, PowerState state) {
        h.setBlock(LAMP.below(), Blocks.STONE);
        h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), state));
    }

    /** A wall across the beam, {@code x} blocks in. */
    private static void wall(GameTestHelper h, int x, BlockState of) {
        for (int y = 0; y <= 16; y++) for (int z = 14; z <= 34; z++) h.setBlock(new BlockPos(x, y, z), of);
    }

    private static List<BlockPos> points(GameTestHelper h) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(47, 31, 47))) {
            if (h.getBlockState(at).is(FacilityLights.LIGHT_POINT.get())) out.add(at.immutable());
        }
        return out;
    }

    private static void assertDark(GameTestHelper h, String why) {
        List<BlockPos> left = points(h);
        h.assertTrue(left.isEmpty(), why + ", but there are points of light at " + left);
    }

    @GameTest(template = YARD, batch = "lamps", timeoutTicks = LIT)
    public static void aSearchlightLightsTheWallItShinesOn(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.ON);
        h.runAfterDelay(LOOKED, () -> {
            List<BlockPos> points = points(h);
            h.assertTrue(!points.isEmpty() && points.size() <= 3, "one to three points of light, not " + points);
            for (BlockPos p : points) h.assertTrue(p.getX() >= 27 && p.getX() < 30, "in front of the wall at x 30, not at " + p);
        });
        // The light itself is worked out on the light engine's own thread, after the wall's: each test of this batch builds
        // walls, and they all start at once. This server does not wait between ticks, so twenty of them could be over before
        // that thread got to the points (it read 0 once). The test waits for the light, resting each tick it is not there.
        h.startSequence()
                .thenIdle(LOOKED)
                .thenWaitUntil(() -> {
                    int light = h.getLevel().getBrightness(LightLayer.BLOCK, h.absolutePos(new BlockPos(29, 10, 24)));
                    if (light < 10) rest();
                    h.assertTrue(light >= 10, "the wall is lit, not " + light);
                })
                .thenSucceed();
    }

    @GameTest(template = YARD, batch = "lamps")
    public static void nothingInRangeNothingLit(GameTestHelper h) {
        // Up where not even its steepest ray comes to the ground.
        BlockPos high = new BlockPos(4, 30, 24);
        h.setBlock(high, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
        h.runAfterDelay(LOOKED, () -> {
            assertDark(h, "nothing within 32 blocks");
            h.succeed();
        });
    }

    /** What it stands behind does not stop it; what is out there does. */
    @GameTest(template = YARD, batch = "lamps")
    public static void itShinesOverItsParapet(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        for (int z = 22; z <= 26; z++) h.setBlock(new BlockPos(5, 10, z), MilitaryBlocks.GABION_BARRIER.get());
        searchlight(h, PowerState.ON);
        h.runAfterDelay(LOOKED, () -> {
            h.assertFalse(points(h).isEmpty(), "its own gabions shut the searchlight in");
            // It looks over a block, as it does over what else it stands behind.
            h.setBlock(new BlockPos(5, 10, 24), Blocks.STONE);
            toggle(h);
            toggle(h);
            h.assertFalse(points(h).isEmpty(), "one block of stone shuts the searchlight in");
            h.setBlock(new BlockPos(5, 11, 24), Blocks.STONE);
        });
        h.runAfterDelay(LOOKED + 1, () -> {
            toggle(h);
            toggle(h);
            assertDark(h, "there is stone right in front of it");
            h.succeed();
        });
    }

    /** 5 ms of real time: parked once, the server thread may be woken at once by work handed to it (chunks, light). */
    private static void rest() {
        long until = System.nanoTime() + 5_000_000L;
        for (long left = 5_000_000L; left > 0; left = until - System.nanoTime()) LockSupport.parkNanos(left);
    }

    private static void toggle(GameTestHelper h) {
        BlockState was = h.getBlockState(LAMP);
        h.setBlock(LAMP, was.setValue(PowerState.STATE, was.getValue(PowerState.STATE) == PowerState.ON ? PowerState.OFF : PowerState.ON));
    }

    @GameTest(template = YARD, batch = "lamps")
    public static void onlyALampThatIsOnLights(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.OFF);
        h.runAfterDelay(LOOKED, () -> {
            assertDark(h, "it is off");
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
            h.assertFalse(points(h).isEmpty(), "switched on, it lights at once");
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.OFF));
            assertDark(h, "switched off");
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
            h.assertFalse(points(h).isEmpty(), "switched on again");
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.BROKEN));
            assertDark(h, "broken");
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
            h.assertFalse(points(h).isEmpty(), "mended");
            h.setBlock(LAMP, Blocks.AIR);
            assertDark(h, "taken away");
            h.succeed();
        });
    }

    /** Once in a while it looks again: here, as its scheduled tick would have it. */
    @GameTest(template = YARD, batch = "lamps")
    public static void itFollowsWhatItShinesOn(GameTestHelper h) {
        wall(h, 20, Blocks.STONE.defaultBlockState());
        wall(h, 32, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.ON);
        h.runAfterDelay(LOOKED, () -> {
            for (BlockPos p : points(h)) h.assertTrue(p.getX() < 20, "before the near wall, not at " + p);
            wall(h, 20, Blocks.AIR.defaultBlockState());
            BlockPos at = h.absolutePos(LAMP);
            h.getBlockState(LAMP).tick(h.getLevel(), at, h.getLevel().random);
            List<BlockPos> points = points(h);
            h.assertFalse(points.isEmpty(), "lost");
            for (BlockPos p : points) h.assertTrue(p.getX() > 28 && p.getX() < 32, "on to the far wall, not at " + p);
            h.assertTrue(h.getLevel().getBlockTicks().hasScheduledTick(at, MilitaryBlocks.SEARCHLIGHT.get()), "and it will look again");
            h.succeed();
        });
    }

    /** Two lamps on the same spot have the same points: one going out does not put out the other. */
    @GameTest(template = YARD, batch = "lamps")
    public static void aPointTwoLampsShareStaysForEither(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.ON);
        // Closer to the wall, on the same line, the two of them end up with at least the middle point the same.
        BlockPos other = LAMP.east(2);
        h.setBlock(other.below(), Blocks.STONE);
        h.runAfterDelay(LOOKED, () -> {
            List<BlockPos> first = points(h);
            h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.OFF));
            h.setBlock(other, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
            h.runAfterDelay(LOOKED, () -> {
                List<BlockPos> second = points(h);
                h.assertTrue(first.stream().anyMatch(second::contains), "the test wants a point in common: " + first + " and " + second);
                h.setBlock(LAMP, lamp(MilitaryBlocks.SEARCHLIGHT.get(), PowerState.ON));
                LampBlockEntity one = h.getBlockEntity(LAMP), two = h.getBlockEntity(other);
                h.assertTrue(one.points() + two.points() > points(h).size(), "the test wants a point both have");
                h.setBlock(LAMP, Blocks.AIR);
                h.assertTrue(points(h).containsAll(second), "one lamp took the other's points with it");
                h.setBlock(other, Blocks.AIR);
                assertDark(h, "both gone");
                h.succeed();
            });
        });
    }

    @GameTest(template = YARD, batch = "lamps")
    public static void aPointWithoutALampGoes(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.ON);
        BlockPos stray = new BlockPos(24, 8, 8);
        h.setBlock(stray, FacilityLights.LIGHT_POINT.get());
        h.runAfterDelay(LOOKED, () -> {
            for (BlockPos p : points(h)) h.getBlockState(p).randomTick(h.getLevel(), h.absolutePos(p), h.getLevel().random);
            h.assertBlockNotPresent(FacilityLights.LIGHT_POINT.get(), stray);
            h.assertFalse(points(h).isEmpty(), "a lamp's own points stay");
            h.succeed();
        });
    }

    /** Saved and loaded, a lamp still knows its points. */
    @GameTest(template = YARD, batch = "lamps")
    public static void aLampKnowsItsPointsAfterASave(GameTestHelper h) {
        wall(h, 30, Blocks.STONE.defaultBlockState());
        searchlight(h, PowerState.ON);
        h.runAfterDelay(LOOKED, () -> {
            LampBlockEntity lamp = h.getBlockEntity(LAMP);
            LampBlockEntity read = new LampBlockEntity(lamp.getBlockPos(), lamp.getBlockState());
            read.loadCustomOnly(lamp.saveCustomOnly(h.getLevel().registryAccess()), h.getLevel().registryAccess());
            h.assertTrue(read.points() == lamp.points() && read.points() == points(h).size(), lamp.points() + " saved, " + read.points() + " read");
            h.succeed();
        });
    }

    @GameTest(template = YARD, batch = "lamps")
    public static void anythingMayTakeAPointsPlace(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 1);
        h.setBlock(at, FacilityLights.LIGHT_POINT.get());
        BlockState state = h.getBlockState(at);
        BlockPos abs = h.absolutePos(at);
        h.assertTrue(state.getCollisionShape(h.getLevel(), abs).isEmpty() && state.getShape(h.getLevel(), abs).isEmpty(), "nothing to bump into or pick");
        h.assertTrue(state.canBeReplaced(new BlockPlaceContext(h.makeMockPlayer(GameType.SURVIVAL), InteractionHand.MAIN_HAND, new ItemStack(Items.STONE),
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false))), "a block may be placed there");
        h.assertTrue(Block.getDrops(state, h.getLevel(), abs, null).isEmpty(), "and it drops nothing");
        h.succeed();
    }

    /** The lowest pole stands on a footing, whatever comes and goes above it. */
    @GameTest(template = YARD, batch = "lamps")
    public static void aMastStandsOnAFooting(GameTestHelper h) {
        BlockPos foot = new BlockPos(8, 2, 8);
        h.setBlock(foot.below(), Blocks.STONE);
        for (int y = 0; y < 3; y++) {
            BlockPos at = foot.above(y), on = h.absolutePos(at.below());
            BlockPlaceContext placing = new BlockPlaceContext(h.makeMockPlayer(GameType.SURVIVAL), InteractionHand.MAIN_HAND, new ItemStack(MilitaryBlocks.MAST_POLE.get()),
                    new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false));
            h.setBlock(at, MilitaryBlocks.MAST_POLE.get().getStateForPlacement(placing));
            h.assertBlockProperty(at, MastPoleBlock.FOOT, y == 0);
        }
        h.setBlock(foot, Blocks.AIR);
        h.assertBlockProperty(foot.above(), MastPoleBlock.FOOT, true);
        h.assertBlockProperty(foot.above(2), MastPoleBlock.FOOT, false);
        h.succeed();
    }

    /** A mast in the middle of the yard, over a floor; a wall shuts its light out of one corner. */
    @GameTest(template = YARD, batch = "lamps", skyAccess = true)
    public static void aMastLightsTheGroundItCanSee(GameTestHelper h) {
        for (int x = 0; x < 48; x++) for (int z = 0; z < 48; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        for (int y = 2; y <= 11; y++) h.setBlock(new BlockPos(24, y, 24), MilitaryBlocks.MAST_POLE.get());
        // High and near: whatever is behind it, to +x, is in its shadow.
        for (int y = 2; y <= 11; y++) for (int z = 16; z <= 32; z++) h.setBlock(new BlockPos(27, y, z), Blocks.STONE);
        h.setBlock(new BlockPos(24, 12, 24), lamp(MilitaryBlocks.MAST_HEAD.get(), PowerState.ON));
        h.runAfterDelay(LOOKED, () -> {
            List<BlockPos> points = points(h);
            h.assertTrue(points.size() >= 20 && points.size() <= 60, points.size() + " points of light");
            int hidden = 0;
            for (BlockPos p : points) {
                h.assertTrue(p.getY() == 4, "three blocks up from the floor, not at " + p);
                double far = Math.hypot(p.getX() - 24, p.getZ() - 24);
                h.assertTrue(far <= 24 && far >= 4, "within 24 blocks and not under it, not at " + p);
                if (p.getX() > 27 && Math.abs(p.getZ() - 24) <= 4) hidden++;
            }
            h.assertTrue(hidden == 0, hidden + " points of light behind a wall");
            h.setBlock(new BlockPos(24, 12, 24), Blocks.AIR);
            assertDark(h, "the mast's head is gone");
            h.succeed();
        });
    }
}
