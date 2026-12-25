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
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The trees of the land, grown block by block: no two alike, and each the same whenever it is made. */
public final class Trees {
    /** How far from its foot, across, a limb goes at most. */
    public static final int REACH = 5;
    /** And what is left of one on a burnt conifer. */
    private static final int STUB = 3;

    /** All that trees are of. */
    public static final TagKey<Block> TREES = TagKey.create(Registries.BLOCK, ApocLand.id("trees"));

    private Trees() {}

    /** How far from its foot any of {@code stand} may reach, in blocks. */
    static int reach(Look.Stand stand) {
        return switch (stand.shape()) {
            case BROADLEAF -> stand.highest() > 6 ? 7 : 5;
            case CEDAR, FIR -> 4;
            case BIRCH -> REACH;
            case DEAD -> REACH + (stand.leaves().isEmpty() ? 0 : 2);
            case SPAR -> STUB;
            case LEANING -> stand.highest() - stand.highest() / 2;
            case STUMP -> 0;
            case LOG -> stand.highest() - 1;
            case FALLEN -> stand.highest() + 1;
            case GREAT -> stand.parts().isPresent() ? 10 : 6;
            case ELDER -> 9;
            case SNAG -> 7;
        };
    }

    /**
     * One tree. It grows here first, by its dice and the lie of the land alone, as if no other stood by it, and is then put up:
     * so it is the same whichever of two neighbours the world makes first. Where two meet, a trunk goes before a branch, a
     * branch before leaves, a trunk that stands before one that lies, and of two alike the one whose kind comes later, or
     * the leaf that is nearer its wood.
     */
    private static final class Tree {
        private final WorldGenLevel level;
        private final BlockPos foot;
        private final BlockState trunk, branch;
        /** How far from its foot its branches may go. */
        private final int reach;
        /** Where nothing of it may be. */
        private final Predicate<BlockPos> shut;
        private final Map<BlockPos, BlockState> wood = new LinkedHashMap<>(), leaves = new LinkedHashMap<>();

        Tree(WorldGenLevel level, BlockPos foot, Look.Stand stand, Predicate<BlockPos> shut) {
            this.level = level;
            this.shut = shut;
            this.foot = foot;
            this.trunk = stand.trunk();
            this.branch = stand.branch().orElse(stand.trunk());
            this.reach = stand.shape() == Look.Shape.FALLEN || stand.shape() == Look.Shape.LEANING || stand.shape().big() ? Trees.reach(stand) : REACH;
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
            return (there.is(TREES) || room(there)) && !shut.test(at);
        }

        /** It grows through all that one walks through but water, the game's mushrooms and cane as well: those of the next chunk may be there already or not yet. */
        private static boolean room(BlockState there) {
            return !there.blocksMotion() && there.getFluidState().isEmpty();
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
                if (!there.is(TREES) || there.is(BlockTags.LEAVES) || old(there)) continue;
                // A branch does so from the beginning: it is not to matter which of its neighbours was there first.
                level.setBlock(at, Block.updateFromNeighbourShapes(there.is(BlockTags.LOGS) ? there : there.getBlock().defaultBlockState(), level, at), Block.UPDATE_CLIENTS);
            }
        }

        /** Puts up its leaves, each with how many steps it is from the wood it hangs on, as the game's own trees have it: by that whoever fells it finds them. */
        private void hang() {
            Deque<BlockPos> next = new ArrayDeque<>(wood.keySet());
            Map<BlockPos, Integer> steps = new HashMap<>();
            while (!next.isEmpty()) {
                BlockPos at = next.remove();
                int far = steps.getOrDefault(at, 0) + 1;
                if (far > LeavesBlock.DECAY_DISTANCE) break;
                for (Direction side : Direction.values()) {
                    BlockPos leaf = at.relative(side);
                    if (leaves.containsKey(leaf) && !wood.containsKey(leaf) && steps.putIfAbsent(leaf, far) == null) next.add(leaf);
                }
            }
            // What hangs on nothing of its own, or further off than can be told, is left out.
            steps.forEach((at, far) -> {
                BlockState leaf = leaves.get(at);
                set(at, leaf.hasProperty(LeavesBlock.DISTANCE) ? leaf.setValue(LeavesBlock.DISTANCE, far).setValue(LeavesBlock.PERSISTENT, false) : leaf);
            });
        }

