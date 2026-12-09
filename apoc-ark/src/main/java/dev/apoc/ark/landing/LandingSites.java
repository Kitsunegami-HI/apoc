package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where a pod may set someone down: on top of a column, on solid ground, not in or on a liquid, not on a roof. A roof
 * is told by what is under it: two open blocks in a row below the top (a room, a street under a bridge, a cave under an
 * overhang). Leaves do not count as the top (trees are stood under, not on). In a Lost Cities city this leaves the
 * streets and open ground.
 */
public final class LandingSites {
    /**
     * Blocks nobody is set down on or in, {@code #apoc_ark:unsafe_landing}: magma and bedrock (the nether's roof, the
     * world's floor) to stand on; powder snow, cobwebs, berry bushes and fire to stand in.
     */
    public static final TagKey<Block> UNSAFE = TagKey.create(Registries.BLOCK, ApocArk.id("unsafe_landing"));
    /** How far below the top to look for the inside of a building. */
    static final int ROOF_DEPTH = 16;

    private LandingSites() {}

    /** Whether someone can be set down on {@code top}, the topmost block of its column: standing on it, at its column's top. */
    public static boolean standable(BlockGetter level, BlockPos top) {
        BlockState floor = level.getBlockState(top);
        if (!floor.getFluidState().isEmpty() || floor.is(UNSAFE) || !floor.isFaceSturdy(level, top, Direction.UP)) return false;
        for (int dy = 1; dy <= 2; dy++) {
            if (!open(level, top.above(dy))) return false;
        }
        int openInARow = 0;
        for (int dy = 1; dy <= ROOF_DEPTH && top.getY() - dy >= level.getMinBuildHeight(); dy++) {
            openInARow = open(level, top.below(dy)) ? openInARow + 1 : 0;
            if (openInARow >= 2) return false;
        }
        return true;
    }

    /**
     * Room to stand: air, or something one walks through and that would make way for a block (grass, a snow layer),
     * not a liquid and not a hazard. Powder snow, cobwebs, berry bushes and fire have nothing to bump into either, but
     * trap or hurt whoever is set down in them.
     */
    private static boolean open(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return true;
        return state.canBeReplaced() && state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty() && !state.is(UNSAFE);
    }

    /**
     * The place to stand nearest {@code pick} (only its x and z count): the block above the standable top of the
     * column closest to it within {@code radius} blocks, among those {@code allowed} lets through. The chunks there
     * must be loaded.
     */
    public static Optional<BlockPos> nearest(LevelReader level, BlockPos pick, int radius, Predicate<BlockPos> allowed) {
        List<BlockPos> columns = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radius * radius) columns.add(new BlockPos(pick.getX() + dx, 0, pick.getZ() + dz));
            }
        }
        columns.sort(Comparator.comparingInt(c -> (c.getX() - pick.getX()) * (c.getX() - pick.getX()) + (c.getZ() - pick.getZ()) * (c.getZ() - pick.getZ())));
        for (BlockPos column : columns) {
            if (!allowed.test(column)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()) - 1;
            if (top < level.getMinBuildHeight()) continue;
            BlockPos pos = column.atY(top);
            if (standable(level, pos)) return Optional.of(pos.above());
        }
        return Optional.empty();
    }

    /** A place to stand somewhere in {@code chunk}, trying its columns in random order: the block above a standable top. */
    public static Optional<BlockPos> find(LevelChunk chunk, RandomSource random) {
        return find(chunk, random, p -> true);
    }

    /** The same, among the columns {@code allowed} lets through (only their x and z count). */
    public static Optional<BlockPos> find(LevelChunk chunk, RandomSource random, Predicate<BlockPos> allowed) {
        int[] order = new int[256];
        for (int i = 0; i < order.length; i++) order[i] = i;
        for (int i = order.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        BlockGetter level = chunk.getLevel();
        for (int i : order) {
            int lx = i & 15, lz = i >> 4;
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz);
            if (top < chunk.getMinBuildHeight()) continue;
            BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + lx, top, chunk.getPos().getMinBlockZ() + lz);
            if (!allowed.test(pos)) continue;
            if (standable(level, pos)) return Optional.of(pos.above());
        }
        return Optional.empty();
    }
}
