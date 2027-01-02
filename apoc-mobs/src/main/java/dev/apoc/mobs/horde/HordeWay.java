package dev.apoc.mobs.horde;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** One backwards search for the whole horde. The server lends the next search the same grid. */
public final class HordeWay {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int RADIUS = 48, SIDE = RADIUS * 2 + 1, CENTER = SIDE * SIDE / 2;
    private static final int WIDE = SIDE * 2 + 16;
    private static final HordeWay GRID = new HordeWay();

    private final LevelChunk[] chunks = new LevelChunk[15 * 15];
    private final float[] heights = new float[WIDE * WIDE];
    private final int[] distance = new int[SIDE * SIDE], next = new int[SIDE * SIDE];
    private final IntHeapPriorityQueue open = new IntHeapPriorityQueue();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private int x0, z0, bottom;

    private HordeWay() {}

    /** The first way comes from the horde's side. A later one must join the old one at the head. */
    public static List<Walkers.Point> find(ServerLevel level, BlockPos player, double side, @Nullable Vec3 head) {
        long start = System.nanoTime();
        try {
            return GRID.search(level, player, side, head);
        } finally {
            Arrays.fill(GRID.chunks, null);
            LOG.debug("Horde way at {} took {} us", player, (System.nanoTime() - start) / 1000);
        }
    }

