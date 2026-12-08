package dev.apoc.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * Turns one chunk's columns into its {@link ChunkSample}. Reads only blocks; touches no level state, so it runs on any
 * thread as long as the {@link BlockGetter} it is given may be read there.
 */
final class ChunkSampler {
    private ChunkSampler() {}

    static ChunkSample sample(ChunkColumns columns, BlockGetter getter) {
        int per = ChunkSample.PER_SIDE, step = TerrainTile.FINEST_STEP;
        short[] heights = new short[per * per];
        byte[] colours = new byte[per * per];
        byte[] depths = new byte[per * per];
        int[] votes = new int[64];
        Column column = new Column();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = columns.chunkX() * 16, minZ = columns.chunkZ() * 16;
        for (int sz = 0; sz < per; sz++) {
            for (int sx = 0; sx < per; sx++) {
                java.util.Arrays.fill(votes, 0);
                int heightSum = 0, depthSum = 0;
                for (int dz = 0; dz < step; dz++) {
                    for (int dx = 0; dx < step; dx++) {
                        int lx = sx * step + dx, lz = sz * step + dz;
                        read(columns, getter, lx, lz, minX + lx, minZ + lz, cursor, column);
                        heightSum += column.top;
                        depthSum += column.depth;
                        votes[column.colour]++;
                    }
                }
                int n = step * step, i = sz * per + sx;
                heights[i] = (short) Math.round(heightSum / (float) n);
                depths[i] = (byte) Math.min(255, Math.round(depthSum / (float) n));
                colours[i] = (byte) mostVoted(votes);
            }
        }
        return new ChunkSample(columns.chunkX(), columns.chunkZ(), heights, colours, depths);
    }

    private static final class Column {
        int top, colour, depth;
    }

    /**
     * Vanilla's map rule ({@code MapItem#update}): from the top of the {@code WORLD_SURFACE} heightmap go down past
     * blocks whose map colour is {@code NONE}; under a fluid, count its depth, and a block the fluid sits in (such as a
     * waterlogged fence) shows the fluid's colour unless its top face is solid.
     */
    private static void read(ChunkColumns columns, BlockGetter getter, int lx, int lz, int x, int z,
                             BlockPos.MutableBlockPos cursor, Column out) {
        int minY = columns.minY();
        int y = columns.surface(lx, lz) - 1;
        BlockState state = null;
        MapColor colour = MapColor.NONE;
        for (; y >= minY; y--) {
            state = columns.state(lx, y, lz);
            colour = state.getMapColor(getter, cursor.set(x, y, z));
            if (colour != MapColor.NONE) break;
        }
        if (y < minY || state == null) {
            out.top = minY;
            out.colour = MapColor.NONE.id;
            out.depth = 0;
            return;
        }
        int depth = 0;
        if (!state.getFluidState().isEmpty()) {
            depth = 1;
            for (int below = y - 1; below >= minY && depth < 255 && !columns.state(lx, below, lz).getFluidState().isEmpty(); below--) {
                depth++;
            }
            cursor.set(x, y, z);
            if (!state.isFaceSturdy(getter, cursor, Direction.UP)) {
                colour = state.getFluidState().createLegacyBlock().getMapColor(getter, cursor);
            }
        }
        out.top = y + 1;
        out.colour = colour.id;
        out.depth = depth;
    }

    /** The colour most columns showed; a tie goes to the lower id. */
    private static int mostVoted(int[] votes) {
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        return best;
    }
}
