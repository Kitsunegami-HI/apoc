package dev.apoc.ark.moving;

import dev.apoc.ark.camp.CampGround;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The trees where a structure that changes place is to stand. Public for GameTests. */
public final class Trees {
    /** How far from where it stands a tree reaches, and how many blocks of trunk are followed: what is joined on past those is left. */
    private static final int REACH = 12, MOST = 400;

    private Trees() {}

    /**
     * Cuts down each tree with a trunk in the columns of {@code area}, whole: what of its trunk, branches and leaves is
     * outside them too, and what grew or lay on those, or they would hang in the air. {@code put} is to put it there at
     * once. Leaves someone put there stay, and so does a trunk with none of its
     * own outside the area: that is something built.
     */
    public static void fell(ServerLevel level, BoundingBox area, CampGround.Put put) {
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int x = area.minX(); x <= area.maxX(); x++) {
            for (int z = area.minZ(); z <= area.maxZ(); z++) {
                int ground = CampGround.ground(level, x, z).y();
                for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > ground; y--) {
                    BlockPos at = new BlockPos(x, y, z);
                    if (level.getBlockState(at).is(BlockTags.LOGS) && seen.add(at.asLong())) fell(level, area, at, seen, put);
                }
            }
        }
    }

    private static void fell(ServerLevel level, BoundingBox area, BlockPos first, LongOpenHashSet seen, CampGround.Put put) {
        List<BlockPos> wood = new ArrayList<>(List.of(first));
        for (int i = 0; i < wood.size() && wood.size() < MOST; i++) {
            BlockPos at = wood.get(i);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (near(area, p) && level.getBlockState(p).is(BlockTags.LOGS) && seen.add(p.asLong())) wood.add(p.immutable());
            }
        }
        // Its leaves: each a step further from the trunk than the one it hangs on.
        List<BlockPos> leaves = new ArrayList<>();
        LongOpenHashSet hung = new LongOpenHashSet();
        Deque<BlockPos> next = new ArrayDeque<>(wood);
        while (!next.isEmpty()) {
            BlockPos at = next.removeFirst();
            int far = distance(level.getBlockState(at));
            for (Direction side : Direction.values()) {
                BlockPos p = at.relative(side);
                BlockState leaf = level.getBlockState(p);
                if (!near(area, p) || !leaf.hasProperty(LeavesBlock.DISTANCE) || leaf.getValue(LeavesBlock.PERSISTENT) || distance(leaf) != far + 1 || !hung.add(p.asLong())) continue;
                leaves.add(p);
                next.add(p);
            }
        }
        Deque<BlockPos> bared = new ArrayDeque<>();
        for (BlockPos p : wood) if (!leaves.isEmpty() || inColumns(area, p)) bared.add(p);
        bared.addAll(leaves);
        for (BlockPos p : bared) put.set(level, p, Blocks.AIR.defaultBlockState());
        // What was held by it alone: vines, to their ends, cocoa, snow. Nothing tells them so but this.
        while (!bared.isEmpty()) {
            BlockPos at = bared.removeFirst();
            for (Direction side : Direction.values()) {
                BlockPos p = at.relative(side);
                BlockState there = level.getBlockState(p), left = held(level, p, there);
                if (left == there) continue;
                put.set(level, p, left);
                bared.add(p);
            }
        }
    }

    /** What is left of {@code there} with nothing to hold it but what is about it now. */
    private static BlockState held(ServerLevel level, BlockPos p, BlockState there) {
        if (there.isAir() || there.hasBlockEntity()) return there;
        if (!there.canSurvive(level, p)) return Blocks.AIR.defaultBlockState();
        return there.getBlock() instanceof VineBlock ? Block.updateFromNeighbourShapes(there, level, p) : there;
    }

    /** How far a leaf is from its trunk, as it is saved in it; 0 for a trunk. */
    private static int distance(BlockState state) {
        return state.hasProperty(LeavesBlock.DISTANCE) ? state.getValue(LeavesBlock.DISTANCE) : 0;
    }

    private static boolean inColumns(BoundingBox area, BlockPos p) {
        return p.getX() >= area.minX() && p.getX() <= area.maxX() && p.getZ() >= area.minZ() && p.getZ() <= area.maxZ();
    }

    private static boolean near(BoundingBox area, BlockPos p) {
        return p.getX() >= area.minX() - REACH && p.getX() <= area.maxX() + REACH && p.getZ() >= area.minZ() - REACH && p.getZ() <= area.maxZ() + REACH;
    }
}
