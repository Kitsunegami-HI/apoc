package dev.apoc.map;

/**
 * One surveyed chunk at the finest level of detail: {@link #PER_SIDE} by {@link #PER_SIDE} samples, row by row from the
 * chunk's north-west corner. What a sample holds: {@link TerrainTile}.
 */
public record ChunkSample(int chunkX, int chunkZ, short[] heights, byte[] colours, byte[] depths) {
    /** Samples along one side of a chunk. */
    public static final int PER_SIDE = 16 / TerrainTile.FINEST_STEP;

    public ChunkSample {
        int n = PER_SIDE * PER_SIDE;
        if (heights.length != n || colours.length != n || depths.length != n) {
            throw new IllegalArgumentException("a chunk sample has " + n + " samples");
        }
    }
}
