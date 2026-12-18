package dev.apoc.companion.brain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a charge on a door or wall would hurt one of the squad (design doc: 实际做法：突入, 炸门): apoc-gear's charges hurt who
 * is within their reach and in sight of the blast, so a spot is safe further off than the reach, or with no line from the
 * blast to any part of a body standing there, the blocks the charge blows counted as gone already.
 *
 * @param from  where the blast is seen from: a C2's charge and, once the door is gone, the doorway it blasts through; a
 *              C4's charge
 * @param reach how far it hurts (blocks)
 * @param gone  the blocks it blows away
 */
public record Blast(List<Vec3> from, double reach, Set<BlockPos> gone) {
    /** How far past the reach a spot is safe whatever is in the way (blocks): a margin. */
    static final double MARGIN = 0.75;
    /** The points of a body at a spot that the blast must not see: three heights, the middle and the four sides. */
    private static final double[] HEIGHTS = {0.2, 0.9, 1.6};
    private static final double SIDE = 0.3, STEP = 0.1;

    /** Whether one standing with feet in {@code cell} would be clear of it. */
    public boolean safe(BlockGetter level, BlockPos cell) {
        Vec3 feet = Vec3.atBottomCenterOf(cell);
        for (Vec3 at : from) {
            for (double h : HEIGHTS) {
                for (double[] off : new double[][] {{0, 0}, {SIDE, 0}, {-SIDE, 0}, {0, SIDE}, {0, -SIDE}}) {
                    Vec3 p = feet.add(off[0], h, off[1]);
                    if (p.distanceTo(at) <= reach + MARGIN && sees(level, at, p, gone)) return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether nothing solid stands between {@code a} and {@code b} (the blocks in {@code gone} taken as gone): stepping
     * along the line, a point inside a block's collision boxes blocks it.
     */
    public static boolean sees(BlockGetter level, Vec3 a, Vec3 b, Collection<BlockPos> gone) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-6) return true;
        BlockPos start = BlockPos.containing(a);
        for (double t = STEP; t < len; t += STEP) {
            Vec3 p = a.add(d.scale(t / len));
            BlockPos pos = BlockPos.containing(p);
            if (pos.equals(start) || gone.contains(pos)) continue;
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            Vec3 local = p.subtract(pos.getX(), pos.getY(), pos.getZ());
            for (AABB box : shape.toAabbs()) if (box.inflate(1e-4).contains(local)) return false;
        }
        return true;
    }

    /**
     * Up to {@code n} spots safe from it on the squad's side of {@code door} (the {@code out} side), one to a cell: first
     * along the wall either side of the door (the nearest first, on each side by turns), then anywhere about within
     * {@code most} blocks, the nearest the door first. Never in front of the door. For the stack to back off to.
     */
    public List<BlockPos> places(BlockGetter level, Mob mob, BlockPos door, Direction out, int n, int most) {
        Direction along = out.getClockWise();
        List<BlockPos> wall = new ArrayList<>();
        for (int k = 1; k <= most; k++) {
            for (int side : new int[] {1, -1}) {
                BlockPos c = door.relative(out).relative(along, side * k);
                if (Terrain.standable(mob, c) && !Terrain.beforeDoorway(level, c) && safe(level, c)) wall.add(c.immutable());
            }
        }
        List<BlockPos> about = new ArrayList<>();
        for (int o = 2; o <= most; o++) {
            for (int a = -most; a <= most; a++) {
                if (Math.abs(a) < 1) continue; // not on the door's line
                BlockPos c = door.relative(out, o).relative(along, a);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos at = c.above(dy);
                    if (Terrain.standable(mob, at) && !Terrain.beforeDoorway(level, at) && safe(level, at)) {
                        about.add(at.immutable());
                        break;
                    }
                }
            }
        }
        Vec3 middle = Vec3.atBottomCenterOf(door.relative(out));
        about.sort(Comparator.comparingDouble(c -> Vec3.atBottomCenterOf(c).distanceToSqr(middle)));
        List<BlockPos> out2 = new ArrayList<>();
        for (List<BlockPos> list : List.of(wall, about)) {
            for (BlockPos c : list) {
                if (out2.size() >= n) return out2;
                boolean apart = true;
                for (BlockPos o : out2) if (o.getX() == c.getX() && o.getZ() == c.getZ()) apart = false;
                if (apart) out2.add(c);
            }
        }
        return out2;
    }
}