        private void set(BlockPos at, BlockState state) {
            BlockState there = level.getBlockState(at);
            if ((there.is(TREES) ? !before(state, there) : !room(there)) || shut.test(at)) return;
            level.setBlock(at, state, Block.UPDATE_CLIENTS);
            // Of a cane or a high plant that stood there the rest goes as well: as the world is made nothing else takes it away.
            for (BlockPos up = at.above(); !level.getBlockState(up).canSurvive(level, up); up = up.above()) level.setBlock(up, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        private static boolean before(BlockState one, BlockState other) {
            int a = rank(one), b = rank(other);
            if (a != b) return a > b;
            if (one.is(other.getBlock())) return a == 0 && one.hasProperty(LeavesBlock.DISTANCE) && one.getValue(LeavesBlock.DISTANCE) < other.getValue(LeavesBlock.DISTANCE);
            return BuiltInRegistries.BLOCK.getId(one.getBlock()) > BuiltInRegistries.BLOCK.getId(other.getBlock());
        }

        private static int rank(BlockState state) {
            if (!state.is(BlockTags.LOGS)) return state.is(BlockTags.LEAVES) ? 0 : 1;
            if (old(state)) return 5;
            // Of two that lie across each other one has to give way, whichever it is.
            return switch (state.getOptionalValue(BlockStateProperties.AXIS).orElse(Direction.Axis.Y)) {
                case Z -> 2;
                case X -> 3;
                case Y -> 4;
            };
        }
    }

    /** Whether it is a piece of a trunk that is thicker than a block: no log lies or stands as it does. */
    private static boolean old(BlockState state) {
        return state.is(BlockTags.LOGS) && !state.hasProperty(BlockStateProperties.AXIS);
    }

    /** How long the trunk is that these dice give. */
    private static int length(Look.Stand stand, long dice) {
        return stand.lowest() + (int) ((stand.highest() - stand.lowest() + 1) * Patches.roll(dice, 0));
    }

    /** And how high all of it reaches over the ground. */
    static int high(Look.Stand stand, long dice) {
        return switch (stand.shape()) {
            case LOG -> 1;
            case FALLEN -> 4;
            case STUMP -> length(stand, dice);
            default -> length(stand, dice) + 2;
        };
    }

    public static void grow(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice) {
        grow(level, foot, stand, dice, at -> false);
    }

    /** One of {@code stand} with its foot at {@code foot}, if there is room for its trunk; none of it where it is {@code shut}. */
    static void grow(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice, Predicate<BlockPos> shut) {
        if (stand.shape().big()) {
            old(level, foot, stand, dice, shut);
            return;
        }
        int high = length(stand, dice);
        Tree tree = new Tree(level, foot, stand, shut);
        RandomSource random = RandomSource.create(dice);
        if (stand.shape() == Look.Shape.LOG) {
            log(tree, foot, high, dice);
        } else if (stand.shape() == Look.Shape.FALLEN) {
            fallen(tree, foot, stand.lowest(), high, dice, random);
        } else {
            for (int y = 0; y < high; y++) if (!tree.free(foot.above(y))) return;
            BlockState leaf = stand.leaves().isEmpty() ? null : stand.leaves().get((int) (stand.leaves().size() * Patches.roll(dice, 1)));
            switch (stand.shape()) {
                case BROADLEAF -> broadleaf(tree, foot, leaf, high, dice);
                case CEDAR -> cedar(tree, foot, leaf, high, dice, random);
                case FIR -> fir(tree, foot, leaf, high, dice);
                case BIRCH -> birch(tree, foot, high, random);
                case DEAD -> dead(tree, foot, leaf, high, dice, random);
                case SPAR -> spar(tree, foot, high, random);
                case LEANING -> leaning(tree, foot, high, random);
                default -> trunk(tree, foot, high);
            }
        }
        tree.stand();
    }

    /**
     * An old one, thicker than a block, its middle over {@code foot}: of {@link Look.Parts}, or of two by two trunks, {@code foot} the
     * north-western, each going down to the ground it stands on. It goes before all others that stand in its way.
     */
    static void old(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice, Predicate<BlockPos> shut) {
        Tree tree = new Tree(level, foot, stand, shut);
        RandomSource random = RandomSource.create(dice);
        int high = length(stand, dice), bare = Math.round(high * stand.bare());
        List<BlockPos> feet = new ArrayList<>(List.of(foot));
        if (stand.parts().isPresent()) {
            Look.Parts of = stand.parts().get();
            // What is over the thick part: the thin end of a conifer, the crown of a broad tree, nothing over a broken one.
            int over = stand.shape() == Look.Shape.GREAT ? 5 : stand.shape() == Look.Shape.ELDER ? 8 : 0, up = part(tree, of.roots(), 0, random);
            for (int i = 0, lengths = Math.max(1, (high - 7 - over) / 4); i < lengths; i++) up = part(tree, i == 0 ? of.first().orElse(of.trunk()) : of.trunk(), up, random);
            // Its crown begins where it thins, or one saw a stake with a small tree on it.
            if (stand.shape() == Look.Shape.GREAT) bare = Math.min(bare, up - 1);
            if (of.top().isPresent()) up = part(tree, of.top().get(), up, random);
            else bare = up;
            if (stand.shape() == Look.Shape.SNAG) high = up;
            for (; up < high; up++) tree.put(foot.above(up), axis(tree.trunk, Direction.Axis.Y));
        } else {
            for (int i = 1; i < 4; i++) feet.add(foot.offset(i & 1, 0, i >> 1));
            BlockPos one = feet.get(random.nextInt(4));
            for (BlockPos column : feet) {
                for (int y = -1; y >= -4 && tree.free(column.above(y)); y--) tree.put(column.above(y), axis(tree.trunk, Direction.Axis.Y));
                for (int y = 0; y < (column == one ? high : Math.round(high * 0.7f)); y++) tree.put(column.above(y), axis(tree.trunk, Direction.Axis.Y));
            }
        }
        for (BlockPos at : tree.wood.keySet()) if (!tree.free(at)) return;
        BlockState leaf = stand.leaves().isEmpty() ? null : stand.leaves().get((int) (stand.leaves().size() * Patches.roll(dice, 1)));
        // Where three of the four trunks end.
        if (feet.size() > 1) for (int up = 0; up < 3; up++) pad(tree, foot.above(Math.round(high * 0.7f) - 1 + up), 2.4f - 0.4f * up, leaf, Patches.dice(dice, 0, up, 8));
        switch (stand.shape()) {
            case GREAT -> crown(tree, feet, foot.getY() + bare, foot.getY() + high, stand.parts().isPresent() ? 3.7f : 2.2f, leaf, dice, random);
            case ELDER -> spread(tree, foot, leaf, bare, high, dice, random);
            default -> stubs(tree, foot, bare, high, random);
        }
        tree.stand();
    }

    /** Sets a template on what there is of a trunk, turned as it falls; gives back how high that is then. */
    private static int part(Tree tree, ResourceLocation id, int up, RandomSource random) {
        Drawn its = Drawn.of(tree.level, id, Rotation.values()[random.nextInt(4)]);
        its.blocks().forEach((at, state) -> tree.put(tree.foot.offset(at.getX(), up + at.getY(), at.getZ()), state));
        return up + its.high();
    }

    /** The outermost wood of a trunk in that direction. */
    private static BlockPos side(Tree tree, BlockPos from, Direction way) {
        BlockPos at = from;
        while (tree.wood.containsKey(at.relative(way))) at = at.relative(way);
        return at;
    }

    /**
     * The crown of an old conifer: a limb at each level or every other, {@code length} and a bit at the lowest and shorter the higher, turned by a half or a
     * quarter from the last, with a flat pad of leaves at its end. No lids: one sees up between them.
     */
    private static void crown(Tree tree, List<BlockPos> feet, int bare, int top, float length, BlockState leaf, long dice, RandomSource random) {
        int turn = random.nextInt(4);
        for (int y = bare; y < top; ) {
            Direction way = Direction.from2DDataValue(turn & 3), aside = random.nextBoolean() ? way.getCounterClockWise() : way.getClockWise();
            float left = (top - y) / (float) Math.max(1, top - bare);
            int far = Math.max(1, Math.round(0.6f + length * left + 0.8f * random.nextFloat())), level = y;
            BlockPos stem = feet.get(random.nextInt(feet.size())).atY(y);
            if (!tree.wood.containsKey(stem)) stem = feet.stream().map(f -> f.atY(level)).filter(tree.wood::containsKey).findFirst().orElse(stem);
            BlockPos at = stem = side(tree, stem, way);
            for (int i = 0; i < far; i++) {
                BlockPos next = at.relative(i == far - 1 && far > 2 ? Direction.UP : i > 1 && random.nextFloat() < 0.3f ? aside : way);
                if (!clear(tree, next, at)) break;
                tree.put(at = next, tree.branch);
            }
            if (!at.equals(stem)) pad(tree, at, 1.4f + 0.36f * length * left, leaf, Patches.dice(dice, at.getX(), at.getY(), at.getZ()));
            turn += random.nextFloat() < 0.55f ? 2 : 1;
            y += left < 0.4f || feet.size() > 1 ? 1 : 2;
        }
        for (BlockPos foot : feet) {
            if (tree.wood.containsKey(foot.atY(top - 1))) for (int up = 0; up < 2; up++) tree.leaf(foot.atY(top + up), leaf);
            // Short sprays round the upper stem, so that the top is no bare pole.
            for (int y = (bare + top) / 2; y < top; y++) if (tree.wood.containsKey(foot.atY(y))) for (Direction way : Direction.Plane.HORIZONTAL)
                if (Patches.roll(Patches.dice(dice, y, 6, way.get2DDataValue()), 0) < 0.6f) tree.leaf(foot.atY(y).relative(way), leaf);
        }
    }

    private static void pad(Tree tree, BlockPos middle, float r, BlockState leaf, long dice) {
        int far = (int) Math.ceil(r);
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) {
            BlockPos at = middle.offset(dx, 0, dz);
            double away = Math.hypot(dx, dz);
            if (away > r + 0.2 - 0.8 * Patches.roll(Patches.dice(dice, at.getX(), 0, at.getZ()), 0)) continue;
            tree.leaf(at, leaf);
            if (away < r - 1.1) tree.leaf(at.above(), leaf);
        }
    }