    private List<Walkers.Point> search(ServerLevel level, BlockPos player, double side, @Nullable Vec3 head) {
        x0 = player.getX() - 2 * RADIUS;
        z0 = player.getZ() - 2 * RADIUS;
        bottom = level.getMinBuildHeight();
        for (int z = 0; z < 15; z++) for (int x = 0; x < 15; x++) {
            chunks[z * 15 + x] = level.getChunkSource().getChunkNow(((x0 - 8) >> 4) + x, ((z0 - 8) >> 4) + z);
        }
        Arrays.fill(heights, Float.NaN);
        Arrays.fill(distance, Integer.MAX_VALUE);
        open.clear();
        if (!Float.isFinite(height(x(CENTER), z(CENTER)))) return List.of();
        int join = -1;
        if (head != null) {
            int x = (int) Math.round((head.x - x0 - 0.5) / 2), z = (int) Math.round((head.z - z0 - 0.5) / 2);
            if (x < 0 || x >= SIDE || z < 0 || z >= SIDE) return List.of();
            join = z * SIDE + x;
            if (Math.abs(height(x(join), z(join)) - head.y) > 4) return List.of();
        }
        double cos = Math.cos(side), sin = Math.sin(side), best = Double.NEGATIVE_INFINITY;
        int start = -1;
        distance[CENTER] = 0;
        open.enqueue(CENTER);
        while (!open.isEmpty()) {
            // Hundredths of a block in the high bits, the cell in the low fourteen.
            int entry = open.dequeueInt(), cell = entry & 16383, cost = entry >>> 14;
            if (cost != distance[cell]) continue;
            if (cell == join) {
                start = cell;
                break;
            }
            int x = x(cell), z = z(cell);
            if (head == null && cost > 4000) {
                double dx = x - player.getX(), dz = z - player.getZ();
                double score = (dx * cos + dz * sin) / Math.sqrt(dx * dx + dz * dz)
                        + (cost >= 6400 ? 3 : cost / 6400.0 - 1) - Math.abs(cost - 7800) * 0.000005;
                if (score > best) {
                    best = score;
                    start = cell;
                }
            }
            float y = height(x, z);
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int cx = cell % SIDE + dx, cz = cell / SIDE + dz;
                if (cx < 0 || cx >= SIDE || cz < 0 || cz >= SIDE || dx == 0 && dz == 0) continue;
                int from = cz * SIDE + cx;
                boolean diagonal = dx != 0 && dz != 0;
                int step = diagonal ? 283 : 200;
                if (cost + step >= distance[from] || cost + step > (head == null ? 9000 : 120000)) continue;
                float fy = height(x + 2 * dx, z + 2 * dz);
                if (!pass(fy, y)) continue;
                // A wall or ditch a single block across can lie between two cells.
                float mid = height(x + dx, z + dz);
                if (!pass(fy, mid) || !pass(mid, y)) continue;
                if (diagonal && (!pass(height(x + dx, z), y) || !pass(height(x, z + dz), y)
                        || !pass(fy, height(x + dx, z + 2 * dz)) || !pass(fy, height(x + 2 * dx, z + dz)))) continue;
                int total = cost + (fy == y ? step : (int) Math.round(Math.hypot(step, 100 * (fy - y))));
                if (total >= distance[from] || head == null && total > 9000) continue;
                distance[from] = total;
                next[from] = cell;
                open.enqueue(total << 14 | from);
            }
        }
        if (start < 0 || start == CENTER) return List.of();
        List<Walkers.Point> path = new ArrayList<>();
        int prev = start;
        for (int i = start; ; i = next[i]) {
            int to = i == CENTER ? i : next[i];
            int x = x(i), z = z(i);
            float y = height(x, z);
            long ground = ground(x, z, y, x(to) - x(prev), z(to) - z(prev));
            double px = x + 0.5, pz = z + 0.5;
            if (i != start && i != CENTER) {
                px += (x(prev) + x(to) - 2 * x) * 0.125;
                pz += (z(prev) + z(to) - 2 * z) * 0.125;
            }
            path.add(new Walkers.Point(px, y, pz, ground));
            if (i == CENTER) return path;
            // The search checked this column too. Keep steps and dips lost by linear interpolation.
            int dx = (x(to) - x) / 2, dz = (z(to) - z) / 2;
            float mid = height(x + dx, z + dz);
            long middle = ground(x + dx, z + dz, mid, dx, dz);
            if (mid != y || mid != height(x(to), z(to)) || middle != ground
                    || middle != ground(x(to), z(to), height(x(to), z(to)), dx, dz)) {
                path.add(new Walkers.Point(x + dx + 0.5, mid, z + dz + 0.5, middle));
            }
            prev = i;
        }
    }

    /** Each side ends independently at the first wall, drop, water or unloaded column. */
    private long ground(int x, int z, float y, int dx, int dz) {
        double len = Math.hypot(dx, dz);
        long ground = 0;
        for (int side = -1; side <= 1; side += 2) {
            float previous = y;
            for (int w = 1; w <= 7; w++) {
                int sx = (int) Math.round(-side * dz * w / len), sz = (int) Math.round(side * dx * w / len);
                float h = height(x + sx, z + sz);
                if (Math.abs(h - previous) > 1) break;
                ground = Walkers.Point.step(ground, side * w, h - y);
                previous = h;
            }
        }
        return ground;
    }

    private int x(int cell) {
        return x0 + 2 * (cell % SIDE);
    }

    private int z(int cell) {
        return z0 + 2 * (cell / SIDE);
    }

    private static boolean pass(float from, float to) {
        return to - from <= 1.5 && from - to <= 4;
    }

    /** Only the chunks found at the outset. Even a shape query must not ask the level for a neighbour. */
    private float height(int x, int z) {
        int key = (z - z0 + 8) * WIDE + x - x0 + 8;
        if (!Float.isNaN(heights[key])) return heights[key];
        int cx = (x >> 4) - ((x0 - 8) >> 4), cz = (z >> 4) - ((z0 - 8) >> 4);
        LevelChunk chunk = chunks[cz * 15 + cx];
        if (chunk != null) {
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y >= bottom) {
                var state = chunk.getBlockState(at.set(x, y, z));
                // Not through water; but through what only covers the ground, as the shallows of the last tram's dream do, they wade.
                if (state.getFluidState().isEmpty() || state.getFluidState().getHeight(chunk, at) <= 0) {
                    if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, at)) return heights[key] = y + 1;
                    var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, at);
                    if (!shape.isEmpty()) return heights[key] = y + (float) shape.max(Direction.Axis.Y);
                }
            }
        }
        return heights[key] = Float.NEGATIVE_INFINITY;
    }
}
