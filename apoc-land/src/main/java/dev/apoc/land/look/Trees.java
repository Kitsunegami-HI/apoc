package dev.apoc.land.look;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The trees of the land, grown block by block: no two alike, and each the same whenever it is made. */
public final class Trees {
    /** How far from its foot, across, a limb goes at most. */
    public static final int REACH = 5;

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

    /** The wood of one tree as it is put up, block by block. */
    private record Wood(WorldGenLevel level, BlockPos foot, BlockState trunk, BlockState branch, List<BlockPos> all) {
        void put(BlockPos at, BlockState state) {
            level.setBlock(at, state, Block.UPDATE_CLIENTS);
            all.add(at.immutable());
        }

        /** Once all of it is there, each block looks round for what it joins on to: as the world is made nothing tells it. */
        void join() {
            for (BlockPos at : all) level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), Block.UPDATE_CLIENTS);
        }

        boolean wood(BlockPos at) {
            BlockState there = level.getBlockState(at);
            return there.is(BlockTags.LOGS) || there.is(branch.getBlock());
        }
    }

    /** One of {@code stand} with its foot at {@code foot}, if there is room for its trunk. */
    public static void grow(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice) {
        int high = stand.lowest() + (int) ((stand.highest() - stand.lowest() + 1) * Patches.roll(dice, 0));
        Wood wood = new Wood(level, foot, stand.trunk(), stand.branch().orElse(stand.trunk()), new ArrayList<>());
        RandomSource random = RandomSource.create(dice);
        if (stand.shape() == Look.Shape.LOG) {
            log(wood, foot, high, dice);
        } else {
            for (int y = 0; y < high; y++) if (!free(level, foot.above(y))) return;
            BlockState leaf = stand.leaves().isEmpty() ? null : stand.leaves().get((int) (stand.leaves().size() * Patches.roll(dice, 1)));
            switch (stand.shape()) {
                case BROADLEAF -> broadleaf(wood, foot, leaf, high, dice);
                case CEDAR -> cedar(wood, foot, leaf, high, dice, random);
                case DEAD -> dead(wood, foot, leaf, high, dice, random);
                default -> trunk(wood, foot, high);
            }
        }
        wood.join();
    }

    /** A bole that forks, and a crown of several lumps, wider than it is high, each held up by a branch that shows below it. */
    private static void broadleaf(Wood wood, BlockPos foot, BlockState leaf, int high, long dice) {
        int r = high > 6 ? 3 : 2;
        BlockPos top = foot.above(high);
        lump(wood.level, top, r, 0.75f, leaf, dice);
        int limbs = 2 + (int) (3 * Patches.roll(dice, 2));
        float turn = 6.28f * Patches.roll(dice, 3);
        List<BlockPos> ends = new ArrayList<>();
        for (int i = 0; i < limbs; i++) {
            long own = Patches.dice(dice, i, 3, 0);
            double a = turn + i * 6.28 / limbs + Patches.roll(own, 0) - 0.5, far = r * (0.9 + 0.5 * Patches.roll(own, 1));
            BlockPos end = foot.offset((int) Math.round(Math.cos(a) * far), high - 1 - (int) (2 * Patches.roll(own, 2)), (int) Math.round(Math.sin(a) * far));
            lump(wood.level, end.above(), r - 1, 0.8f, leaf, own);
            ends.add(end);
        }
        trunk(wood, foot, high);
        for (int i = 0; i < limbs; i++) hold(wood, foot.above(Math.clamp(ends.get(i).getY() - foot.getY() - 1 - i % 2, 1, high - 1)), ends.get(i));
    }

    /** A branch from the bole up to a lump of leaves, as far as it is not in them. */
    private static void hold(Wood wood, BlockPos from, BlockPos to) {
        BlockPos at = from;
        for (int i = 0; i < 8; i++) {
            BlockPos left = to.subtract(at);
            Direction.Axis along = Math.abs(left.getX()) >= Math.abs(left.getZ()) ? Direction.Axis.X : Direction.Axis.Z;
            Direction out = Direction.fromAxisAndDirection(along, left.get(along) < 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            BlockPos next = at.relative(i % 2 == 0 || left.getY() <= 0 ? out : Direction.UP);
            if (!clear(wood, next, at)) next = at.relative(out);
            if (left.get(along) == 0 && next.getY() == at.getY() || !clear(wood, next, at) || wood.level.getBlockState(next).is(BlockTags.LEAVES)) return;
            wood.put(at = next, wood.branch);
        }
    }

    /** Straight and tall, bare for its lower third but for the stubs of dead branches, then tier on tier of live ones, each narrower. */
    private static void cedar(Wood wood, BlockPos foot, BlockState leaf, int high, long dice, RandomSource random) {
        int bare = high / 3 + (int) (2 * Patches.roll(dice, 2));
        float widest = Math.min(3.4f, 1.4f + high * 0.13f);
        for (int y = bare; y <= high + 1; y++) {
            float up = (y - bare) / (float) (high + 1 - bare), r = widest * (1 - up) + 0.5f - (y % 2 == 0 ? 0.9f : 0);
            disc(wood.level, foot.above(y), Math.max(y >= high ? 0.4f : 1.1f, r), leaf, Patches.dice(dice, 0, y, 0));
        }
        wood.level.setBlock(foot.above(high + 1), leaf, Block.UPDATE_CLIENTS);
        trunk(wood, foot, high);
        for (int y = 2; y < bare - 1; y++) {
            if (random.nextFloat() < 0.55f) bough(wood, foot.above(y), Direction.from2DDataValue(random.nextInt(4)), random.nextBoolean(), 1 + random.nextInt(2), false, 0, random);
        }
    }

    /**
     * A bare one. Its bole goes some way up and thins into a branch that forks, or is broken off; limbs leave it at different
     * heights, outwards and then up, some long and forked, some mere stubs. One in four has kept some leaves at their ends.
     */
    private static void dead(Wood wood, BlockPos foot, BlockState leaf, int high, long dice, RandomSource random) {
        boolean broken = high < 4 || random.nextFloat() < 0.3f;
        int bole = Math.max(broken ? 1 : 2, Math.round(high * (broken ? 0.55f + 0.4f * random.nextFloat() : 0.45f + 0.25f * random.nextFloat())));
        trunk(wood, foot, bole);
        List<BlockPos> ends = new ArrayList<>();
        int turn = random.nextInt(4);
        if (!broken) ends.add(bough(wood, foot.above(bole - 1), Direction.from2DDataValue(turn + 1 & 3), random.nextBoolean(), Math.round((high - bole) * 1.7f), true, 2, random));
        int limbs = high < 4 ? random.nextInt(2) : broken ? 1 + random.nextInt(3) : 2 + random.nextInt(2) + high / 5, lowest = Math.max(1, Math.round(bole * 0.4f));
        for (int i = 0; i < limbs; i++) {
            int y = Math.min(bole - 1, lowest + (int) ((bole - lowest) * (i + random.nextFloat()) / limbs)), length = random.nextFloat() < 0.3f ? 1 + random.nextInt(2) : 4 + random.nextInt(2 + high / 4);
            // The next one on the other side, more or less.
            turn += random.nextFloat() < 0.65f ? 2 : 1;
            ends.add(bough(wood, foot.above(y), Direction.from2DDataValue(turn & 3), random.nextBoolean(), length, false, 1 + length / 4, random));
        }
        if (leaf != null && random.nextFloat() < 0.25f) for (BlockPos end : ends) if (random.nextFloat() < 0.7f) lump(wood.level, end.above(), 1, 0.8f, leaf, Patches.dice(dice, end.getX(), end.getY(), end.getZ()));
    }

    /**
     * A branch that grows from {@code from}, outwards and up by turns, and forks now and then. Never beside anything of wood
     * but what it comes from: it would grow together with that. {@code up}: it starts upwards, from the top of a bole.
     *
     * @return where it ends
     */
    private static BlockPos bough(Wood wood, BlockPos from, Direction out, boolean left, int length, boolean up, int forks, RandomSource random) {
        Direction aside = left ? out.getCounterClockWise() : out.getClockWise(), last = null;
        List<BlockPos> grown = new ArrayList<>();
        BlockPos at = from;
        for (int i = 0; i < length; i++) {
            // Two steps out from the bole before it rises, or it would lean on it; and out again at its end, or it would stand there like an arm of a cactus.
            boolean rise = up ? i == 0 || last != Direction.UP || random.nextFloat() < 0.4f : i > 1 && i < length - 1 && (last != Direction.UP || random.nextFloat() < 0.25f);
            Direction side = i == 0 || random.nextFloat() < 0.6f ? out : aside;
            BlockPos next = null;
            for (Direction way : new Direction[] {rise ? Direction.UP : side, side, side == out ? aside : out, i > 1 || up ? Direction.UP : side}) {
                if (!clear(wood, at.relative(way), at)) continue;
                next = at.relative(way);
                last = way;
                break;
            }
            if (next == null) break;
            wood.put(next, wood.branch);
            grown.add(at = next);
        }
        for (int i = 1; i < grown.size() - 1 && forks > 0; i++) {
            if (random.nextFloat() >= 0.5f) continue;
            forks--;
            bough(wood, grown.get(i), random.nextBoolean() ? aside.getOpposite() : aside, random.nextBoolean(), 1 + random.nextInt(Math.max(1, length - i)), false, 0, random);
        }
        return at;
    }

    /** Whether a branch may go to {@code at} from {@code from}. */
    private static boolean clear(Wood wood, BlockPos at, BlockPos from) {
        if (Math.max(Math.abs(at.getX() - wood.foot.getX()), Math.abs(at.getZ() - wood.foot.getZ())) > REACH || !free(wood.level, at) || wood.wood(at)) return false;
        for (Direction side : Direction.values()) if (!at.relative(side).equals(from) && wood.wood(at.relative(side))) return false;
        return true;
    }

    /** One that fell long ago. */
    private static void log(Wood wood, BlockPos foot, int length, long dice) {
        Direction way = Direction.from2DDataValue((int) (4 * Patches.roll(dice, 1)));
        for (int k = 0; k < length; k++) {
            BlockPos at = foot.relative(way, k);
            if (!free(wood.level, at) || !wood.level.getBlockState(at.below()).isFaceSturdy(wood.level, at.below(), Direction.UP)) return;
            wood.put(at, axis(wood.trunk, way.getAxis()));
        }
    }

    private static void trunk(Wood wood, BlockPos foot, int high) {
        for (int y = 0; y < high; y++) wood.put(foot.above(y), axis(wood.trunk, Direction.Axis.Y));
    }

    private static BlockState axis(BlockState wood, Direction.Axis along) {
        return wood.hasProperty(BlockStateProperties.AXIS) ? wood.setValue(BlockStateProperties.AXIS, along) : wood;
    }

    private static void lump(WorldGenLevel level, BlockPos middle, int r, float flat, BlockState leaf, long dice) {
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-r - 1, -r, -r - 1), middle.offset(r + 1, r, r + 1))) {
            double dx = at.getX() - middle.getX(), dy = (at.getY() - middle.getY()) / flat, dz = at.getZ() - middle.getZ();
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) <= r + 0.6 - 0.9 * Patches.roll(Patches.dice(dice, at.getX(), at.getY(), at.getZ()), 0)) leaf(level, at, leaf);
        }
    }

    private static void disc(WorldGenLevel level, BlockPos middle, float r, BlockState leaf, long dice) {
        int far = (int) Math.ceil(r);
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-far, 0, -far), middle.offset(far, 0, far))) {
            double dx = at.getX() - middle.getX(), dz = at.getZ() - middle.getZ();
            if (Math.sqrt(dx * dx + dz * dz) <= r + 0.2 - 0.7 * Patches.roll(Patches.dice(dice, at.getX(), 0, at.getZ()), 0)) leaf(level, at, leaf);
        }
    }

    private static void leaf(WorldGenLevel level, BlockPos at, BlockState leaf) {
        if (level.getBlockState(at).isAir()) level.setBlock(at, leaf, Block.UPDATE_CLIENTS);
    }

    private static boolean free(WorldGenLevel level, BlockPos at) {
        BlockState there = level.getBlockState(at);
        return there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty() || there.is(BlockTags.LEAVES);
    }
}
