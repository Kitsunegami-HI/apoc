package dev.apoc.instance.check;

import dev.apoc.instance.build.Drawing;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where one gets to in a building with a pickaxe and explosives: everywhere that is not walled off by whole blocks nothing
 * breaks. What it finds on the sides and at the bottom are holes: behind them there is nothing to stand on. So is what it
 * finds at the top, where there is no sky.
 */
final class Dig {
    /** The hole nearest to where it began, by side. */
    final Map<Direction, BlockPos> holes = new EnumMap<>(Direction.class);

    Dig(Drawing drawing, BlockPos from, boolean sky) {
        int wide = drawing.wide(), high = drawing.high(), deep = drawing.deep();
        BitSet reached = new BitSet(wide * high * deep);
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        int start = (from.getY() * deep + from.getZ()) * wide + from.getX();
        reached.set(start);
        queue.enqueue(start);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            int index = queue.dequeueInt(), x = index % wide, z = index / wide % deep, y = index / wide / deep;
            for (Direction way : Direction.values()) {
                int nx = x + way.getStepX(), ny = y + way.getStepY(), nz = z + way.getStepZ();
                if (nx < 0 || nx >= wide || ny < 0 || ny >= high || nz < 0 || nz >= deep) {
                    if (way != Direction.UP || !sky) holes.putIfAbsent(way, new BlockPos(x, y, z));
                    continue;
                }
                int next = (ny * deep + nz) * wide + nx;
                if (reached.get(next)) continue;
                at.set(nx, ny + drawing.foot(), nz);
                BlockState state = drawing.canvas().getBlockState(at);
                if (!state.isAir() && state.getDestroySpeed(drawing.canvas(), at) < 0 && state.isCollisionShapeFullBlock(drawing.canvas(), at)) continue;
                reached.set(next);
                queue.enqueue(next);
            }
        }
    }
}
