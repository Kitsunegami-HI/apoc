package dev.apoc.ark.ferry;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * A ferry that stands on its pad, as mobs find their way about it. Vanilla's pathfinding knows blocks only, and there
 * are none ({@link FerryHull}): here its floor, steps, walls and roof are as good as blocks, the ones it takes up about
 * the middle of its pad. In by the stern and by the side doors, along between the benches to the pilots' doorway; shut,
 * nowhere. What it leaves open is as the level has it.
 *
 * @param pad  the block over the middle of the pad's floor
 * @param shut whether its doors are
 */
public record FerryWays(BlockPos pad, Direction facing, boolean shut) {
    /** What finds its way with these in mind: vanilla's {@code PathfindingContext}, by a mixin. */
    public interface Aware {
        List<FerryWays> apoc_ark$ferries();
    }

    /** Over the pad, in blocks: the floor's block, those one stands in on it, and the roof's. */
    private static final int FLOOR = 0, HEAD = 2, ROOF = 3;
    /** How high the roof is in its block. */
    private static final double ROOF_TOP = 6 / 16.0;

    /** The ferries that stand in {@code level}: none, mostly. */
    public static List<FerryWays> in(Level level) {
        return Ferries.ways(level);
    }

    /** What {@code ferries} make of the block there; null if it is as the level has it. */
    public static @Nullable PathType type(List<FerryWays> ferries, int x, int y, int z) {
        for (int i = 0; i < ferries.size(); i++) {
            FerryWays ferry = ferries.get(i);
            int up = y - ferry.pad.getY();
            if (up < FLOOR || up > ROOF) continue;
            if (ferry.blocked(ferry.left(x, z), up, ferry.stern(x, z))) return PathType.BLOCKED;
        }
        return null;
    }

    /** How high one stands whose feet are in the block {@code feet}, on any of {@code ferries}; NaN if that is on none. */
    public static double floor(List<FerryWays> ferries, BlockPos feet) {
        for (int i = 0; i < ferries.size(); i++) {
            FerryWays ferry = ferries.get(i);
            int up = feet.getY() - 1 - ferry.pad.getY(), left = ferry.left(feet.getX(), feet.getZ()), stern = ferry.stern(feet.getX(), feet.getZ());
            if (up == FLOOR && top(left, stern) > 0) return ferry.pad.getY() + top(left, stern);
            if (up == ROOF && roofed(left, stern)) return feet.getY() - 1 + ROOF_TOP;
        }
        return Double.NaN;
    }

    /** The block one stands in in the column of {@code pos} in one of {@code ferries}, if {@code pos} is in there. */
    public static @Nullable BlockPos standing(List<FerryWays> ferries, BlockPos pos) {
        for (FerryWays ferry : ferries) {
            int up = pos.getY() - ferry.pad.getY();
            if (up >= FLOOR && up <= HEAD && top(ferry.left(pos.getX(), pos.getZ()), ferry.stern(pos.getX(), pos.getZ())) > 0) return pos.atY(ferry.pad.getY() + 1);
        }
        return null;
    }

    private int left(int x, int z) {
        return along(facing.getCounterClockWise(), x, z);
    }

    private int stern(int x, int z) {
        return along(facing.getOpposite(), x, z);
    }

    private int along(Direction way, int x, int z) {
        Vec3i step = way.getNormal();
        return (x - pad.getX()) * step.getX() + (z - pad.getZ()) * step.getZ();
    }

    private boolean blocked(int left, int up, int stern) {
        if (up == FLOOR) return top(left, stern) > 0;
        if (up == ROOF) return roofed(left, stern);
        boolean inside = Math.abs(left) <= 1 && stern >= -3 && stern <= 2;
        // Beside the steps of the ramp are the tail's walls.
        return inside && (shut || !walked(left, stern)) || Math.abs(left) == 1 && stern == 3;
    }

    /** How high what one walks on is there, in blocks over the pad; 0 for none. The floor reaches as far as the first step of the ramp. */
    private static double top(int left, int stern) {
        int side = Math.abs(left);
        if (side <= 1 && stern >= -3 && stern <= 1 || side == 0 && stern == 2) return 1;
        if (side == 0 && stern == 3 || side == 2 && (stern == -1 || stern == -2)) return 0.5;
        // Under the tail's walls, too low to walk.
        return side == 1 && (stern == 2 || stern == 3) ? 1 : 0;
    }

    /** Whether one can stand there in the cabin: between the benches, from the ramp to the pilots' doorway, and at the side doors. */
    private static boolean walked(int left, int stern) {
        return left == 0 ? stern >= -2 : stern == -1;
    }

    private static boolean roofed(int left, int stern) {
        return Math.abs(left) <= 1 && stern >= -3 && stern <= 2;
    }
}
