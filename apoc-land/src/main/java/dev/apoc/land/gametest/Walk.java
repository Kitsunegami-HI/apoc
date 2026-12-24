package dev.apoc.land.gametest;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Where somebody two blocks high gets to on foot, by what the finished world is of: up a block at most, down three. */
final class Walk {
    private static final double UP = 1.05, DOWN = 3.05, WIDE = 0.6, HIGH = 1.95;

    private record Step(int x, double y, int z) {}

    private Walk() {}

    /** The cells its feet are in, from {@code start} on, without leaving {@code in} across. */
    static Set<BlockPos> from(ServerLevel level, BlockPos start, BoundingBox in) {
        Set<BlockPos> been = new HashSet<>();
        Deque<Step> open = new ArrayDeque<>();
        // It may begin on a stone or under a branch: from thereabouts.
        for (BlockPos near : BlockPos.betweenClosed(start.offset(-3, 0, -3), start.offset(3, 0, 3))) step(level, near.getX(), start.getY(), near.getZ(), open, been);
        while (!open.isEmpty()) {
            Step at = open.poll();
            for (int[] by : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = at.x + by[0], z = at.z + by[1];
                if (x >= in.minX() && x <= in.maxX() && z >= in.minZ() && z <= in.maxZ()) step(level, x, at.y, z, open, been);
            }
        }
        return been;
    }

    /** Where a player gets to who climbs too: {@code been}, and what is reached from the top of every ladder in {@code in} whose foot is there. */
    static Set<BlockPos> climbing(ServerLevel level, Set<BlockPos> been, BoundingBox in) {
        Set<BlockPos> all = new HashSet<>(been);
        for (BlockPos p : BlockPos.betweenClosed(in.minX(), in.minY(), in.minZ(), in.maxX(), in.maxY(), in.maxZ())) {
            if (!level.getBlockState(p).is(BlockTags.CLIMBABLE) || level.getBlockState(p.below()).is(BlockTags.CLIMBABLE)) continue;
            BlockPos foot = p.immutable(), top = foot;
            if (been.stream().noneMatch(w -> w.distManhattan(foot) <= 2 && Math.abs(w.getY() - foot.getY()) <= 1)) continue;
            while (level.getBlockState(top.above()).is(BlockTags.CLIMBABLE)) top = top.above();
            all.addAll(from(level, top.above(), in));
        }
        return all;
    }

    /** Each height one can stand at in the next column. */
    private static void step(ServerLevel level, int x, double from, int z, Deque<Step> open, Set<BlockPos> been) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(from + UP); y >= from - DOWN - 1; y--) {
            VoxelShape shape = level.getBlockState(p.set(x, y, z)).getCollisionShape(level, p);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top - from > UP || from - top > DOWN || !level.noCollision(new AABB(x + 0.5 - WIDE / 2, top + 0.01, z + 0.5 - WIDE / 2, x + 0.5 + WIDE / 2, top + HIGH, z + 0.5 + WIDE / 2))) continue;
            BlockPos feet = BlockPos.containing(x, top + 0.01, z);
            if (been.add(feet)) open.add(new Step(x, top, z));
        }
    }
}
