package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Trees;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The trees of every look of the land, grown one after another in the same place ({@link Trees}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class TreeGameTests {
    private static final int EACH = 24, WIDE = 12, HIGH = 35;
    /** How high over the test's floor they grow: a slope goes down from there as well. */
    private static final BlockPos FOOT = new BlockPos(24, 12, 24);
    private static final TagKey<Block> TREES = TagKey.create(Registries.BLOCK, ApocLand.id("trees"));

    private TreeGameTests() {}

    /** What {@code stand} grows of {@code dice} on level ground, by where it is from its foot; what was there before is cleared. */
    private static Map<BlockPos, BlockState> grown(GameTestHelper h, Look.Stand stand, long dice) {
        return grown(h, stand, dice, (x, z) -> 0);
    }

    /** @param land how much higher the ground is there than at the foot */
    private static Map<BlockPos, BlockState> grown(GameTestHelper h, Look.Stand stand, long dice, IntBinaryOperator land) {
        bare(h, land);
        Trees.grow(h.getLevel(), h.absolutePos(FOOT), stand, dice);
        return all(h);
    }

    /** The mere land, with nothing on it. */
    private static void bare(GameTestHelper h, IntBinaryOperator land) {
        ServerLevel level = h.getLevel();
        BlockPos foot = h.absolutePos(FOOT);
        BlockPos.betweenClosed(foot.offset(-WIDE, -WIDE, -WIDE), foot.offset(WIDE, HIGH, WIDE)).forEach(at -> {
            BlockPos off = at.subtract(foot);
            BlockState there = (off.getY() < land.applyAsInt(off.getX(), off.getZ()) ? Blocks.STONE : Blocks.AIR).defaultBlockState();
            if (level.getBlockState(at) != there) level.setBlock(at, there, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        });
    }

    /** What stands there now. */
    private static Map<BlockPos, BlockState> all(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos foot = h.absolutePos(FOOT);
        Map<BlockPos, BlockState> all = new HashMap<>();
        BlockPos.betweenClosed(foot.offset(-WIDE, -WIDE, -WIDE), foot.offset(WIDE, HIGH, WIDE)).forEach(at -> {
            if (!level.isEmptyBlock(at) && !level.getBlockState(at).is(Blocks.STONE)) all.put(at.subtract(foot).immutable(), level.getBlockState(at));
        });
        return all;
    }

    /** All that grow so in any look of the land; at least one. */
    private static Set<Look.Stand> stands(GameTestHelper h, Predicate<Look.Shape> shape) {
        Set<Look.Stand> stands = new HashSet<>();
        h.getLevel().registryAccess().registryOrThrow(Look.KEY).forEach(look -> look.trees().stream().filter(s -> shape.test(s.shape())).forEach(stands::add));
        h.assertFalse(stands.isEmpty(), "no look has such trees");
        return stands;
    }

    /** Whether it is thicker than a block. */
    private static boolean old(Look.Stand stand) {
        return Set.of(Look.Shape.GREAT, Look.Shape.ELDER, Look.Shape.SNAG).contains(stand.shape());
    }

    /**
     * Old trees: a cedar has no leaf on its lower half and stands over all others, no limb of a dead one is low enough to be in anybody's way, under an old
     * broad tree one walks upright, and its crown is twice as wide as another's; one with a rope has it once.
     */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void oldTreesAreHighAndBareBelow(GameTestHelper h) {
        Set<Look.Stand> stands = stands(h, s -> s == Look.Shape.GREAT || s == Look.Shape.ELDER || s == Look.Shape.SNAG);
        h.assertTrue(stands.size() >= 7, "only " + stands.size() + " sorts of old trees");
        for (Look.Stand stand : stands) for (int dice = 1; dice <= EACH; dice++) {
            Map<BlockPos, BlockState> tree = grown(h, stand, dice(dice));
            String which = stand.shape() + " of " + stand.parts() + ", dice " + dice;
            int high = tree.keySet().stream().mapToInt(BlockPos::getY).max().orElse(0), wide = tree.keySet().stream().filter(at -> tree.get(at).is(BlockTags.LEAVES)).mapToInt(TreeGameTests::aside).max().orElse(0);
            int limb = tree.keySet().stream().filter(at -> !tree.get(at).is(BlockTags.LOGS)).mapToInt(BlockPos::getY).min().orElse(HIGH);
            if (stand.shape() == Look.Shape.GREAT) h.assertTrue(high >= stand.lowest() - 1 && high <= stand.highest() + 1 && limb * 2 >= stand.lowest(), which + " is " + high + " high, its lowest limb " + limb);
            else h.assertTrue(limb >= 4 && high >= 10, which + " is " + high + " high, its lowest limb " + limb);
            if (stand.shape() == Look.Shape.ELDER) h.assertTrue(wide >= 6, which + " has a crown of " + wide + " blocks each way");
            if (stand.shape() == Look.Shape.SNAG) h.assertTrue(wide == 0, which + " has leaves");
            long rope = tree.values().stream().filter(s -> s.toString().contains("kind=roped")).count();
            h.assertTrue(rope == (stand.parts().flatMap(Look.Parts::first).isPresent() ? 36 : 0), which + " has a rope round " + rope + " blocks");
        }
        h.succeed();
    }

    private static long dice(int n) {
        return n * 0x9E3779B97F4A7C15L;
    }

    /** How far a place is from the line straight up from the foot. */
    private static int aside(BlockPos at) {
        return Math.max(Math.abs(at.getX()), Math.abs(at.getZ()));
    }

    /** However the dice fall all wood of a tree holds together, side to side; each block of it knows its neighbours, and a dead one's limbs go no further than said. The same dice make the same tree. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void everyTreeIsOfOnePiece(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Set<Look.Stand> stands = stands(h, s -> true);
        h.assertTrue(stands.size() > 10, "only " + stands.size() + " sorts of trees");
        int branches = 0;
        for (Look.Stand stand : stands) for (int dice = 1; dice <= EACH; dice++) {
            long own = dice(dice);
            Map<BlockPos, BlockState> tree = grown(h, stand, own);
            String which = stand.shape() + " of " + stand.trunk().getBlock() + ", dice " + dice;
            Set<BlockPos> wood = new HashSet<>();
            Block branch = stand.branch().orElse(stand.trunk()).getBlock();
            tree.forEach((at, state) -> {
                if (state.is(stand.trunk().getBlock()) || state.is(branch) || state.is(BlockTags.LOGS)) wood.add(at);
            });
            // Between the roots of an old one it is hollow.
            BlockPos first = stand.parts().isPresent() ? BlockPos.ZERO.above(3) : BlockPos.ZERO;
            h.assertTrue(wood.contains(first), which + " has no foot");
            Set<BlockPos> held = new HashSet<>(Set.of(first));
            Deque<BlockPos> open = new ArrayDeque<>(held);
            while (!open.isEmpty()) {
                BlockPos at = open.remove();
                for (Direction side : Direction.values()) if (wood.contains(at.relative(side)) && held.add(at.relative(side))) open.add(at.relative(side));
            }
            h.assertTrue(held.equals(wood), which + ": " + (wood.size() - held.size()) + " blocks of its wood hang in the air");
            BlockPos foot = h.absolutePos(FOOT);
            for (BlockPos at : wood) {
                BlockState state = tree.get(at);
                h.assertValueEqual(state, Block.updateFromNeighbourShapes(state, level, foot.offset(at)), which + " at " + at);
                if (state.is(branch) && !state.is(stand.trunk().getBlock())) branches++;
                if (stand.shape() == Look.Shape.DEAD) h.assertTrue(Math.max(Math.abs(at.getX()), Math.abs(at.getZ())) <= Trees.REACH, which + " reaches to " + at);
            }
            // Whoever fells it goes from its wood to its leaves so, each one step further off than the last.
            tree.forEach((at, state) -> {
                if (!state.hasProperty(LeavesBlock.DISTANCE)) return;
                int far = state.getValue(LeavesBlock.DISTANCE);
                h.assertTrue(!state.getValue(LeavesBlock.PERSISTENT) && Stream.of(Direction.values()).map(at::relative).anyMatch(n -> far == 1 ? wood.contains(n) : tree.containsKey(n) && tree.get(n).hasProperty(LeavesBlock.DISTANCE) && tree.get(n).getValue(LeavesBlock.DISTANCE) == far - 1),
                        which + " has a leaf at " + at + " that hangs on nothing: " + state);
            });
            if (dice <= 3) h.assertTrue(tree.equals(grown(h, stand, own)), which + " is another tree the second time");
        }
        h.assertTrue(branches > 1000, "only " + branches + " branches in all");
        h.succeed();
    }

    /** Two that grow into each other come out the same whichever of them is there first: so it does not matter which chunk is made first. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void twoInOnePlaceAreTheSameEitherWay(GameTestHelper h) {
        BlockPos foot = h.absolutePos(FOOT);
        int[] pairs = new int[1];
        h.getLevel().registryAccess().registryOrThrow(Look.KEY).entrySet().forEach(look -> {
            List<Look.Stand> trees = look.getValue().trees();
            // Two old ones never do: they keep off each other (Strewn).
            for (int i = 0; i < trees.size(); i++) for (int k = i; k < trees.size(); k++) if (!old(trees.get(i)) || !old(trees.get(k))) for (int dice = 1; dice < 16; dice++) {
                List<Map<BlockPos, BlockState>> ways = new ArrayList<>();
                for (boolean other : new boolean[] {false, true}) {
                    bare(h, (x, z) -> 0);
                    for (int n = 0; n < 2; n++) {
                        boolean first = other == (n == 1);
                        Trees.grow(h.getLevel(), first ? foot : foot.offset(dice % 4, 0, dice / 4), trees.get(first ? i : k), dice(first ? dice : -dice));
                    }
                    ways.add(all(h));
                }
                pairs[0]++;
                Map<BlockPos, BlockState> one = ways.getFirst(), other = ways.getLast();
                List<BlockPos> not = Stream.concat(one.keySet().stream(), other.keySet().stream()).distinct().filter(at -> one.get(at) != other.get(at)).toList();
                h.assertTrue(not.isEmpty(), trees.get(i).shape() + " and " + trees.get(k).shape() + " of " + look.getKey().location().getPath() + ", dice " + dice + ": " + not.size() + " blocks are not the same the other way round, at " + (not.isEmpty() ? "" : not.getFirst().toShortString() + " " + one.get(not.getFirst()) + " and " + other.get(not.getFirst())));
            }
        });
        h.assertTrue(pairs[0] > 100, "only " + pairs[0] + " pairs");
        h.succeed();
    }

    /**
     * The game's mushrooms and sugar cane stand in the next chunk if that was made first, and do not if it was not: a tree is
     * the same either way, even with one of them on its foot. Of a cane it grows through nothing is left hanging over it.
     */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void whatGrowsInTheWayChangesNoTree(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos foot = h.absolutePos(FOOT);
        int without = 0;
        for (Look.Stand stand : stands(h, s -> true)) for (int dice = 1; dice <= EACH; dice++) {
            Map<BlockPos, BlockState> alone = grown(h, stand, dice(dice));
            bare(h, (x, z) -> 0);
            Random random = new Random(dice);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                int what = x == 0 && z == 0 ? dice % 2 : random.nextInt(24);
                for (int y = 0; y < (what == 0 ? 3 : what == 1 ? 1 : 0); y++) level.setBlock(foot.offset(x, y, z), (what == 0 ? Blocks.SUGAR_CANE : Blocks.BROWN_MUSHROOM).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            Trees.grow(level, foot, stand, dice(dice));
            Map<BlockPos, BlockState> all = all(h), tree = new HashMap<>(all);
            tree.values().removeIf(s -> !s.is(TREES));
            String which = stand.shape() + " of " + stand.trunk().getBlock() + ", dice " + dice;
            h.assertTrue(tree.equals(alone), which + " is another tree where mushrooms and cane grow: of " + tree.size() + " blocks, not of " + alone.size());
            all.forEach((at, state) -> h.assertFalse(state.is(Blocks.SUGAR_CANE) && at.getY() > 0 && !all.getOrDefault(at.below(), Blocks.AIR.defaultBlockState()).is(Blocks.SUGAR_CANE), which + " left cane hanging at " + at));
            if (all.values().stream().noneMatch(s -> s.is(Blocks.SUGAR_CANE))) without++;
        }
        h.assertValueEqual(without, 0, "trees with no cane round them");
        h.succeed();
    }

    /** A cedar is a pillar: high, without a leaf on its lower half, and narrow above it. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void cedarsArePillars(GameTestHelper h) {
        for (Look.Stand stand : stands(h, s -> s == Look.Shape.CEDAR)) for (int dice = 1; dice <= EACH; dice++) {
            Map<BlockPos, BlockState> tree = grown(h, stand, dice(dice));
            int high = 0, lowest = HIGH, wide = 0;
            while (tree.containsKey(new BlockPos(0, high, 0)) && tree.get(new BlockPos(0, high, 0)).is(BlockTags.LOGS)) high++;
            for (Map.Entry<BlockPos, BlockState> e : tree.entrySet()) if (e.getValue().is(BlockTags.LEAVES)) {
                lowest = Math.min(lowest, e.getKey().getY());
                wide = Math.max(wide, aside(e.getKey()));
            }
            h.assertTrue(high >= 14 && lowest * 2 >= high && wide <= 3, "one is " + high + " high, has its lowest leaf " + lowest + " up, and leaves as far as " + wide + " blocks from its trunk");
        }
        h.succeed();
    }

    /** Burnt conifers: some stand straight, with short stubs from a third of their height up, and some lean, but for half their height in a thick trunk. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void sparsStandAndSomeLean(GameTestHelper h) {
        for (Look.Stand stand : stands(h, s -> s == Look.Shape.SPAR || s == Look.Shape.LEANING)) for (int dice = 1; dice <= EACH; dice++) {
            Map<BlockPos, BlockState> tree = grown(h, stand, dice(dice));
            boolean spar = stand.shape() == Look.Shape.SPAR;
            BlockPos top = tree.keySet().stream().max(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
            int low = tree.keySet().stream().filter(at -> aside(at) > 0).mapToInt(BlockPos::getY).min().orElse(HIGH);
            String which = stand.shape() + " of " + stand.trunk().getBlock() + ", dice " + dice;
            if (spar) {
                h.assertTrue(tree.containsKey(top.offset(-top.getX(), 0, -top.getZ())) && top.getY() + 1 >= stand.lowest() / 2, which + " does not go straight up: its top is at " + top);
                h.assertTrue(low * 3 >= stand.lowest() && tree.keySet().stream().allMatch(at -> aside(at) <= 3), which + " has long limbs or low ones");
            } else {
                h.assertTrue(aside(top) >= 2, which + " does not lean: its top is at " + top);
                long trunk = tree.values().stream().filter(s -> s.is(BlockTags.LOGS)).count();
                h.assertTrue(2 * trunk + 1 >= top.getY() + 1, which + " is a branch on a stump: " + (top.getY() + 1) + " high with " + trunk + " of trunk");
            }
            h.assertTrue(tree.values().stream().noneMatch(s -> s.is(BlockTags.LEAVES)), which + " has leaves");
        }
        h.succeed();
    }

    /** A fallen tree lies with its trunk on the ground, and goes on a step up or down where a mere log would end; its boughs and its roots stand up. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void fallenTreesFollowTheGround(GameTestHelper h) {
        // A slope with a step every three blocks, whichever way one goes.
        IntBinaryOperator slope = (x, z) -> Math.floorDiv(x + 1, 3) + Math.floorDiv(z + 1, 3);
        for (Look.Stand stand : stands(h, s -> s == Look.Shape.FALLEN)) {
            int boughs = 0;
            for (int dice = 1; dice <= EACH; dice++) for (boolean level : new boolean[] {true, false}) {
                IntBinaryOperator land = level ? (x, z) -> 0 : slope;
                Map<BlockPos, BlockState> tree = grown(h, stand, dice(dice), land);
                String which = stand.trunk().getBlock() + " on " + (level ? "level ground" : "a slope") + ", dice " + dice;
                Set<BlockPos> trunk = new HashSet<>();
                tree.forEach((at, state) -> {
                    if (state.is(BlockTags.LOGS)) trunk.add(at);
                });
                int along = Math.max(length(trunk, Direction.Axis.X), length(trunk, Direction.Axis.Z));
                h.assertTrue(along >= stand.lowest(), which + " is only " + along + " long");
                for (BlockPos at : trunk) h.assertTrue(at.getY() == land.applyAsInt(at.getX(), at.getZ()) || trunk.contains(at.below()), which + " does not lie on the ground at " + at);
                Set<BlockPos> held = new HashSet<>(Set.of(BlockPos.ZERO));
                Deque<BlockPos> open = new ArrayDeque<>(held);
                while (!open.isEmpty()) {
                    BlockPos at = open.remove();
                    for (Direction side : Direction.values()) if (tree.containsKey(at.relative(side)) && held.add(at.relative(side))) open.add(at.relative(side));
                }
                h.assertTrue(held.equals(tree.keySet()), which + " is in pieces");
                if (tree.keySet().stream().anyMatch(at -> !trunk.contains(at) && at.getY() > land.applyAsInt(at.getX(), at.getZ()))) boughs++;
            }
            h.assertTrue(boughs > 1.6 * EACH, "of " + 2 * EACH + " only " + boughs + " have anything that stands up from them");
        }
        h.succeed();
    }

    /** Over a step it looks like loose logs: where there is a level way as long as the shortest of them it lies on that, if a longer way over a step is there or not. */
    @GameTest(template = "gametest/empty_48", timeoutTicks = 400)
    public static void fallenTreesLieLevelWhereTheyCan(GameTestHelper h) {
        for (Look.Stand stand : stands(h, s -> s == Look.Shape.FALLEN)) for (int dice = 1; dice <= 4 * EACH; dice++) {
            // A terrace six wide goes along z, with a wall across it after six blocks each way: the ways over its edges are longer.
            int off = dice % 6;
            Map<BlockPos, BlockState> tree = grown(h, stand, dice(dice), (x, z) -> Math.floorDiv(x + off, 6) + (Math.abs(z) > 5 ? 2 : 0));
            Set<BlockPos> trunk = new HashSet<>();
            tree.forEach((at, state) -> {
                if (state.is(BlockTags.LOGS)) trunk.add(at);
            });
            int along = Math.max(length(trunk, Direction.Axis.X), length(trunk, Direction.Axis.Z));
            h.assertTrue(along >= stand.lowest() && trunk.stream().allMatch(at -> at.getY() == 0), stand.trunk().getBlock() + ", dice " + dice + " is " + along + " long and lies at " + trunk);
        }
        h.succeed();
    }

    private static int length(Set<BlockPos> trunk, Direction.Axis along) {
        return (int) trunk.stream().mapToInt(at -> at.get(along)).distinct().count();
    }
}
