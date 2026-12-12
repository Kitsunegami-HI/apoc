package dev.apoc.map;

import java.util.Arrays;

/**
 * One shard of the terrain summary at one level of detail, as the client caches and draws it. Immutable.
 *
 * <p>A sample stands for a square of {@link #step()} by {@link #step()} block columns and holds:
 * <ul>
 *     <li>the surface height: one above the first block from the top that shows on a vanilla map (the same rule as
 *     {@code MapItem}: start at the {@code WORLD_SURFACE} heightmap and go down past blocks whose map colour is
 *     {@code NONE}, such as glass and air), averaged over the columns;</li>
 *     <li>the map colour ({@code MapColor} id, 0–63) that most of the columns show;</li>
 *     <li>the depth of water (or another fluid) under that surface, in blocks, averaged and capped at 255.</li>
 * </ul>
 * A sample in a chunk that has not been surveyed is unknown ({@link #known}). Level of detail 0 has a sample every
 * {@value #FINEST_STEP} blocks (256 by 256 per shard); each further level doubles the step and halves the side, up to
 * {@value #LEVELS}{@code - 1} (128 blocks a sample, 4 by 4).
 *
 * <p>The same form carries the estimated terrain ({@code TerrainEstimate}): there every sample is "known", and no chunk
 * is surveyed. Which of the two a tile is, is told by where it came from, not by the tile.
 */
public final class TerrainTile {
    /**
     * Blocks between samples at level of detail 0: two, so that from the ark's deck, some 340 blocks up, a sample is a
     * few pixels across and reads as a block.
     */
    public static final int FINEST_STEP = 2;
    /** Samples along one side of a shard at level of detail 0. */
    public static final int FINEST_SIDE = ShardPos.SIZE_BLOCKS / FINEST_STEP;
    /** The levels of detail: 0 (2 blocks a sample) to 6 (128 blocks). */
    public static final int LEVELS = 7;
    /** The height of a sample nobody has surveyed. */
    public static final short UNKNOWN = Short.MIN_VALUE;
    /** Longs in the bitset of surveyed chunks (32 × 32 bits). */
    static final int SURVEY_LONGS = ShardPos.SIZE_CHUNKS * ShardPos.SIZE_CHUNKS / 64;

    private final ShardPos pos;
    private final int lod;
    private final long version;
    private final short[] heights;
    private final byte[] colours;
    private final byte[] depths;
    private final long[] surveyed;

    /** Takes the arrays as they are (callers hand over fresh copies). */
    TerrainTile(ShardPos pos, int lod, long version, short[] heights, byte[] colours, byte[] depths, long[] surveyed) {
        int n = side(lod) * side(lod);
        if (heights.length != n || colours.length != n || depths.length != n || surveyed.length != SURVEY_LONGS) {
            throw new IllegalArgumentException("tile arrays do not fit level of detail " + lod);
        }
        this.pos = pos;
        this.lod = lod;
        this.version = version;
        this.heights = heights;
        this.colours = colours;
        this.depths = depths;
        this.surveyed = surveyed;
    }

    /** Samples along one side at a level of detail. */
    public static int side(int lod) {
        checkLod(lod);
        return FINEST_SIDE >> lod;
    }

    /** Blocks between samples at a level of detail. */
    public static int step(int lod) {
        checkLod(lod);
        return FINEST_STEP << lod;
    }

    static void checkLod(int lod) {
        if (lod < 0 || lod >= LEVELS) throw new IllegalArgumentException("no level of detail " + lod);
    }

    public ShardPos pos() {
        return pos;
    }

    public int lod() {
        return lod;
    }

    /**
     * Changes whenever the shard's content does. Equal versions of the same shard hold the same samples; the number
     * itself means nothing else (a new shard starts from a random value).
     */
    public long version() {
        return version;
    }

    public int side() {
        return side(lod);
    }

    public int step() {
        return step(lod);
    }

    private int index(int sx, int sz) {
        int side = side();
        if (sx < 0 || sz < 0 || sx >= side || sz >= side) throw new IndexOutOfBoundsException(sx + "," + sz);
        return sz * side + sx;
    }