    /**
     * The crown of an old broad tree. Its thick trunk is short: {@code up} blocks over the ground it forks into five stems, the middle one going on to {@code high}, the others up
     * and far out, each into lumps of leaves: over a wide, dark floor on which one walks upright.
     */
    private static void spread(Tree tree, BlockPos foot, BlockState leaf, int up, int high, long dice, RandomSource random) {
        lump(tree, foot.above(high), 3, 0.75f, leaf, dice);
        // So that nobody sees where the thick one ends.
        lump(tree, foot.above(up + 1), 2, 0.5f, leaf, dice >>> 8);
        for (int y = up; y < high; y++) tree.put(foot.above(y), axis(tree.trunk, Direction.Axis.Y));
        float turn = random.nextFloat() - 0.5f;
        for (int i = 0; i < 4; i++) {
            long own = Patches.dice(dice, i, 3, 0);
            BlockPos stem = foot.offset(i == 0 || i == 3 ? 1 : -1, up - 1, i < 2 ? 1 : -1);
            for (int y = 1 + random.nextInt(3); y > 0; y--) tree.put(stem = stem.above(), axis(tree.trunk, Direction.Axis.Y));
            double a = Math.PI / 4 + i * Math.PI / 2 + turn, far = 4.4 + 1.2 * Patches.roll(own, 0);
            BlockPos out = new BlockPos(foot.getX() + (int) Math.round(Math.cos(a) * far), stem.getY() + 1 + (int) (2 * Patches.roll(own, 1)), foot.getZ() + (int) Math.round(Math.sin(a) * far));
            lump(tree, out.above(), 3, 0.7f, leaf, own);
            hold(tree, stem, out);
            // And one between two of those, from the middle stem.
            BlockPos between = foot.offset((int) Math.round(Math.cos(a + Math.PI / 4) * 3.6), Math.min(high - 1, up + 4 + i % 2), (int) Math.round(Math.sin(a + Math.PI / 4) * 3.6));
            lump(tree, between.above(), 2, 0.8f, leaf, own >>> 8);
            hold(tree, foot.above(between.getY() - foot.getY() - 1), between);
        }
    }

