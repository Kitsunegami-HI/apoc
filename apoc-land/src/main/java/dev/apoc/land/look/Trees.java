package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The trees of the land, grown block by block: no two alike, and each the same whenever it is made. */
public final class Trees {
    /** How far from its foot, across, a limb goes at most. */
    public static final int REACH = 5;

    /** All that trees are of. */
    public static final TagKey<Block> TREES = TagKey.create(Registries.BLOCK, ApocLand.id("trees"));

    private Trees() {}

    /** How far from its foot any of {@code stand} may reach, in blocks. */
    static int reach(Look.Stand stand) {
        return switch (stand.shape()) {
            case BROADLEAF -> stand.highest() > 6 ? 7 : 5;
            case CEDAR -> 4;
            case DEAD -> REACH + (stand.leaves().isEmpty() ? 0 : 2);
            case STUMP -> 0;
            case LOG -> stand.highest() - 1;
        };
    }

    /**
     * One tree. It grows here first, by its dice and the lie of the land alone, as if no other stood by it, and is then put up:
     * so it is the same whichever of two neighbours the world makes first. Where two meet, a trunk goes before a branch, a
     * branch before leaves, and of two alike the one whose kind comes later, or the leaf that is nearer its wood.
     */
    private static final class Tree {
        private final WorldGenLevel level;
        private final BlockPos foot;
        private final BlockState trunk, branch;
        private final Map<BlockPos, BlockState> wood = new LinkedHashMap<>(), leaves = new LinkedHashMap<>();

        Tree(WorldGenLevel level, BlockPos foot, BlockState trunk, BlockState branch) {
            this.level = level;
            this.foot = foot;
            this.trunk = trunk;
            this.branch = branch;
        }

        void put(BlockPos at, BlockState state) {
            wood.put(at.immutable(), state);
        }

        void leaf(BlockPos at, BlockState leaf) {
            leaves.putIfAbsent(at.immutable(), leaf);
        }

        /** Whether the land leaves room there. */
        boolean free(BlockPos at) {
            BlockState there = level.getBlockState(at);
            return there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty() || there.is(TREES);
        }

        void stand() {
            hang();
            wood.forEach(this::set);
            // Once all of it is there, each branch looks round for what it joins on to, those of others beside it as well: as the world is made nothing tells them.
            Set<BlockPos> beside = new LinkedHashSet<>(wood.keySet());
            wood.keySet().forEach(at -> {
                for (Direction side : Direction.values()) beside.add(at.relative(side));
            });
            leaves.keySet().forEach(at -> {
                for (Direction side : Direction.values()) beside.add(at.relative(side));
            });
            for (BlockPos at : beside) {
                BlockState there = level.getBlockState(at);
                if (there.is(TREES) && !there.is(BlockTags.LEAVES)) level.setBlock(at, Block.updateFromNeighbourShapes(there, level, at), Block.UPDATE_CLIENTS);
            }
        }

        /** Puts up its leaves, each with how many steps it is from the wood it hangs on, as the game's own trees have it: by that whoever fells it finds them. */
        private void hang() {
            Deque<BlockPos> next = new ArrayDeque<>(wood.keySet());
            Map<BlockPos, Integer> steps = new HashMap<>();
            while (!next.isEmpty()) {
                BlockPos at = next.remove();
                int far = steps.getOrDefault(at, 0) + 1;
                for (Direction side : Direction.values()) {
                    BlockPos leaf = at.relative(side);
                    if (leaves.containsKey(leaf) && !wood.containsKey(leaf) && steps.putIfAbsent(leaf, far) == null) next.add(leaf);
                }
            }
            // What hangs on nothing of its own is left out.
            steps.forEach((at, far) -> {
                BlockState leaf = leaves.get(at);
                set(at, leaf.hasProperty(LeavesBlock.DISTANCE) ? leaf.setValue(LeavesBlock.DISTANCE, Math.min(far, LeavesBlock.DECAY_DISTANCE)).setValue(LeavesBlock.PERSISTENT, false) : leaf);
            });
        }

