package dev.apoc.instance.check;

import dev.apoc.instance.build.Drawing;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.util.BitSet;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where one gets to on foot in a building: along the four ways, up a jump, down a fall that does not hurt, up and down
 * ladders and through water, every door open, breaking and placing nothing. Not vanilla's path finding, which needs a mob and a level;
 * each place is one block, and one stands in the middle of it.
 */
final class Walk {
    private static final double JUMP = 1.25, FALL = 3, TALL = 1.8, HALF = 0.3, NOWHERE = Double.NaN;

    private final Drawing drawing;
    private final int wide, high, deep;
    private final BitSet reached;
    /** The first place from which one walks off the building's edge or falls out under it, from its lowest corner. */
    private BlockPos out;

    Walk(Drawing drawing, BlockPos from) {
        this.drawing = drawing;
        wide = drawing.wide();
        high = drawing.high() + 3;
        deep = drawing.deep();
        reached = new BitSet(wide * high * deep);
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        footing(from).ifPresent(at -> add(queue, at.getX(), at.getY(), at.getZ()));
        while (!queue.isEmpty()) step(queue, queue.dequeueInt());
    }

    boolean reaches(BlockPos pos) {
        return footing(pos).filter(at -> reached.get(index(at.getX(), at.getY(), at.getZ()))).isPresent();
    }

    Optional<BlockPos> out() {
        return Optional.ofNullable(out);
    }

    /** Where one who is put at {@code pos} stands: there, or on what is just under it. */
    Optional<BlockPos> footing(BlockPos pos) {
        for (int down = 0; down <= 1; down++) if (!Double.isNaN(stand(pos.getX(), pos.getY() - down, pos.getZ()))) return Optional.of(pos.below(down));
        return Optional.empty();
    }

    private int index(int x, int y, int z) {
        return (y * deep + z) * wide + x;
    }

    private void add(IntArrayFIFOQueue queue, int x, int y, int z) {
        int index = index(x, y, z);
        if (reached.get(index)) return;
        reached.set(index);
        queue.enqueue(index);
    }

    private void step(IntArrayFIFOQueue queue, int index) {
        int x = index % wide, z = index / wide % deep, y = index / wide / deep;
        double here = stand(x, y, z);
        for (Direction way : Direction.Plane.HORIZONTAL) {
            int nx = x + way.getStepX(), nz = z + way.getStepZ();
            if (nx < 0 || nx >= wide || nz < 0 || nz >= deep) {
                if (out == null) out = new BlockPos(x, y, z);
                continue;
            }
            for (int ny = y + 2; ny >= y - FALL - 1; ny--) {
                if (ny < 0) {
                    if (out == null && free(nx, nz, 0, here + TALL)) out = new BlockPos(nx, 0, nz);
                    break;
                }
                double there = stand(nx, ny, nz);
                if (Double.isNaN(there) || there > here + JUMP || there < here - FALL) continue;
                // Up: one jumps where one is. Down: one steps over, then falls.
                if (there > here ? !free(x, z, here, there + TALL) : !free(nx, nz, there, here + TALL)) continue;
                add(queue, nx, ny, nz);
                break;
            }
        }
        if (holds(x, y, z)) for (int ny = y - 1; ny <= y + 1; ny += 2) if (ny >= 0 && ny < high && !Double.isNaN(stand(x, ny, z))) add(queue, x, ny, z);
        // Up to a ladder that begins over one's head, down onto one under one's feet.
        for (int ny = y - 1; ny <= y + 1; ny += 2) if (holds(x, ny, z) && !Double.isNaN(stand(x, ny, z))) add(queue, x, ny, z);
    }

    /** How high one stands whose feet are in that block; NaN if one cannot. */
    private double stand(int x, int y, int z) {
        if (y < 0 || y >= high) return NOWHERE;
        double top = y;
        if (!holds(x, y, z)) {
            top = Math.max(top(x, y, z), y > 0 ? top(x, y - 1, z) : 0);
            if (top < y || top >= y + 1 || top == 0 && y == 0) return NOWHERE;
            // Nothing under one's feet: the block below is empty, or lower than the whole of it.
            if (top == y && !(y > 0 && top(x, y - 1, z) == y)) return NOWHERE;
        }
        return free(x, z, top, top + TALL) ? top : NOWHERE;
    }

    /** Whether one keeps oneself up in that block: on a ladder, in water. */
    private boolean holds(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state.is(BlockTags.CLIMBABLE) || !state.getFluidState().isEmpty();
    }

    /** The top of what one would stand on in the middle of that block; below it all if there is nothing. */
    private double top(int x, int y, int z) {
        double top = -1;
        for (AABB box : shape(state(x, y, z), x, y, z).toAabbs()) if (inWay(box)) top = Math.max(top, y + box.maxY);
        return top;
    }

    /** Whether nothing is in the way of someone in the middle of that column between those heights. A door is not. */
    private boolean free(int x, int z, double from, double to) {
        for (int y = (int) Math.floor(from) - 1; y < to; y++) {
            BlockState state = state(x, y, z);
            if (state.hasProperty(BlockStateProperties.OPEN)) state = state.setValue(BlockStateProperties.OPEN, true);
            // One is let through a trap door, and it lets one stand on it.
            if (state.getBlock() instanceof TrapDoorBlock) continue;
            for (AABB box : shape(state, x, y, z).toAabbs()) if (inWay(box) && y + box.minY < to - 1e-6 && y + box.maxY > from + 1e-6) return false;
        }
        return true;
    }

    private static boolean inWay(AABB box) {
        return box.minX < 0.5 + HALF && box.maxX > 0.5 - HALF && box.minZ < 0.5 + HALF && box.maxZ > 0.5 - HALF;
    }

    private VoxelShape shape(BlockState state, int x, int y, int z) {
        return state.isAir() ? net.minecraft.world.phys.shapes.Shapes.empty() : state.getCollisionShape(EmptyBlockGetter.INSTANCE, at(x, y, z), CollisionContext.empty());
    }

    private BlockState state(int x, int y, int z) {
        return drawing.canvas().getBlockState(at(x, y, z));
    }

    private BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y + drawing.foot(), z);
    }
}
