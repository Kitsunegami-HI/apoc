package dev.apoc.land.look;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The trees of the land, grown block by block: no two alike, and each the same whenever it is made. */
final class Trees {
    private Trees() {}

    /** How far from its foot any of {@code stand} may reach, in blocks. */
    static int reach(Look.Stand stand) {
        return switch (stand.shape()) {
            case BROADLEAF -> stand.highest() > 6 ? 7 : 5;
            case CEDAR -> 4;
            case DEAD -> stand.leaves().isEmpty() ? 2 : 4;
            case STUMP -> 0;
            case LOG -> stand.highest() - 1;
        };
    }

    /** One of {@code stand} with its foot at {@code foot}, if there is room for its trunk. */
    static void grow(WorldGenLevel level, BlockPos foot, Look.Stand stand, long dice) {
        int high = stand.lowest() + (int) ((stand.highest() - stand.lowest() + 1) * Patches.roll(dice, 0));
        if (stand.shape() == Look.Shape.LOG) {
            log(level, foot, stand.trunk(), high, dice);
            return;
        }
        for (int y = 0; y < high; y++) if (!free(level, foot.above(y))) return;
        BlockState leaf = stand.leaves().isEmpty() ? null : stand.leaves().get((int) (stand.leaves().size() * Patches.roll(dice, 1)));
        switch (stand.shape()) {
            case BROADLEAF -> broadleaf(level, foot, stand.trunk(), leaf, high, dice);
            case CEDAR -> cedar(level, foot, stand.trunk(), leaf, high, dice);
            case DEAD -> dead(level, foot, stand.trunk(), leaf, high, dice);
            default -> trunk(level, foot, stand.trunk(), high);
        }
    }

    /** A bole that forks, and a crown of several lumps, wider than it is high. */
    private static void broadleaf(WorldGenLevel level, BlockPos foot, BlockState wood, BlockState leaf, int high, long dice) {
        int r = high > 6 ? 3 : 2;
        BlockPos top = foot.above(high);
        lump(level, top, r, 0.75f, leaf, dice);
        int limbs = 2 + (int) (3 * Patches.roll(dice, 2));
        float turn = 6.28f * Patches.roll(dice, 3);
        for (int i = 0; i < limbs; i++) {
            long own = Patches.dice(dice, i, 3, 0);
            double a = turn + i * 6.28 / limbs + Patches.roll(own, 0) - 0.5, far = r * (0.9 + 0.5 * Patches.roll(own, 1));
            BlockPos end = foot.offset((int) Math.round(Math.cos(a) * far), high - 1 - (int) (2 * Patches.roll(own, 2)), (int) Math.round(Math.sin(a) * far));
            limb(level, foot.above(high - 3), end, wood);
            lump(level, end.above(), r - 1, 0.8f, leaf, own);
        }
        trunk(level, foot, wood, high);
    }

    /** Straight and tall, bare for its lower third, then tier on tier of branches, each narrower. */
    private static void cedar(WorldGenLevel level, BlockPos foot, BlockState wood, BlockState leaf, int high, long dice) {
        int bare = high / 3 + (int) (2 * Patches.roll(dice, 2));
        float widest = Math.min(3.4f, 1.4f + high * 0.13f);
        for (int y = bare; y <= high + 1; y++) {
            float up = (y - bare) / (float) (high + 1 - bare), r = widest * (1 - up) + 0.5f - (y % 2 == 0 ? 0.9f : 0);
            disc(level, foot.above(y), Math.max(y >= high ? 0.4f : 1.1f, r), leaf, Patches.dice(dice, 0, y, 0));
        }
        level.setBlock(foot.above(high + 1), leaf, Block.UPDATE_CLIENTS);
        trunk(level, foot, wood, high);
    }

    /** A bare bole with a few stumps of limbs; one in four has kept some leaves. */
    private static void dead(WorldGenLevel level, BlockPos foot, BlockState wood, BlockState leaf, int high, long dice) {
        int limbs = high < 5 ? 1 : 2 + (int) (3 * Patches.roll(dice, 2));
        for (int i = 0; i < limbs; i++) {
            long own = Patches.dice(dice, i, 4, 0);
            Direction way = Direction.from2DDataValue((int) (4 * Patches.roll(own, 0)));
            int from = high / 2 + (int) ((high - high / 2) * Patches.roll(own, 1)), out = 1 + (int) (2 * Patches.roll(own, 2));
            BlockPos end = foot.above(from).relative(way, out);
            for (int k = 1; k <= out; k++) wood(level, foot.above(from).relative(way, k), wood, way.getAxis());
            if (Patches.roll(own, 3) < 0.6f) wood(level, end.above(), wood, Direction.Axis.Y);
            if (leaf != null && Patches.roll(dice, 3) < 0.25f) lump(level, end.above(2), 1, 0.8f, leaf, own);
        }
        trunk(level, foot, wood, high);
    }

    /** One that fell long ago. */
    private static void log(WorldGenLevel level, BlockPos foot, BlockState wood, int length, long dice) {
        Direction way = Direction.from2DDataValue((int) (4 * Patches.roll(dice, 1)));
        for (int k = 0; k < length; k++) {
            BlockPos at = foot.relative(way, k);
            if (!free(level, at) || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return;
            wood(level, at, wood, way.getAxis());
        }
    }

    private static void trunk(WorldGenLevel level, BlockPos foot, BlockState wood, int high) {
        for (int y = 0; y < high; y++) level.setBlock(foot.above(y), axis(wood, Direction.Axis.Y), Block.UPDATE_CLIENTS);
    }

    /** From the bole to the end of a branch, block by block. */
    private static void limb(WorldGenLevel level, BlockPos from, BlockPos to, BlockState wood) {
        int steps = Math.max(Math.abs(to.getX() - from.getX()), Math.max(Math.abs(to.getY() - from.getY()), Math.abs(to.getZ() - from.getZ())));
        Direction.Axis along = Math.abs(to.getX() - from.getX()) > Math.abs(to.getZ() - from.getZ()) ? Direction.Axis.X : Direction.Axis.Z;
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            wood(level, BlockPos.containing(from.getX() + 0.5 + (to.getX() - from.getX()) * t, from.getY() + 0.5 + (to.getY() - from.getY()) * t, from.getZ() + 0.5 + (to.getZ() - from.getZ()) * t), wood, along);
        }
    }

    private static void wood(WorldGenLevel level, BlockPos at, BlockState wood, Direction.Axis along) {
        if (free(level, at)) level.setBlock(at, axis(wood, along), Block.UPDATE_CLIENTS);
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
        return there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty() || there.is(net.minecraft.tags.BlockTags.LEAVES);
    }
}
