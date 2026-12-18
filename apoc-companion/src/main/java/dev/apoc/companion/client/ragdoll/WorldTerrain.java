package dev.apoc.companion.client.ragdoll;

import dev.apoc.companion.ragdoll.Box;
import dev.apoc.companion.ragdoll.Terrain;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The ground as the blocks' collision shapes, in the solver's frame (the world's axes, 32 units a block, from
 * {@code origin}). Boxes that share a face whole are merged, so a floor of blocks is one box, as in the lead's scenes: a
 * capsule lying across a seam is not pushed sideways by the inside faces.
 */
public final class WorldTerrain implements Terrain {
    /** How far out it reads (blocks): her limbs are never further from her pelvis than this. */
    private static final int REACH = 4;
    private final BlockGetter level;
    private final BlockPos origin;

    public WorldTerrain(BlockGetter level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    @Override
    public List<Box> around(double[] min, double[] max) {
        int[] lo = new int[3], hi = new int[3];
        int[] o = {origin.getX(), origin.getY(), origin.getZ()};
        for (int k = 0; k < 3; k++) {
            lo[k] = (int) Math.floor(o[k] + min[k] / 32) - 1;
            hi[k] = (int) Math.floor(o[k] + max[k] / 32) + 1;
            int middle = (lo[k] + hi[k]) / 2;
            lo[k] = Math.max(lo[k], middle - REACH);
            hi[k] = Math.min(hi[k], middle + REACH);
        }
        List<double[]> raw = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = lo[0]; x <= hi[0]; x++) for (int y = lo[1]; y <= hi[1]; y++) for (int z = lo[2]; z <= hi[2]; z++) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            VoxelShape shape = state.getCollisionShape(level, pos, CollisionContext.empty());
            if (shape.isEmpty()) continue;
            for (AABB b : shape.toAabbs()) {
                raw.add(new double[] {32 * (x - o[0] + b.minX), 32 * (y - o[1] + b.minY), 32 * (z - o[2] + b.minZ),
                        32 * (x - o[0] + b.maxX), 32 * (y - o[1] + b.maxY), 32 * (z - o[2] + b.maxZ)});
            }
        }
        List<Box> out = new ArrayList<>();
        for (double[] b : merge(raw)) out.add(new Box(b[0], b[1], b[2], b[3], b[4], b[5]));
        return out;
    }

    /** Boxes ({min x, y, z, max x, y, z}) joined where two share a whole face: along x, then z, then y. */
    public static List<double[]> merge(List<double[]> boxes) {
        List<double[]> list = new ArrayList<>(boxes);
        for (int axis : new int[] {0, 2, 1}) {
            int o1 = axis == 0 ? 1 : 0, o2 = axis == 2 ? 1 : 2;
            list.sort(Comparator.<double[]>comparingDouble(b -> b[o1]).thenComparingDouble(b -> b[o1 + 3]).thenComparingDouble(b -> b[o2])
                    .thenComparingDouble(b -> b[o2 + 3]).thenComparingDouble(b -> b[axis]));
            List<double[]> merged = new ArrayList<>();
            double[] run = null;
            for (double[] b : list) {
                if (run != null && run[o1] == b[o1] && run[o1 + 3] == b[o1 + 3] && run[o2] == b[o2] && run[o2 + 3] == b[o2 + 3] && run[axis + 3] == b[axis]) {
                    run[axis + 3] = b[axis + 3];
                    continue;
                }
                run = b.clone();
                merged.add(run);
            }
            list = merged;
        }
        return list;
    }
}
