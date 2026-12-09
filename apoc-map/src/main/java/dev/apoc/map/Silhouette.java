package dev.apoc.map;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;

/**
 * The outline of a structure seen from afar (the ark's hull, seen from the ground): a box of some dimension sampled into
 * columns {@link #CELL} blocks square, each with its lowest and highest block and the map colour of the lowest (the side
 * seen from below). Coarse on purpose: drawn far away and blurred, never up close. Immutable; {@link #version()} grows
 * whenever a new sampling differs, so clients ask again only when it changed.
 *
 * <p>Sampled on the server by {@link Silhouettes#sample}; clients get it from {@code SilhouetteClient} and draw it with
 * {@code FarTerrain.showSilhouette}.
 */
public final class Silhouette {
    /** Blocks per column, both ways. */
    public static final int CELL = 2;
    /** Largest box side, in blocks (and largest height). */
    public static final int MAX_SIDE = 512;
    /** A column with no block. */
    public static final short EMPTY = Short.MIN_VALUE;
    private static final int FORMAT = 1;

    private final int minX, minY, minZ, cellsX, cellsZ;
    private final short[] bottom, top;
    private final byte[] colour;
    private final long version;

    private Silhouette(int minX, int minY, int minZ, int cellsX, int cellsZ, short[] bottom, short[] top, byte[] colour, long version) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.cellsX = cellsX;
        this.cellsZ = cellsZ;
        this.bottom = bottom;
        this.top = top;
        this.colour = colour;
        this.version = version;
    }

    /** The source box's north-west bottom corner, in the dimension it was sampled from. */
    public int minX() {
        return minX;
    }

    public int minY() {
        return minY;
    }

    public int minZ() {
        return minZ;
    }

    public int cellsX() {
        return cellsX;
    }

    public int cellsZ() {
        return cellsZ;
    }

    public long version() {
        return version;
    }

    public boolean empty(int cx, int cz) {
        return bottom[cz * cellsX + cx] == EMPTY;
    }

    /** The lowest block of a column, as a y in the source dimension; {@link #EMPTY} if none. */
    public int bottom(int cx, int cz) {
        return bottom[cz * cellsX + cx];
    }

    /** The highest block of a column. */
    public int top(int cx, int cz) {
        return top[cz * cellsX + cx];
    }

    /** The map colour id of a column's lowest block. */
    public int colour(int cx, int cz) {
        return colour[cz * cellsX + cx] & 0xFF;
    }

    /** Columns with any block. */
    public int filled() {
        int n = 0;
        for (short b : bottom) if (b != EMPTY) n++;
        return n;
    }

    public Silhouette withVersion(long newVersion) {
        return new Silhouette(minX, minY, minZ, cellsX, cellsZ, bottom, top, colour, newVersion);
    }

    /** Whether it has the same columns as {@code other}, versions aside. */
    public boolean sameShape(Silhouette other) {
        return minX == other.minX && minY == other.minY && minZ == other.minZ && cellsX == other.cellsX && cellsZ == other.cellsZ
                && Arrays.equals(bottom, other.bottom) && Arrays.equals(top, other.top) && Arrays.equals(colour, other.colour);
    }

    /** Deflated: format, version, corner, size, then per column bottom, top and colour. */
    public byte[] encode() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeByte(FORMAT);
            out.writeLong(version);
            out.writeInt(minX);
            out.writeInt(minY);
            out.writeInt(minZ);
            out.writeShort(cellsX);
            out.writeShort(cellsZ);
            for (int i = 0; i < bottom.length; i++) {
                out.writeShort(bottom[i]);
                if (bottom[i] == EMPTY) continue;
                out.writeShort(top[i]);
                out.writeByte(colour[i]);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** Reads what {@link #encode} wrote; throws {@link IOException} for anything else. */
    public static Silhouette decode(byte[] data) throws IOException {
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new java.io.ByteArrayInputStream(data)))) {
            int format = in.readUnsignedByte();
            if (format != FORMAT) throw new IOException("silhouette format " + format);
            long version = in.readLong();
            int minX = in.readInt(), minY = in.readInt(), minZ = in.readInt();
            int cellsX = in.readUnsignedShort(), cellsZ = in.readUnsignedShort();
            if (cellsX == 0 || cellsZ == 0 || cellsX * CELL > MAX_SIDE || cellsZ * CELL > MAX_SIDE) throw new IOException("silhouette size " + cellsX + "x" + cellsZ);
            int n = cellsX * cellsZ;
            short[] bottom = new short[n], top = new short[n];
            byte[] colour = new byte[n];
            for (int i = 0; i < n; i++) {
                bottom[i] = in.readShort();
                if (bottom[i] == EMPTY) {
                    top[i] = EMPTY;
                    continue;
                }
                top[i] = in.readShort();
                colour[i] = in.readByte();
                if (top[i] < bottom[i]) throw new IOException("silhouette column upside down");
            }
            return new Silhouette(minX, minY, minZ, cellsX, cellsZ, bottom, top, colour, version);
        }
    }

    /**
     * Collects blocks into columns. Thread-safe: chunks read from disk report from other threads.
     */
    static final class Builder {
        private final BoundingBox box;
        private final int cellsX, cellsZ;
        private final short[] bottom, top;
        private final byte[] colour;

        Builder(BoundingBox box) {
            this.box = box;
            this.cellsX = Math.ceilDiv(box.getXSpan(), CELL);
            this.cellsZ = Math.ceilDiv(box.getZSpan(), CELL);
            this.bottom = new short[cellsX * cellsZ];
            this.top = new short[cellsX * cellsZ];
            this.colour = new byte[cellsX * cellsZ];
            Arrays.fill(bottom, EMPTY);
            Arrays.fill(top, EMPTY);
        }

        BoundingBox box() {
            return box;
        }

        /** One block column's lowest and highest block (in the box) and the lowest one's map colour. */
        synchronized void column(int x, int z, int low, int high, MapColor lowColour) {
            int i = (z - box.minZ()) / CELL * cellsX + (x - box.minX()) / CELL;
            if (bottom[i] == EMPTY || low < bottom[i]) {
                bottom[i] = (short) low;
                colour[i] = (byte) lowColour.id;
            }
            if (top[i] == EMPTY || high > top[i]) top[i] = (short) high;
        }

        synchronized Silhouette build(long version) {
            return new Silhouette(box.minX(), box.minY(), box.minZ(), cellsX, cellsZ, bottom.clone(), top.clone(), colour.clone(), version);
        }
    }
}
