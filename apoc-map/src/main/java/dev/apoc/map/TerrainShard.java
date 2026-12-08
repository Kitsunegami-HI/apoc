package dev.apoc.map;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import javax.annotation.Nullable;

/**
 * The server's copy of one shard at the finest level of detail, which surveyed chunks write into. Main thread only.
 * Coarser levels and their encoded bytes are worked out when first asked for and kept until the shard changes.
 */
final class TerrainShard {
    private final ShardPos pos;
    private final short[] heights;
    private final byte[] colours;
    private final byte[] depths;
    private final long[] surveyed;
    private long version;
    private boolean dirty;
    private final TerrainTile[] tiles = new TerrainTile[TerrainTile.LEVELS];
    private final byte[][] encoded = new byte[TerrainTile.LEVELS][];

    /** A shard nothing has been surveyed in yet. */
    TerrainShard(ShardPos pos) {
        this.pos = pos;
        int n = TerrainTile.FINEST_SIDE * TerrainTile.FINEST_SIDE;
        heights = new short[n];
        Arrays.fill(heights, TerrainTile.UNKNOWN);
        colours = new byte[n];
        depths = new byte[n];
        surveyed = new long[TerrainTile.SURVEY_LONGS];
        // A random start: a shard made again after its file was deleted never repeats a version a client has cached.
        version = ThreadLocalRandom.current().nextLong() & ~0xFFFFFFFFL;
    }

    /** A shard read back from its finest tile, with the encoded bytes of every level as stored (or nulls). */
    TerrainShard(TerrainTile finest, byte[][] stored) {
        if (finest.lod() != 0) throw new IllegalArgumentException("a shard keeps level of detail 0, not " + finest.lod());
        pos = finest.pos();
        heights = finest.rawHeights().clone();
        colours = finest.rawColours().clone();
        depths = finest.rawDepths().clone();
        surveyed = finest.rawSurveyed().clone();
        version = finest.version();
        tiles[0] = finest;
        for (int lod = 0; lod < TerrainTile.LEVELS && lod < stored.length; lod++) encoded[lod] = stored[lod];
    }

    ShardPos pos() {
        return pos;
    }

    long version() {
        return version;
    }

    boolean dirty() {
        return dirty;
    }

    void clean() {
        dirty = false;
    }

    boolean surveyed(int chunkX, int chunkZ) {
        return TerrainTile.bit(surveyed, chunkX - pos.minChunkX(), chunkZ - pos.minChunkZ());
    }

    /** The sample covering a block column of this shard, or null if its chunk is not surveyed. */
    @Nullable
    TerrainSample sampleAt(int blockX, int blockZ) {
        int sx = (blockX - pos.minBlockX()) / TerrainTile.FINEST_STEP, sz = (blockZ - pos.minBlockZ()) / TerrainTile.FINEST_STEP;
        int i = sz * TerrainTile.FINEST_SIDE + sx;
        if (heights[i] == TerrainTile.UNKNOWN) return null;
        return new TerrainSample(heights[i], colours[i] & 0xFF, depths[i] & 0xFF);
    }

    /** Writes a surveyed chunk in. Returns whether anything changed (the version moves only then). */
    boolean apply(ChunkSample s) {
        int lcx = s.chunkX() - pos.minChunkX(), lcz = s.chunkZ() - pos.minChunkZ();
        if (lcx < 0 || lcz < 0 || lcx >= ShardPos.SIZE_CHUNKS || lcz >= ShardPos.SIZE_CHUNKS) {
            throw new IllegalArgumentException("chunk " + s.chunkX() + "," + s.chunkZ() + " is not in shard " + pos);
        }
        boolean changed = false;
        int bit = lcz * ShardPos.SIZE_CHUNKS + lcx;
        if ((surveyed[bit >> 6] & 1L << (bit & 63)) == 0) {
            surveyed[bit >> 6] |= 1L << (bit & 63);
            changed = true;
        }
        int per = ChunkSample.PER_SIDE;
        for (int j = 0; j < per; j++) {
            for (int i = 0; i < per; i++) {
                int o = (lcz * per + j) * TerrainTile.FINEST_SIDE + lcx * per + i, k = j * per + i;
                short h = s.heights()[k];
                byte c = s.colours()[k], d = s.depths()[k];
                if (heights[o] != h || colours[o] != c || depths[o] != d) {
                    heights[o] = h;
                    colours[o] = c;
                    depths[o] = d;
                    changed = true;
                }
            }
        }
        if (changed) {
            version++;
            dirty = true;
            Arrays.fill(tiles, null);
            Arrays.fill(encoded, null);
        }
        return changed;
    }

    TerrainTile tile(int lod) {
        TerrainTile.checkLod(lod);
        if (tiles[lod] == null) {
            tiles[lod] = lod == 0
                    ? new TerrainTile(pos, 0, version, heights.clone(), colours.clone(), depths.clone(), surveyed.clone())
                    : tile(lod - 1).coarser();
        }
        return tiles[lod];
    }

    /** The tile's bytes if already worked out, without working them out. */
    @Nullable
    byte[] encodedIfKnown(int lod) {
        return encoded[lod];
    }

    /** The tile's bytes in {@link TileCodec}'s format, kept until the shard changes. */
    byte[] encoded(int lod) {
        TerrainTile.checkLod(lod);
        if (encoded[lod] == null) encoded[lod] = TileCodec.encode(tile(lod));
        return encoded[lod];
    }
}
