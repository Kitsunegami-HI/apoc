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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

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
    /** How high a standing player's eyes are. */
    private static final double EYES = 1.62;

    private LandingSites() {}

    /** Whether someone can be set down on {@code top}, the topmost block of its column: standing on it, at its column's top. */
    public static boolean standable(BlockGetter level, BlockPos top) {
        if (!firm(level, top)) return false;
        int openInARow = 0;
        for (int dy = 1; dy <= ROOF_DEPTH && top.getY() - dy >= level.getMinBuildHeight(); dy++) {
            openInARow = open(level, top.below(dy)) ? openInARow + 1 : 0;
            if (openInARow >= 2) return false;
        }
        return true;
    }

    /** As {@link #standable}, but a roof will do. */
    public static boolean firm(BlockGetter level, BlockPos top) {
        BlockState floor = level.getBlockState(top);
        return floor.getFluidState().isEmpty() && !floor.is(UNSAFE) && floor.isFaceSturdy(level, top, Direction.UP)
                && open(level, top.above()) && open(level, top.above(2));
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

    /**
     * The place to stand at the camp round {@code column}, within {@code radius} blocks of it along x and along z, among
     * the columns {@code allowed} lets through (only their x and z count). apoc-raid's extraction circle settles on the
     * lowest ground there that is solid and dry, the nearest of it; the place is the {@link #firm} one nearest to that.
     * The chunks there must be loaded.
     */
    public static Optional<BlockPos> camp(LevelReader level, BlockPos column, int radius, Predicate<BlockPos> allowed) {
        List<BlockPos> ground = new ArrayList<>();
        for (int x = column.getX() - radius; x <= column.getX() + radius; x++) {
            for (int z = column.getZ() - radius; z <= column.getZ() + radius; z++) {
                BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                if (!allowed.test(top) || top.getY() < level.getMinBuildHeight()) continue;
                BlockState floor = level.getBlockState(top);
                if (floor.getFluidState().isEmpty() && floor.isFaceSturdy(level, top, Direction.UP)) ground.add(top);
            }
        }
        Optional<BlockPos> centre = ground.stream().min(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingDouble(p -> p.distSqr(column.atY(p.getY()))));
        return centre.flatMap(c -> ground.stream().filter(p -> firm(level, p)).min(Comparator.comparingDouble(p -> p.distSqr(c)))).map(BlockPos::above);
    }

    /**
     * The nearest {@link #firm} place to {@code block}, not on top of it, within {@code radius} blocks of it each way
     * (two up or down), that has it in sight: indoors, so, on the same side of the walls, and not in a gap behind one. Among the places
     * {@code allowed} lets through (only their x and z count); the chunks there must be loaded.
     */
    public static Optional<BlockPos> inSightOf(Level level, BlockPos block, int radius, Predicate<BlockPos> allowed) {
        return BlockPos.betweenClosedStream(block.offset(-radius, -2, -radius), block.offset(radius, 2, radius)).map(BlockPos::immutable)
                .filter(p -> allowed.test(p) && !p.below().equals(block) && firm(level, p.below()) && sees(level, p, block))
                .min(Comparator.comparingDouble(p -> p.distSqr(block)));
    }

    /** Whether someone standing at {@code pos} sees {@code block}. */
    private static boolean sees(Level level, BlockPos pos, BlockPos block) {
        BlockHitResult hit = level.clip(new ClipContext(Vec3.atBottomCenterOf(pos).add(0, EYES, 0), Vec3.atCenterOf(block),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(block);
    }
}