        private void set(BlockPos at, BlockState state) {
            BlockState there = level.getBlockState(at);
            if (there.is(TREES) ? before(state, there) : there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) level.setBlock(at, state, Block.UPDATE_CLIENTS);
        }

        private static boolean before(BlockState one, BlockState other) {
            int a = rank(one), b = rank(other);
            if (a != b) return a > b;
            if (one.is(other.getBlock())) return a == 0 && one.hasProperty(LeavesBlock.DISTANCE) && one.getValue(LeavesBlock.DISTANCE) < other.getValue(LeavesBlock.DISTANCE);
            return BuiltInRegistries.BLOCK.getId(one.getBlock()) > BuiltInRegistries.BLOCK.getId(other.getBlock());
        }

        private static int rank(BlockState state) {
            return state.is(BlockTags.LOGS) ? 2 : state.is(BlockTags.LEAVES) ? 0 : 1;
        }
    }

    /** One of {@code stand} with its foot at {@code foot}, if there is room for its trunk. */
    public static void grow(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice) {
        int high = stand.lowest() + (int) ((stand.highest() - stand.lowest() + 1) * Patches.roll(dice, 0));
        Tree tree = new Tree(level, foot, stand.trunk(), stand.branch().orElse(stand.trunk()));
        RandomSource random = RandomSource.create(dice);
        if (stand.shape() == Look.Shape.LOG) {
            log(tree, foot, high, dice);
        } else {
            for (int y = 0; y < high; y++) if (!tree.free(foot.above(y))) return;
            BlockState leaf = stand.leaves().isEmpty() ? null : stand.leaves().get((int) (stand.leaves().size() * Patches.roll(dice, 1)));
            switch (stand.shape()) {
                case BROADLEAF -> broadleaf(tree, foot, leaf, high, dice);
                case CEDAR -> cedar(tree, foot, leaf, high, dice, random);
                case DEAD -> dead(tree, foot, leaf, high, dice, random);
                default -> trunk(tree, foot, high);
            }
        }
        tree.stand();
    }

    /** A bole that forks, and a crown of several lumps, wider than it is high, each held up by a branch that shows below it. */
    private static void broadleaf(Tree tree, BlockPos foot, BlockState leaf, int high, long dice) {
        int r = high > 6 ? 3 : 2;
        BlockPos top = foot.above(high);
        lump(tree, top, r, 0.75f, leaf, dice);
        int limbs = 2 + (int) (3 * Patches.roll(dice, 2));
        float turn = 6.28f * Patches.roll(dice, 3);
        List<BlockPos> ends = new ArrayList<>();
        for (int i = 0; i < limbs; i++) {
            long own = Patches.dice(dice, i, 3, 0);
            double a = turn + i * 6.28 / limbs + Patches.roll(own, 0) - 0.5, far = r * (0.9 + 0.5 * Patches.roll(own, 1));
            BlockPos end = foot.offset((int) Math.round(Math.cos(a) * far), high - 1 - (int) (2 * Patches.roll(own, 2)), (int) Math.round(Math.sin(a) * far));
            lump(tree, end.above(), r - 1, 0.8f, leaf, own);
            ends.add(end);
        }
        trunk(tree, foot, high);
        for (int i = 0; i < limbs; i++) hold(tree, foot.above(Math.clamp(ends.get(i).getY() - foot.getY() - 1 - i % 2, 1, high - 1)), ends.get(i));
    }