    /** Whether sample {@code sx, sz} (counted from the shard's north-west corner) has been surveyed. */
    public boolean known(int sx, int sz) {
        return heights[index(sx, sz)] != UNKNOWN;
    }

    /** The surface height of a sample, or {@link #UNKNOWN}. */
    public int height(int sx, int sz) {
        return heights[index(sx, sz)];
    }

    /** The map colour id of a sample (0 when unknown). */
    public int colour(int sx, int sz) {
        return colours[index(sx, sz)] & 0xFF;
    }

    /** Fluid depth under the surface of a sample, in blocks. */
    public int depth(int sx, int sz) {
        return depths[index(sx, sz)] & 0xFF;
    }

    /** Whether a chunk of this shard, counted from its north-west chunk (0–31 each way), has been surveyed. */
    public boolean surveyed(int localChunkX, int localChunkZ) {
        return bit(surveyed, localChunkX, localChunkZ);
    }

    /** How many of the shard's 1024 chunks have been surveyed. */
    public int surveyedChunks() {
        int n = 0;
        for (long l : surveyed) n += Long.bitCount(l);
        return n;
    }

    static boolean bit(long[] bits, int localChunkX, int localChunkZ) {
        int i = localChunkZ * ShardPos.SIZE_CHUNKS + localChunkX;
        return (bits[i >> 6] & 1L << (i & 63)) != 0;
    }

    /** The next coarser level of detail: each sample from the 2 × 2 below it. */
    public TerrainTile coarser() {
        if (lod + 1 >= LEVELS) throw new IllegalStateException("no level of detail above " + lod);
        int side = side(), half = side / 2;
        short[] h = new short[half * half];
        byte[] c = new byte[half * half];
        byte[] d = new byte[half * half];
        int[] votes = new int[4];
        for (int z = 0; z < half; z++) {
            for (int x = 0; x < half; x++) {
                int known = 0, heightSum = 0, depthSum = 0;
                for (int k = 0; k < 4; k++) {
                    int i = (2 * z + (k >> 1)) * side + 2 * x + (k & 1);
                    if (heights[i] == UNKNOWN) {
                        votes[k] = -1;
                        continue;
                    }
                    known++;
                    heightSum += heights[i];
                    depthSum += depths[i] & 0xFF;
                    votes[k] = colours[i] & 0xFF;
                }
                int o = z * half + x;
                if (known == 0) {
                    h[o] = UNKNOWN;
                    continue;
                }
                h[o] = (short) Math.round(heightSum / (float) known);
                d[o] = (byte) Math.round(depthSum / (float) known);
                c[o] = (byte) majority(votes);
            }
        }
        return new TerrainTile(pos, lod + 1, version, h, c, d, surveyed.clone());
    }

    /** The most common of up to four votes (-1 = no vote); a tie goes to the earliest. */
    private static int majority(int[] votes) {
        int best = -1, bestCount = 0;
        for (int i = 0; i < votes.length; i++) {
            if (votes[i] < 0) continue;
            int count = 0;
            for (int v : votes) if (v == votes[i]) count++;
            if (count > bestCount) {
                best = votes[i];
                bestCount = count;
            }
        }
        return best;
    }

    // For TileCodec and the shard: the raw arrays, never handed out of the package.
    short[] rawHeights() {
        return heights;
    }

    byte[] rawColours() {
        return colours;
    }

    byte[] rawDepths() {
        return depths;
    }

    long[] rawSurveyed() {
        return surveyed;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TerrainTile t && t.pos.equals(pos) && t.lod == lod && t.version == version
                && Arrays.equals(t.heights, heights) && Arrays.equals(t.colours, colours)
                && Arrays.equals(t.depths, depths) && Arrays.equals(t.surveyed, surveyed);
    }

    @Override
    public int hashCode() {
        return pos.hashCode() * 31 + lod * 7 + Long.hashCode(version);
    }

    @Override
    public String toString() {
        return "TerrainTile[" + pos.x() + "," + pos.z() + " lod " + lod + " v" + Long.toHexString(version) + ", " + surveyedChunks() + "/1024 chunks]";
    }
}
