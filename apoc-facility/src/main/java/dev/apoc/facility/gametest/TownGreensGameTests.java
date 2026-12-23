package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.town.TownBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The trees, hedges and the ground of the towns' yards: they are to other things what vanilla's are, less what those do by themselves. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class TownGreensGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "town_greens";

    private TownGreensGameTests() {}

    private static List<Block> leaves() {
        return List.of(TownBlocks.TOWN_LEAVES.get(), TownBlocks.TOWN_LEAVES_PINE.get(), TownBlocks.TOWN_LEAVES_WITHERED.get(), TownBlocks.GARDEN_HEDGE.get());
    }

    private static List<Block> ground() {
        return List.of(TownBlocks.TOWN_TURF.get(), TownBlocks.TOWN_SOIL.get());
    }

    /** With no log near, whatever their state says, they stay: nothing ticks in them, and none schedules anything when what is beside it changes. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void leavesNeverWither(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos one = new BlockPos(1, 2, 1), next = one.east();
        for (Block block : leaves()) {
            h.assertTrue(block.defaultBlockState().getValue(LeavesBlock.PERSISTENT), block + " is not there to stay");
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                h.assertTrue(!state.isRandomlyTicking(), state + " ticks");
                h.setBlock(one, state);
                h.setBlock(next, state);
                h.setBlock(next, Blocks.AIR);
                h.assertTrue(!level.getBlockTicks().hasScheduledTick(h.absolutePos(one), block), state + " looks for a log");
                state.randomTick(level, h.absolutePos(one), level.random);
                state.tick(level, h.absolutePos(one), level.random);
                h.assertTrue(h.getBlockState(one).equals(state), state + " became " + h.getBlockState(one));
                h.setBlock(one, Blocks.AIR);
            }
        }
        h.succeed();
    }

    /** Leaves to tools, bullets (by their tag) and to those who look for the ground below the trees; a trunk is a log, and vanilla's leaves hold on to it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void treesAreTreesToOthers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = new BlockPos(2, 4, 2);
        for (Block block : leaves()) {
            BlockState state = block.defaultBlockState();
            h.setBlock(at, block);
            h.assertTrue(state.is(BlockTags.LEAVES) && state.is(BlockTags.MINEABLE_WITH_HOE), block + " is no leaves");
            h.assertTrue(!Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state), block + " is ground");
            h.assertTrue(state.getCollisionShape(level, h.absolutePos(at)).bounds().equals(new AABB(0, 0, 0, 1, 1, 1)), block + " is walked through");
            h.assertTrue(!state.canOcclude() && !state.isSuffocating(level, h.absolutePos(at)) && !state.isRedstoneConductor(level, h.absolutePos(at)), block + " is solid");
        }
        for (Direction.Axis axis : Direction.Axis.values()) {
            BlockState trunk = TownBlocks.TOWN_TRUNK.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
            h.assertTrue(trunk.is(BlockTags.LOGS) && trunk.is(BlockTags.MINEABLE_WITH_AXE) && LeavesBlock.getOptionalDistanceAt(trunk).orElse(7) == 0, trunk + " is no log");
            AABB box = trunk.getCollisionShape(level, h.absolutePos(at)).bounds();
            double along = axis.choose(box.getXsize(), box.getYsize(), box.getZsize());
            h.assertTrue(along == 1 && box.getXsize() * box.getYsize() * box.getZsize() < 0.5, trunk + " is " + box);
        }
        h.succeed();
    }

    /** What is planted stands on it, vanilla's and ours; nothing spreads to it, a hoe or shovel makes nothing of it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void groundCarriesPlants(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = new BlockPos(2, 2, 2), above = floor.above();
        for (Block ground : ground()) {
            h.setBlock(floor, ground);
            h.assertTrue(ground.defaultBlockState().is(BlockTags.DIRT) && ground.defaultBlockState().is(BlockTags.MINEABLE_WITH_SHOVEL), ground + " is no earth");
            h.assertTrue(ground.defaultBlockState().isSolidRender(level, h.absolutePos(floor)), ground + " is no whole block");
            for (Block plant : List.of(Blocks.OAK_SAPLING, Blocks.SHORT_GRASS, Blocks.POPPY, Blocks.DEAD_BUSH, TownBlocks.WEEDS.get(), TownBlocks.SHRUB.get(), TownBlocks.LEAF_LITTER.get())) {
                h.setBlock(above, plant);
                h.setBlock(above.above(), Blocks.STONE);
                h.setBlock(above.above(), Blocks.AIR);
                h.assertBlockPresent(plant, above);
                h.assertTrue(plant.defaultBlockState().canSurvive(level, h.absolutePos(above)), plant + " cannot stand on " + ground);
                h.setBlock(above, Blocks.AIR);
            }
            h.setBlock(floor.east(), Blocks.GRASS_BLOCK);
            for (int i = 0; i < 200; i++) h.getBlockState(floor.east()).randomTick(level, h.absolutePos(floor.east()), level.random);
            h.assertBlockPresent(ground, floor);
            for (Item tool : List.of(Items.IRON_HOE, Items.IRON_SHOVEL)) {
                Player player = h.makeMockPlayer(GameType.SURVIVAL);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                h.useBlock(floor, player);
                h.assertBlockPresent(ground, floor);
            }
        }
        h.succeed();
    }

    /** While the country is made nothing of vanilla's comes up on it (the towns are there first), only what the towns' own dressing puts there. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nothingOfTheBiomeGrowsInTheYards(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 2, 2));
        // Only to say that it is one: nothing here reads from it.
        WorldGenRegion making = new WorldGenRegion(level, null, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), level.getChunk(floor));
        for (Block ground : ground()) {
            BlockState state = ground.defaultBlockState();
            h.assertTrue(state.canSustainPlant(making, floor, Direction.UP, Blocks.OAK_SAPLING.defaultBlockState()).isFalse(), "trees come up on " + ground);
            h.assertTrue(state.canSustainPlant(level, floor, Direction.UP, Blocks.OAK_SAPLING.defaultBlockState()).isDefault(), "none can be planted on " + ground);
        }
        h.succeed();
    }
}