    /** A branch from the bole up to a lump of leaves, as far as it is not in them. */
    private static void hold(Tree tree, BlockPos from, BlockPos to) {
        BlockPos at = from;
        for (int i = 0; i < 8; i++) {
            BlockPos left = to.subtract(at);
            Direction.Axis along = Math.abs(left.getX()) >= Math.abs(left.getZ()) ? Direction.Axis.X : Direction.Axis.Z;
            Direction out = Direction.fromAxisAndDirection(along, left.get(along) < 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            BlockPos next = at.relative(i % 2 == 0 || left.getY() <= 0 ? out : Direction.UP);
            if (!clear(tree, next, at)) next = at.relative(out);
            if (left.get(along) == 0 && next.getY() == at.getY() || !clear(tree, next, at) || tree.leaves.containsKey(next)) return;
            tree.put(at = next, tree.branch);
        }
    }

    /** Straight and tall, bare for its lower third but for the stubs of dead branches, then tier on tier of live ones, each narrower. */
    private static void cedar(Tree tree, BlockPos foot, BlockState leaf, int high, long dice, RandomSource random) {
        int bare = high / 3 + (int) (2 * Patches.roll(dice, 2));
        float widest = Math.min(3.4f, 1.4f + high * 0.13f);
        for (int y = bare; y <= high + 1; y++) {
            float up = (y - bare) / (float) (high + 1 - bare), r = widest * (1 - up) + 0.5f - (y % 2 == 0 ? 0.9f : 0);
            disc(tree, foot.above(y), Math.max(y >= high ? 0.4f : 1.1f, r), leaf, Patches.dice(dice, 0, y, 0));
        }
        tree.leaf(foot.above(high + 1), leaf);
        trunk(tree, foot, high);
        for (int y = 2; y < bare - 1; y++) {
            if (random.nextFloat() < 0.55f) bough(tree, foot.above(y), Direction.from2DDataValue(random.nextInt(4)), random.nextBoolean(), 1 + random.nextInt(2), false, 0, random);
        }
    }

    /**
     * A bare one. Its bole goes some way up and thins into a branch that forks, or is broken off; limbs leave it at different
     * heights, outwards and then up, some long and forked, some mere stubs. One in four has kept some leaves at their ends.
     */
    private static void dead(Tree tree, BlockPos foot, BlockState leaf, int high, long dice, RandomSource random) {
        boolean broken = high < 4 || random.nextFloat() < 0.3f;
        int bole = Math.max(broken ? 1 : 2, Math.round(high * (broken ? 0.55f + 0.4f * random.nextFloat() : 0.45f + 0.25f * random.nextFloat())));
        trunk(tree, foot, bole);
        List<BlockPos> ends = new ArrayList<>();
        int turn = random.nextInt(4);
        if (!broken) ends.add(bough(tree, foot.above(bole - 1), Direction.from2DDataValue(turn + 1 & 3), random.nextBoolean(), Math.round((high - bole) * 1.7f), true, 2, random));
        int limbs = high < 4 ? random.nextInt(2) : broken ? 1 + random.nextInt(3) : 2 + random.nextInt(2) + high / 5, lowest = Math.max(1, Math.round(bole * 0.4f));
        for (int i = 0; i < limbs; i++) {
            int y = Math.min(bole - 1, lowest + (int) ((bole - lowest) * (i + random.nextFloat()) / limbs)), length = random.nextFloat() < 0.3f ? 1 + random.nextInt(2) : 4 + random.nextInt(2 + high / 4);
            // The next one on the other side, more or less.
            turn += random.nextFloat() < 0.65f ? 2 : 1;
            ends.add(bough(tree, foot.above(y), Direction.from2DDataValue(turn & 3), random.nextBoolean(), length, false, 1 + length / 4, random));
        }
        if (leaf != null && random.nextFloat() < 0.25f) for (BlockPos end : ends) if (random.nextFloat() < 0.7f) lump(tree, end.above(), 1, 0.8f, leaf, Patches.dice(dice, end.getX(), end.getY(), end.getZ()));
    }

    /**
     * A branch that grows from {@code from}, outwards and up by turns, and forks now and then. Never beside anything of wood
     * but what it comes from: it would grow together with that. {@code up}: it starts upwards, from the top of a bole.
     *
     * @return where it ends
     */
    private static BlockPos bough(Tree tree, BlockPos from, Direction out, boolean left, int length, boolean up, int forks, RandomSource random) {
        Direction aside = left ? out.getCounterClockWise() : out.getClockWise(), last = null;
        List<BlockPos> grown = new ArrayList<>();
        BlockPos at = from;
        for (int i = 0; i < length; i++) {
            // Two steps out from the bole before it rises, or it would lean on it; and out again at its end, or it would stand there like an arm of a cactus.
            boolean rise = up ? i == 0 || last != Direction.UP || random.nextFloat() < 0.4f : i > 1 && i < length - 1 && (last != Direction.UP || random.nextFloat() < 0.25f);
            Direction side = i == 0 || random.nextFloat() < 0.6f ? out : aside;
            BlockPos next = null;
            for (Direction way : new Direction[] {rise ? Direction.UP : side, side, side == out ? aside : out, i > 1 || up ? Direction.UP : side}) {
                if (!clear(tree, at.relative(way), at)) continue;
                next = at.relative(way);
                last = way;
                break;
            }
            if (next == null) break;
            tree.put(next, tree.branch);
            grown.add(at = next);
        }
        for (int i = 1; i < grown.size() - 1 && forks > 0; i++) {
            if (random.nextFloat() >= 0.5f) continue;
            forks--;
            bough(tree, grown.get(i), random.nextBoolean() ? aside.getOpposite() : aside, random.nextBoolean(), 1 + random.nextInt(Math.max(1, length - i)), false, 0, random);
        }
        return at;
    }

    /** Whether a branch may go to {@code at} from {@code from}. */
    private static boolean clear(Tree tree, BlockPos at, BlockPos from) {
        if (Math.max(Math.abs(at.getX() - tree.foot.getX()), Math.abs(at.getZ() - tree.foot.getZ())) > REACH || !tree.free(at) || tree.wood.containsKey(at)) return false;
        for (Direction side : Direction.values()) if (!at.relative(side).equals(from) && tree.wood.containsKey(at.relative(side))) return false;
        return true;
    }

    /** One that fell long ago. */
    private static void log(Tree tree, BlockPos foot, int length, long dice) {
        Direction way = Direction.from2DDataValue((int) (4 * Patches.roll(dice, 1)));
        for (int k = 0; k < length; k++) {
            BlockPos at = foot.relative(way, k);
            if (!tree.free(at) || tree.level.getBlockState(at.below()).is(TREES) || !tree.level.getBlockState(at.below()).isFaceSturdy(tree.level, at.below(), Direction.UP)) return;
            tree.put(at, axis(tree.trunk, way.getAxis()));
        }
    }

    private static void trunk(Tree tree, BlockPos foot, int high) {
        for (int y = 0; y < high; y++) tree.put(foot.above(y), axis(tree.trunk, Direction.Axis.Y));
    }

    private static BlockState axis(BlockState wood, Direction.Axis along) {
        return wood.hasProperty(BlockStateProperties.AXIS) ? wood.setValue(BlockStateProperties.AXIS, along) : wood;
    }

    private static void lump(Tree tree, BlockPos middle, int r, float flat, BlockState leaf, long dice) {
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-r - 1, -r, -r - 1), middle.offset(r + 1, r, r + 1))) {
            double dx = at.getX() - middle.getX(), dy = (at.getY() - middle.getY()) / flat, dz = at.getZ() - middle.getZ();
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) <= r + 0.6 - 0.9 * Patches.roll(Patches.dice(dice, at.getX(), at.getY(), at.getZ()), 0)) tree.leaf(at, leaf);
        }
    }

    private static void disc(Tree tree, BlockPos middle, float r, BlockState leaf, long dice) {
        int far = (int) Math.ceil(r);
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-far, 0, -far), middle.offset(far, 0, far))) {
            double dx = at.getX() - middle.getX(), dz = at.getZ() - middle.getZ();
            if (Math.sqrt(dx * dx + dz * dz) <= r + 0.2 - 0.7 * Patches.roll(Patches.dice(dice, at.getX(), 0, at.getZ()), 0)) tree.leaf(at, leaf);
        }
    }
}