    /** What is left of the limbs of a dead one. */
    private static void stubs(Tree tree, BlockPos foot, int bare, int high, RandomSource random) {
        int turn = random.nextInt(4);
        for (int y = bare; y < high - 3; y += 1 + random.nextInt(3)) {
            Direction way = Direction.from2DDataValue(turn & 3);
            int length = 2 + random.nextInt(4);
            bough(tree, side(tree, foot.above(y), way), way, random.nextBoolean(), length, false, length / 3, random);
            turn += random.nextFloat() < 0.5f ? 2 : 1;
        }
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

    /** A pillar: straight and tall, bare to more than half its height but for the stubs of dead branches, then tier on tier of live ones, each narrower. */
    private static void cedar(Tree tree, BlockPos foot, BlockState leaf, int high, long dice, RandomSource random) {
        int bare = Math.round(high * (0.52f + 0.12f * Patches.roll(dice, 2)));
        float widest = Math.min(2.6f, 1.2f + high * 0.07f);
        for (int y = bare; y <= high + 1; y++) {
            // Drawn in at its lower end as well: a crown that is widest there is a lid from below.
            float up = (y - bare) / (float) (high + 1 - bare), r = widest * Math.min(1 - up, 0.5f + 2 * up) + 0.5f - (y % 2 == 0 ? 0.9f : 0);
            disc(tree, foot.above(y), Math.max(y >= high ? 0.4f : 1.1f, r), leaf, Patches.dice(dice, 0, y, 0));
        }
        tree.leaf(foot.above(high + 1), leaf);
        trunk(tree, foot, high);
        for (int y = Math.max(3, bare / 3); y < bare - 1; y++) {
            if (random.nextFloat() < 0.4f) bough(tree, foot.above(y), Direction.from2DDataValue(random.nextInt(4)), random.nextBoolean(), 1 + random.nextInt(2), false, 0, random);
        }
    }

    /** A young one that stands by itself: a cone, live nearly down to the snow, tier over tier, each a little narrower and its edge ragged. */
    private static void fir(Tree tree, BlockPos foot, BlockState leaf, int high, long dice) {
        // One walks under a high one, bent.
        int bare = high > 11 ? 3 : high > 6 ? 2 : 1;
        float widest = Math.min(3.4f, 0.8f + high * 0.2f);
        for (int y = bare; y <= high + 1; y++) {
            float up = (y - bare) / (float) (high + 1 - bare), r = widest * (1 - up) * Math.min(1, 0.7f + up) + 0.5f - ((y - bare) % 2 == 1 ? 1f : 0);
            disc(tree, foot.above(y), Math.max(y >= high ? 0.4f : 1.1f, r), leaf, Patches.dice(dice, 0, y, 0));
        }
        tree.leaf(foot.above(high + 1), leaf);
        trunk(tree, foot, high);
    }

    /** A slim bare one: a pale stem that thins to a switch, and from a third of its height on short limbs, on all sides by turns, that go out a step and then up. */
    private static void birch(Tree tree, BlockPos foot, int high, RandomSource random) {
        int bole = Math.max(2, Math.round(high * (0.5f + 0.15f * random.nextFloat()))), turn = random.nextInt(4);
        trunk(tree, foot, bole);
        for (int y = bole; y < high; y++) tree.put(foot.above(y), tree.branch);
        for (int y = Math.max(2, high / 3); y < high - 1; y++) {
            if (random.nextFloat() >= 0.9f) continue;
            turn += 1 + random.nextInt(3);
            Direction way = Direction.from2DDataValue(turn & 3);
            BlockPos at = foot.above(y), next = at.relative(way);
            if (!clear(tree, next, at)) continue;
            tree.put(next, tree.branch);
            for (int i = 0, long_ = Math.min(high - y - 1, 1 + random.nextInt(3)); i < long_; i++) {
                BlockPos up = i == 1 && random.nextBoolean() ? next.relative(way) : next.above();
                if (!clear(tree, up, next)) break;
                tree.put(next = up, tree.branch);
            }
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

    /** A conifer the fire went through: its trunk goes straight up and thins to a point, or is broken off, and has short stubs of its branches from a third of its height up. */
    private static void spar(Tree tree, BlockPos foot, int high, RandomSource random) {
        boolean broken = random.nextFloat() < 0.3f;
        int bole = Math.round(high * (broken ? 0.6f : 0.8f)), turn = random.nextInt(4);
        trunk(tree, foot, bole);
        if (!broken) for (int y = bole; y < high; y++) tree.put(foot.above(y), tree.branch);
        for (int y = (high + 2) / 3; y < (broken ? bole : high - 1); y++) {
            if (random.nextFloat() >= 0.6f) continue;
            // Never over the one below, or they would grow together.
            turn += 1 + random.nextInt(3);
            bough(tree, foot.above(y), Direction.from2DDataValue(turn & 3), random.nextBoolean(), 1 + random.nextInt(y < bole / 2 ? STUB : 2), false, 0, random);
        }
    }

    /** One that goes over to one side: the lower half of its trunk stands, the rest leans out, one block for each block up, with stubs at both its sides. */
    private static void leaning(Tree tree, BlockPos foot, int high, RandomSource random) {
        int bole = high / 2 + random.nextInt(2);
        trunk(tree, foot, bole);
        Direction way = Direction.from2DDataValue(random.nextInt(4));
        BlockPos at = foot.above(bole - 1);
        for (int i = 0; i < 2 * (high - bole); i++) {
            BlockPos next = i % 2 == 0 ? at.above() : at.relative(way);
            if (!clear(tree, next, at)) return;
            tree.put(at = next, tree.branch);
            if (i > 2 && random.nextFloat() < 0.35f) bough(tree, at, random.nextBoolean() ? way.getClockWise() : way.getCounterClockWise(), false, 1 + random.nextInt(2), false, 0, random);
        }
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
        if (Math.max(Math.abs(at.getX() - tree.foot.getX()), Math.abs(at.getZ() - tree.foot.getZ())) > tree.reach || !tree.free(at) || tree.wood.containsKey(at)) return false;
        for (Direction side : Direction.values()) if (!at.relative(side).equals(from) && tree.wood.containsKey(at.relative(side))) return false;
        return true;
    }

    /** One that fell long ago. */
    private static void log(Tree tree, BlockPos foot, int length, long dice) {
        Direction way = Direction.from2DDataValue((int) (4 * Patches.roll(dice, 1)));
        for (int k = 0; k < length; k++) {
            BlockPos at = foot.relative(way, k);
            if (!tree.free(at) || !ground(tree, at.below())) return;
            tree.put(at, axis(tree.trunk, way.getAxis()));
        }
    }

    /**
     * One that came down whole: its trunk lies along the ground, a step up or down with it, broken over each step; its
     * roots stand up in a fan behind its thick end, and boughs from its other half. Over a step it looks like loose logs: so
     * it lies level where there is room for the shortest of its kind, along a hillside, and else the way with most room and
     * fewest steps.
     */
    private static void fallen(Tree tree, BlockPos foot, int shortest, int length, long dice, RandomSource random) {
        List<BlockPos> lies = List.of();
        Direction way = Direction.NORTH;
        int best = Integer.MIN_VALUE;
        for (int i = 0; i < 4; i++) {
            Direction to = Direction.from2DDataValue((int) (4 * Patches.roll(dice, 1)) + i & 3);
            List<BlockPos> there = lies(tree, foot, to, length);
            int level = (int) there.stream().takeWhile(at -> at.getY() == foot.getY()).count();
            int worth = level >= shortest ? length + level : there.size() - 2 * (int) IntStream.range(1, there.size()).filter(k -> there.get(k).getY() != there.get(k - 1).getY()).count();
            if (worth <= best) continue;
            best = worth;
            lies = level >= shortest ? there.subList(0, level) : there;
            way = to;
        }
        if (lies.size() < 4) return;
        for (int k = 0; k < lies.size(); k++) {
            BlockPos at = lies.get(k), last = lies.get(Math.max(0, k - 1));
            tree.put(at, axis(tree.trunk, way.getAxis()));
            // Over a step the upper piece reaches out as far as the lower one begins.
            if (at.getY() != last.getY()) tree.put(at.getY() > last.getY() ? last.above() : at.above(), axis(tree.trunk, way.getAxis()));
        }
        BlockPos roots = foot.relative(way.getOpposite());
        if (clear(tree, roots, foot)) {
            tree.put(roots, tree.branch);
            for (Direction side : new Direction[] {way.getClockWise(), way.getCounterClockWise(), Direction.UP}) {
                BlockPos root = roots.relative(side);
                if (!clear(tree, root, roots)) continue;
                tree.put(root, tree.branch);
                // Those at its sides go on out before they rise, or all would be one lump.
                BlockPos on = root.relative(side);
                if (random.nextFloat() < 0.7f && clear(tree, on, root)) {
                    tree.put(on, tree.branch);
                    if (side != Direction.UP && clear(tree, on.above(), on)) tree.put(on.above(), tree.branch);
                }
            }
        }
        int half = lies.size() / 2;
        for (int i = 2 + random.nextInt(3); i > 0; i--) {
            BlockPos from = lies.get(half + random.nextInt(lies.size() - half));
            Direction side = i % 2 == 0 ? way.getClockWise() : way.getCounterClockWise();
            // The trunk is low in its block: a branch joins it from beside, not from above.
            BlockPos at = from.relative(side);
            if (!clear(tree, at, from)) continue;
            tree.put(at, tree.branch);
            bough(tree, at, random.nextBoolean() ? side : way, random.nextBoolean(), 2 + random.nextInt(3), true, 1, random);
        }
    }

    /** Where a trunk comes to lie that fell {@code way} from {@code foot}, as far as there is room and no step of more than one, nor one right after another. */
    private static List<BlockPos> lies(Tree tree, BlockPos foot, Direction way, int length) {
        List<BlockPos> all = new ArrayList<>(List.of(foot));
        while (all.size() < length) {
            BlockPos last = all.getLast(), next = null;
            for (int up = 1; up >= -1 && next == null; up--) {
                BlockPos at = last.relative(way).above(up);
                if (tree.free(at) && tree.free(up > 0 ? last.above() : at.above(-up)) && ground(tree, at.below())) next = at;
            }
            if (next == null || next.getY() != last.getY() && (all.size() < 2 || all.get(all.size() - 2).getY() != last.getY())) break;
            all.add(next);
        }
        return all;
    }

    /** Whether something can lie there, on the land itself. */
    private static boolean ground(Tree tree, BlockPos at) {
        BlockState there = tree.level.getBlockState(at);
        return !there.is(TREES) && there.isFaceSturdy(tree.level, at, Direction.UP);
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
