package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.land.BareTrunkBlock;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.land.BranchBlock;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.town.TownBlocks;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ground, plants and dead trees of the open country ({@link LandBlocks}), and the towns' ground, which is its ground too. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class LandBlockGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "land_blocks";

    private LandBlockGameTests() {}

    /** Snow falls through a grating: neither the game's, as it snows or as the world is made, nor ours is put on one, and what is there all the same goes with the next change beside it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void noSnowLiesOnAGrating(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Biome cold = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.SNOWY_TAIGA);
        BlockPos plate = new BlockPos(1, 2, 1), grating = new BlockPos(3, 2, 1);
        h.setBlock(plate, InteriorBlocks.DECK_PLATE.get());
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            h.setBlock(grating, MilitaryBlocks.METAL_CATWALK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
            // What falls while it snows, and as the world is made.
            h.assertTrue(cold.shouldSnow(level, h.absolutePos(plate.above())), "it does not snow here at all, so nothing is shown");
            h.assertFalse(cold.shouldSnow(level, h.absolutePos(grating.above())), "it snows on a grating");
            for (Block snow : List.of(Blocks.SNOW, LandBlocks.SNOW_DRIFT.get())) {
                h.assertTrue(snow.defaultBlockState().canSurvive(level, h.absolutePos(plate.above())), snow + " does not lie on a deck");
                h.setBlock(grating.above(), snow);
                h.setBlock(grating.above().east(), Blocks.STONE);       // and something changes beside it
                h.assertTrue(h.getBlockState(grating.above()).isAir(), snow + " stays on a grating");
                h.setBlock(grating.above().east(), Blocks.AIR);
            }
        }
        h.succeed();
    }

    /** Dug by hand each drops what is said, one of it: earth of the towns' ground, which was grass and garden; the country's own itself. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theGroundIsWorthDigging(GameTestHelper h) {
        Map<Block, Item> drops = Map.of(TownBlocks.TOWN_TURF.get(), Items.DIRT, TownBlocks.TOWN_SOIL.get(), Items.DIRT, LandBlocks.ASH_GROUND.get(), LandBlocks.ASH_GROUND.get().asItem(),
                LandBlocks.BURNT_SOIL.get(), LandBlocks.BURNT_SOIL.get().asItem(), LandBlocks.CRACKED_MUD.get(), LandBlocks.CRACKED_MUD.get().asItem());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        drops.forEach((ground, item) -> {
            BlockState state = ground.defaultBlockState();
            List<ItemStack> got = Block.getDrops(state, h.getLevel(), h.absolutePos(BlockPos.ZERO), null, player, ItemStack.EMPTY);
            h.assertTrue(got.size() == 1 && got.getFirst().is(item) && got.getFirst().getCount() == 1, ground + " drops " + got);
            h.assertTrue(!state.requiresCorrectToolForDrops() && state.is(BlockTags.MINEABLE_WITH_SHOVEL) && state.is(BlockTags.DIRT), ground + " is no earth to dig");
            h.assertTrue(state.isSolidRender(h.getLevel(), h.absolutePos(BlockPos.ZERO)), ground + " is no whole block");
        });
        h.succeed();
    }

    /** A hoe makes farmland of the towns' ground and a shovel a path, unless something is on it, as of vanilla's; of ash, burnt earth and dried mud they make nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theGroundIsTilled(GameTestHelper h) {
        BlockPos floor = new BlockPos(2, 2, 2);
        for (Block ground : List.of(TownBlocks.TOWN_TURF.get(), TownBlocks.TOWN_SOIL.get(), LandBlocks.ASH_GROUND.get(), LandBlocks.BURNT_SOIL.get(), LandBlocks.CRACKED_MUD.get())) {
            boolean earth = ground == TownBlocks.TOWN_TURF.get() || ground == TownBlocks.TOWN_SOIL.get();
            for (Item tool : List.of(Items.IRON_HOE, Items.IRON_SHOVEL)) {
                Player player = h.makeMockPlayer(GameType.SURVIVAL);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                h.setBlock(floor, ground);
                h.setBlock(floor.above(), Blocks.STONE);
                use(h, player, floor);
                h.assertBlockPresent(ground, floor);
                h.setBlock(floor.above(), Blocks.AIR);
                use(h, player, floor);
                h.assertBlockPresent(!earth ? ground : tool == Items.IRON_HOE ? Blocks.FARMLAND : Blocks.DIRT_PATH, floor);
                h.assertValueEqual(player.getMainHandItem().getDamageValue(), earth ? 1 : 0, "the wear of " + tool + " on " + ground);
            }
        }
        h.succeed();
    }

    private static void use(GameTestHelper h, Player player, BlockPos at) {
        BlockPos pos = h.absolutePos(at);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false)));
    }

    /** Nothing vanilla's grows on ash or burnt earth, though it is earth; on dried mud what is planted stands. What is dead already stands on all of them. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nothingGrowsOnAsh(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = new BlockPos(2, 2, 2), above = floor.above();
        for (Block ground : List.of(LandBlocks.ASH_GROUND.get(), LandBlocks.BURNT_SOIL.get(), LandBlocks.CRACKED_MUD.get())) {
            h.setBlock(floor, ground);
            for (Block plant : List.of(Blocks.OAK_SAPLING, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.POPPY)) {
                h.assertValueEqual(plant.defaultBlockState().canSurvive(level, h.absolutePos(above)), ground == LandBlocks.CRACKED_MUD.get(), "whether " + plant + " stands on " + ground);
            }
            for (Block plant : List.of(LandBlocks.TALL_DRY_GRASS.get(), LandBlocks.DEAD_REEDS.get(), LandBlocks.DRY_GRASS.get(), LandBlocks.DRY_BUSH.get(), LandBlocks.TWIGS.get(), LandBlocks.ASH_COVER.get())) {
                h.assertTrue(plant.defaultBlockState().canSurvive(level, h.absolutePos(above)), plant + " does not stand on " + ground);
            }
        }
        h.succeed();
    }

    /** By its item a high plant goes up whole, only where there is room for it, and goes whole: with either half, or with the ground. It is walked through and drops nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void highPlantsGoUpAndComeDownWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos floor = new BlockPos(2, 1, 2), low = floor.above(), high = low.above();
        for (Block plant : List.of(LandBlocks.TALL_DRY_GRASS.get(), LandBlocks.DEAD_REEDS.get())) {
            h.setBlock(floor, LandBlocks.ASH_GROUND.get());
            h.setBlock(high, Blocks.STONE);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(plant, 8));
            use(h, player, floor);
            h.assertBlockPresent(Blocks.AIR, low);
            h.setBlock(high, Blocks.AIR);
            for (BlockPos broken : List.of(low, high, floor)) {
                h.setBlock(floor, LandBlocks.ASH_GROUND.get());
                use(h, player, floor);
                h.assertTrue(h.getBlockState(low).is(plant) && h.getBlockState(low).getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER, plant + " went down as " + h.getBlockState(low));
                h.assertTrue(h.getBlockState(high).is(plant) && h.getBlockState(high).getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER, plant + " has no upper half");
                h.assertTrue(h.getBlockState(low).getCollisionShape(level, h.absolutePos(low)).isEmpty(), plant + " is bumped into");
                level.destroyBlock(h.absolutePos(broken), broken != floor, player);
                h.assertTrue(h.getBlockState(low).isAir() && h.getBlockState(high).isAir(), "with " + broken + " gone some of " + plant + " is left");
            }
            h.setBlock(low, Blocks.WATER);
            h.setBlock(floor, LandBlocks.CRACKED_MUD.get());
            use(h, player, floor);
            h.assertTrue(h.getBlockState(low).is(plant) && h.getBlockState(low).getFluidState().isSource() && h.getBlockState(high).getFluidState().isEmpty(), plant + " in water: " + h.getBlockState(low) + ", " + h.getBlockState(high));
            h.setBlock(low, Blocks.AIR);
        }
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(floor)).inflate(6)).isEmpty(), "something dropped");
        h.succeed();
    }

    private static String joined(BlockState branch) {
        TreeSet<String> sides = new TreeSet<>();
        for (Direction side : Direction.values()) if (branch.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) sides.add(side.getName());
        return String.join(" ", sides) + (branch.getValue(BranchBlock.ROOT) == BranchBlock.Root.NONE ? "" : " from " + branch.getValue(BranchBlock.ROOT).getSerializedName());
    }

    /** A branch reaches to trunks, to more of itself, burnt or not, and to leaves, and to nothing else; when one of them goes it lets go, and stays where it is. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void branchesJoinAndLetGo(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 3, 2);
        for (Block branch : List.of(LandBlocks.BARE_BRANCH.get(), LandBlocks.CHARRED_BRANCH.get(), LandBlocks.TOWN_BRANCH.get())) {
            h.setBlock(at, branch);
            h.assertValueEqual(joined(h.getBlockState(at)), "", branch + " alone");
            h.setBlock(at.west(), LandBlocks.BARE_TRUNK.get());
            h.assertValueEqual(joined(h.getBlockState(at)), "west from west", branch + " beside a trunk");
            h.setBlock(at.above(), LandBlocks.CHARRED_BRANCH.get());
            h.setBlock(at.south(), LandBlocks.BARE_BRANCH.get());
            h.assertValueEqual(joined(h.getBlockState(at)), "south up west from west", branch + " with others");
            h.assertValueEqual(joined(h.getBlockState(at.above())), "down", "the one above " + branch);
            h.setBlock(at.north(), TownBlocks.TOWN_LEAVES_WITHERED.get());
            h.setBlock(at.east(), Blocks.STONE);
            h.setBlock(at.below(), Blocks.OAK_LOG);
            h.assertValueEqual(joined(h.getBlockState(at)), "down north south up west from west", branch + " among leaves, stone and an oak");
            h.setBlock(at.east(), TownBlocks.TOWN_TRUNK.get());
            h.setBlock(at.west(), Blocks.AIR);
            h.assertValueEqual(joined(h.getBlockState(at)), "down east north south up", branch + " when its trunk is gone");
            for (Direction side : Direction.values()) h.setBlock(at.relative(side), Blocks.AIR);
            h.assertValueEqual(joined(h.getBlockState(at)), "", branch + " when all are gone");
            h.assertBlockPresent(branch, at);
            h.setBlock(at, Blocks.AIR);
        }
        h.succeed();
    }

    /** As the world is made nothing tells a block of its neighbours: set down as it is and asked to look round, it is as if a player had put it there. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aTreeIsPutTogetherAsTheWorldIsMade(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos foot = new BlockPos(1, 1, 2);
        Block trunk = LandBlocks.BARE_TRUNK.get(), branch = LandBlocks.BARE_BRANCH.get();
        Map<BlockPos, Block> tree = Map.of(foot, trunk, foot.above(), trunk, foot.above(2), branch, foot.above().east(), branch, foot.above().east(2), branch, foot.above(2).east(2), branch);
        tree.forEach((pos, block) -> level.setBlock(h.absolutePos(pos), block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        h.assertValueEqual(joined(h.getBlockState(foot.above().east())), "", "a branch nobody told");
        tree.keySet().forEach(pos -> level.setBlock(h.absolutePos(pos), Block.updateFromNeighbourShapes(h.getBlockState(pos), level, h.absolutePos(pos)), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        h.assertValueEqual(h.getBlockState(foot).getValue(BareTrunkBlock.TOP), BareTrunkBlock.Top.TRUNK, "the foot's upper end");
        h.assertValueEqual(h.getBlockState(foot.above()).getValue(BareTrunkBlock.TOP), BareTrunkBlock.Top.BRANCH, "the trunk's upper end");
        h.assertValueEqual(joined(h.getBlockState(foot.above(2))), "down", "the top");
        h.assertValueEqual(joined(h.getBlockState(foot.above().east())), "east west from west", "the limb");
        h.assertValueEqual(joined(h.getBlockState(foot.above().east(2))), "up west", "its bend");
        h.assertValueEqual(joined(h.getBlockState(foot.above(2).east(2))), "down", "its end");
        // And what is taken from it is seen to at once.
        h.destroyBlock(foot.above(2));
        h.assertValueEqual(h.getBlockState(foot.above()).getValue(BareTrunkBlock.TOP), BareTrunkBlock.Top.BROKEN, "the trunk's upper end, its branch gone");
        h.succeed();
    }

    /** Turned and mirrored with a structure a branch reaches to where its neighbours are then. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void branchesTurnWithTheirTree(GameTestHelper h) {
        BlockState one = LandBlocks.BARE_BRANCH.get().defaultBlockState().setValue(PipeBlock.WEST, true).setValue(PipeBlock.SOUTH, true).setValue(PipeBlock.UP, true).setValue(BranchBlock.ROOT, BranchBlock.Root.WEST);
        h.assertValueEqual(joined(one.rotate(h.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90)), "north up west from north", "turned right");
        h.assertValueEqual(joined(one.rotate(h.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_180)), "east north up from east", "turned about");
        h.assertValueEqual(joined(one.mirror(Mirror.FRONT_BACK)), "east south up from east", "mirrored");
        h.assertValueEqual(joined(one.mirror(Mirror.LEFT_RIGHT)), "north up west from west", "mirrored the other way");
        h.succeed();
    }

    /** Dead trees are wood: logs to who asks, cut with an axe, and they burn, unless they stand in water. A fallen trunk lies on the ground. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void deadTreesAreWood(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(2, 2, 2));
        for (Block trunk : List.of(LandBlocks.BARE_TRUNK.get(), LandBlocks.CHARRED_TRUNK.get())) {
            BlockState up = trunk.defaultBlockState();
            h.assertTrue(up.is(BlockTags.LOGS) && up.is(BlockTags.LOGS_THAT_BURN), trunk + " is no log");
            for (BareTrunkBlock.Top top : BareTrunkBlock.Top.values()) {
                AABB box = up.setValue(BareTrunkBlock.TOP, top).getCollisionShape(level, at).bounds();
                h.assertTrue(box.minY == 0 && box.getXsize() == 9 / 16.0 && box.maxY == (top == BareTrunkBlock.Top.BROKEN ? 11 / 16.0 : 1), trunk + " with " + top + " above is " + box);
            }
            for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
                AABB box = up.setValue(RotatedPillarBlock.AXIS, axis).getCollisionShape(level, at).bounds();
                h.assertTrue(box.minY == 0 && box.maxY == 9 / 16.0 && axis.choose(box.getXsize(), 0, box.getZsize()) == 1, trunk + " along " + axis + " is " + box);
            }
        }
        for (Block wood : List.of(LandBlocks.BARE_TRUNK.get(), LandBlocks.CHARRED_TRUNK.get(), LandBlocks.BARE_BRANCH.get(), LandBlocks.CHARRED_BRANCH.get(), LandBlocks.TOWN_BRANCH.get())) {
            BlockState state = wood.defaultBlockState();
            h.assertTrue(state.is(BlockTags.MINEABLE_WITH_AXE), wood + " is not cut with an axe");
            h.assertTrue(state.isFlammable(level, at, Direction.UP) && !state.setValue(BranchBlock.WATERLOGGED, true).isFlammable(level, at, Direction.UP), wood + " does not burn as wood does");
        }
        AABB branch = LandBlocks.BARE_BRANCH.get().defaultBlockState().setValue(PipeBlock.EAST, true).getCollisionShape(level, at).bounds();
        h.assertTrue(branch.maxX == 1 && branch.minX == 6 / 16.0 && branch.getYsize() == 0.25, "a branch to the east is " + branch);
        h.succeed();
    }

    /** What trees are good for: a log of the trunk of a live or a dead one, charcoal of a burnt one, a stick of a branch. */
    @GameTest(template = "gametest/empty")
    public static void treesGiveWood(GameTestHelper h) {
        java.util.Map<Block, net.minecraft.world.item.Item> gives = java.util.Map.of(dev.apoc.facility.town.TownBlocks.TOWN_TRUNK.get(), Items.SPRUCE_LOG, LandBlocks.BARE_TRUNK.get(), Items.OAK_LOG, LandBlocks.CHARRED_TRUNK.get(), Items.CHARCOAL,
                LandBlocks.TOWN_BRANCH.get(), Items.STICK, LandBlocks.BARE_BRANCH.get(), Items.STICK);
        gives.forEach((block, item) -> {
            var drops = Block.getDrops(block.defaultBlockState(), h.getLevel(), h.absolutePos(BlockPos.ZERO), null);
            h.assertTrue(drops.size() == 1 && drops.getFirst().is(item) && drops.getFirst().getCount() == 1, block + " gives " + drops);
        });
        h.assertTrue(Block.getDrops(LandBlocks.CHARRED_BRANCH.get().defaultBlockState(), h.getLevel(), h.absolutePos(BlockPos.ZERO), null).isEmpty(), "a burnt branch gives something");
        h.succeed();
    }
}
