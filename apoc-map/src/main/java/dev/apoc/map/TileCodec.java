package dev.apoc.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * The one byte format of a tile, for the shard files on the server and for the network alike. Deflate-compressed:
 * <pre>
 *   byte    format (1)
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
    static final int FORMAT = 1;
    private static final int UNKNOWN_COLOUR = 0xFF;

    private TileCodec() {}

    public static byte[] encode(TerrainTile tile) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(4096);
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater, 8192))) {
            out.writeByte(FORMAT);
            out.writeByte(tile.lod());
            out.writeLong(tile.version());
            for (long l : tile.rawSurveyed()) out.writeLong(l);
            short[] h = tile.rawHeights();
            byte[] c = tile.rawColours();
            for (int i = 0; i < h.length; i++) out.writeByte(h[i] == TerrainTile.UNKNOWN ? UNKNOWN_COLOUR : c[i]);
            out.write(tile.rawDepths());
            int previous = 0;
            for (short value : h) {
                int current = value == TerrainTile.UNKNOWN ? previous : value;
                out.writeShort(current - previous);
                previous = current;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deflater.end();
        }
        return bytes.toByteArray();
    }

    /**
     * Reads a tile of the given shard. Reads exactly the bytes a tile of its level of detail needs, so a corrupt or
     * hostile input can make it fail but not grow.
     *
     * @throws IOException if the bytes are not a tile in this format
     */
    public static TerrainTile decode(ShardPos pos, byte[] data) throws IOException {
        Inflater inflater = new Inflater();
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data), inflater, 8192))) {
            int format = in.readUnsignedByte();
            if (format != FORMAT) throw new IOException("unknown terrain tile format " + format);
            int lod = in.readUnsignedByte();
            if (lod >= TerrainTile.LEVELS) throw new IOException("no level of detail " + lod);
            long version = in.readLong();
            long[] surveyed = new long[TerrainTile.SURVEY_LONGS];
            for (int i = 0; i < surveyed.length; i++) surveyed[i] = in.readLong();
            int side = TerrainTile.side(lod), n = side * side;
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
            return new TerrainTile(pos, lod, version, heights, colours, depths, surveyed);
        } finally {
            inflater.end();
        }
    }
}
