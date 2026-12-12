package dev.apoc.map;

import java.util.Arrays;

/** Tiles made up for tests outside this package (the tile's constructor is the package's own). */
public final class TestTiles {
    private TestTiles() {}

    @FunctionalInterface
    public interface Heights {
        int at(int sx, int sz);
    }

    /** A fully surveyed finest tile of shard 0,0: heights from a function, one colour and depth everywhere. */
    public static TerrainTile tile(Heights heights, int colour, int depth) {
        int side = TerrainTile.FINEST_SIDE, n = side * side;
        short[] h = new short[n];
        byte[] c = new byte[n], d = new byte[n];
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                h[z * side + x] = (short) heights.at(x, z);
                c[z * side + x] = (byte) colour;
                d[z * side + x] = (byte) depth;
            }
        }
        long[] surveyed = new long[TerrainTile.SURVEY_LONGS];
        Arrays.fill(surveyed, -1L);
        return new TerrainTile(new ShardPos(0, 0), 0, 1, h, c, d, surveyed);
    }

    /**
     * A tile of any shard and level, every sample known: heights from a function (return {@link TerrainTile#UNKNOWN} for a
     * hole), one colour and depth everywhere. As an estimated tile is (no chunk surveyed) unless {@code surveyed}.
     */
    public static TerrainTile tile(ShardPos pos, int lod, Heights heights, int colour, int depth, boolean surveyed) {
        return tile(pos, lod, heights, (x, z) -> colour, depth, surveyed);
    }

    /** As {@link #tile(ShardPos, int, Heights, int, int, boolean)}, with the colour by sample too. */
    public static TerrainTile tile(ShardPos pos, int lod, Heights heights, Heights colours, boolean surveyed) {
        return tile(pos, lod, heights, colours, 0, surveyed);
    }

    private static TerrainTile tile(ShardPos pos, int lod, Heights heights, Heights colours, int depth, boolean surveyed) {
        int side = TerrainTile.side(lod), n = side * side;
        short[] h = new short[n];
        byte[] c = new byte[n], d = new byte[n];
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                h[z * side + x] = (short) heights.at(x, z);
                c[z * side + x] = (byte) colours.at(x, z);
                d[z * side + x] = (byte) depth;
            }
        }
        long[] bits = new long[TerrainTile.SURVEY_LONGS];
        if (surveyed) Arrays.fill(bits, -1L);
        return new TerrainTile(pos, lod, pos.asLong() * 31 + lod + (surveyed ? 1 : 2), h, c, d, bits);
    }

    /** A finest tile where nothing is surveyed. */
    public static TerrainTile unknown(ShardPos pos) {
        return new TerrainShard(pos).tile(0);
    }
}
