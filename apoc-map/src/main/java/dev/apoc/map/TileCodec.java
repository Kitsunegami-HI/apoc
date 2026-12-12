package dev.apoc.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * The one byte format of a tile, for the shard files on the server and for the network alike. Deflate-compressed:
 * <pre>
 *   byte    format (2; 1 was the same with a sample every 4 blocks at level of detail 0, and four levels)
 *   byte    level of detail
 *   long    version
 *   long×16 surveyed chunks (bit z*32+x)
 *   byte×n  map colour per sample, 0xFF for an unknown sample (n = side²)
 *   byte×n  fluid depth per sample
 *   short×n surface height per sample, each as the difference from the one before (row by row, starting from 0;
 *           an unknown sample counts as the same height as the one before)
 * </pre>
 * Heights change little from one sample to the next, so the differences are mostly small and compress well.
 */
public final class TileCodec {
    static final int FORMAT = 2;
    /** The first format: a sample every 4 blocks at level of detail 0 (128 by 128 a shard), four levels. Read only. */
    static final int LEGACY_FORMAT = 1;
    private static final int UNKNOWN_COLOUR = 0xFF;

    private TileCodec() {}

    public static byte[] encode(TerrainTile tile) {
        short[] h = tile.rawHeights();
        byte[] c = tile.rawColours();
        int n = h.length;
        // The whole tile raw (in DataOutput's order), then deflated in one go: far quicker than byte by byte.
        java.nio.ByteBuffer raw = java.nio.ByteBuffer.allocate(2 + 8 + 8 * TerrainTile.SURVEY_LONGS + 4 * n);
        raw.put((byte) FORMAT).put((byte) tile.lod()).putLong(tile.version());
        for (long l : tile.rawSurveyed()) raw.putLong(l);
        for (int i = 0; i < n; i++) raw.put(h[i] == TerrainTile.UNKNOWN ? (byte) UNKNOWN_COLOUR : c[i]);
        raw.put(tile.rawDepths());
        int previous = 0;
        for (short value : h) {
            int current = value == TerrainTile.UNKNOWN ? previous : value;
            raw.putShort((short) (current - previous));
            previous = current;
        }
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try {
            deflater.setInput(raw.array(), 0, raw.position());
            deflater.finish();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(4096);
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) bytes.write(buffer, 0, deflater.deflate(buffer));
            return bytes.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /**
     * Reads a tile of the given shard. Reads exactly the bytes a tile of its level of detail needs, so a corrupt or
     * hostile input can make it fail but not grow.
     *
     * @throws IOException if the bytes are not a tile in this format
     */
    public static TerrainTile decode(ShardPos pos, byte[] data) throws IOException {
        Raw raw = read(data, FORMAT);
        if (raw.lod >= TerrainTile.LEVELS) throw new IOException("no level of detail " + raw.lod);
        return new TerrainTile(pos, raw.lod, raw.version, raw.heights, raw.colours, raw.depths, raw.surveyed);
    }

    /**
     * The finest level of a shard stored in {@link #LEGACY_FORMAT} (a sample every 4 blocks), made a tile of the current
     * finest level: each old sample stands for the 2 × 2 new ones it covers, until the chunks are surveyed again.
     *
     * @throws IOException if the bytes are not the finest level in the old format
     */
    static TerrainTile decodeLegacyFinest(ShardPos pos, byte[] data) throws IOException {
        Raw raw = read(data, LEGACY_FORMAT);
        if (raw.lod != 0) throw new IOException("level of detail " + raw.lod + " is not the finest");
        int oldSide = raw.side, side = TerrainTile.FINEST_SIDE, k = side / oldSide;
        short[] h = new short[side * side];
        byte[] c = new byte[side * side], d = new byte[side * side];
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                int from = z / k * oldSide + x / k, to = z * side + x;
                h[to] = raw.heights[from];
                c[to] = raw.colours[from];
                d[to] = raw.depths[from];
            }
        }
        return new TerrainTile(pos, 0, raw.version, h, c, d, raw.surveyed);
    }

    private record Raw(int lod, int side, long version, long[] surveyed, short[] heights, byte[] colours, byte[] depths) {}

    /** Reads exactly what a tile of its level needs in the given format (the formats differ only in their sides). */
    private static Raw read(byte[] data, int expected) throws IOException {
        Inflater inflater = new Inflater();
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data), inflater, 8192))) {
            int format = in.readUnsignedByte();
            if (format != expected) throw new IOException("unknown terrain tile format " + format);
            int lod = in.readUnsignedByte();
            // Format 1 had four levels from 128 samples a side, format 2 seven from 256.
            int levels = format == LEGACY_FORMAT ? 4 : TerrainTile.LEVELS, finest = format == LEGACY_FORMAT ? 128 : TerrainTile.FINEST_SIDE;
            if (lod >= levels) throw new IOException("no level of detail " + lod);
            long version = in.readLong();
            long[] surveyed = new long[TerrainTile.SURVEY_LONGS];
            for (int i = 0; i < surveyed.length; i++) surveyed[i] = in.readLong();
            int side = finest >> lod, n = side * side;
            byte[] colours = new byte[n];
            in.readFully(colours);
            byte[] depths = new byte[n];
            in.readFully(depths);
            short[] heights = new short[n];
            int previous = 0;
            for (int i = 0; i < n; i++) {
                previous = (short) (previous + in.readShort());
                heights[i] = colours[i] == (byte) UNKNOWN_COLOUR ? TerrainTile.UNKNOWN : (short) previous;
                if (heights[i] == TerrainTile.UNKNOWN) colours[i] = 0;
                else if ((colours[i] & 0xFF) > 63) throw new IOException("no map colour " + (colours[i] & 0xFF));
            }
            return new Raw(lod, side, version, surveyed, heights, colours, depths);
        } finally {
            inflater.end();
        }
    }
}
