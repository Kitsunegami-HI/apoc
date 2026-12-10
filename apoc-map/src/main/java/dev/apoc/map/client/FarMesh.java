package dev.apoc.map.client;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.world.level.material.MapColor;

/**
 * One shard of a far view at one level of detail, as a grid ready to become quads. No GL: tested on its own.
 *
 * <p>The grid has a point per sample of the shard, at the middle of the sample's square, plus one more column and row
 * taken from the shards to the east and south, so that neighbouring shards meet without a gap. A quad goes wherever its
 * four corners are known. Points next to an unknown one (a hole, the edge of what was surveyed, a neighbour not there
 * yet) are see-through, so the view fades out over one sample there instead of stopping in a hard line.
 *
 * <p>Positions are in blocks from the shard's north-west corner (heights as they are): the mesh is baked once and placed
 * with a matrix. A skirt hangs down from the outer edges, hiding the cracks where a neighbour is drawn at another level
 * of detail.
 */
final class FarMesh {
    /** A skirt is this many of the level's sample steps deep. */
    static final int SKIRT_STEPS = 2;

    final ShardPos pos;
    /** The neighbours whose first column and row it borrows: kept, so checking it is current makes nothing. */
    private final ShardPos east, south, southEast;
    final int lod, step, side, points;
    /** Height per grid point; NaN where unknown. */
    private final float[] heights;
    private final int[] colours;
    /** The tiles' versions this was made from: its own, east, south and south-east ({@link #versions}). */
    final long[] versions;
    final int quads;
    final float minY, maxY;

    private FarMesh(ShardPos pos, int lod, int side, float[] heights, int[] colours, long[] versions) {
        this.pos = pos;
        this.east = new ShardPos(pos.x() + 1, pos.z());
        this.south = new ShardPos(pos.x(), pos.z() + 1);
        this.southEast = new ShardPos(pos.x() + 1, pos.z() + 1);
        this.lod = lod;
        this.step = TerrainTile.step(lod);
        this.side = side;
        this.points = side + 1;
        this.heights = heights;
        this.colours = colours;
        this.versions = versions;
        int q = 0;
        float lo = Float.POSITIVE_INFINITY, hi = Float.NEGATIVE_INFINITY;
        for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) if (whole(x, z)) q++;
        for (float h : heights) {
            if (Float.isNaN(h)) continue;
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        this.quads = q + skirtQuads();
        this.minY = lo == Float.POSITIVE_INFINITY ? 0 : lo - SKIRT_STEPS * step;
        this.maxY = hi == Float.NEGATIVE_INFINITY ? 0 : hi;
    }

    /** The shard's mesh at a level of detail, or null while its own tile is not there. */
    @Nullable
    static FarMesh build(FarTerrain.TileSource tiles, ShardPos pos, int lod) {
        TerrainTile own = tiles.tile(pos, lod);
        if (own == null) return null;
        TerrainTile east = tiles.tile(new ShardPos(pos.x() + 1, pos.z()), lod);
        TerrainTile south = tiles.tile(new ShardPos(pos.x(), pos.z() + 1), lod);
        TerrainTile southEast = tiles.tile(new ShardPos(pos.x() + 1, pos.z() + 1), lod);
        int side = own.side(), points = side + 1;
        float[] heights = new float[points * points];
        int[] colours = new int[points * points];
        Arrays.fill(heights, Float.NaN);
        for (int z = 0; z < points; z++) {
            for (int x = 0; x < points; x++) {
                TerrainTile t = x < side ? (z < side ? own : south) : (z < side ? east : southEast);
                int tx = x < side ? x : 0, tz = z < side ? z : 0;
                if (t == null || !t.known(tx, tz)) continue;
                heights[z * points + x] = t.height(tx, tz);
                colours[z * points + x] = rgb(t.colour(tx, tz), t.depth(tx, tz));
            }
        }
        return new FarMesh(pos, lod, side, heights, colours, versions(own, east, south, southEast));
    }

    /** The versions a mesh of this shard would be made from now; compare with {@link #versions} to see if it is stale. */
    static long[] versions(FarTerrain.TileSource tiles, ShardPos pos, int lod) {
        return versions(tiles.tile(pos, lod), tiles.tile(new ShardPos(pos.x() + 1, pos.z()), lod),
                tiles.tile(new ShardPos(pos.x(), pos.z() + 1), lod), tiles.tile(new ShardPos(pos.x() + 1, pos.z() + 1), lod));
    }

    private static long[] versions(@Nullable TerrainTile... tiles) {
        long[] v = new long[tiles.length];
        for (int i = 0; i < tiles.length; i++) v[i] = tiles[i] == null ? Long.MIN_VALUE : tiles[i].version();
        return v;
    }

    /** Whether the tiles are still the ones it was made from; allocates nothing (it is asked every frame). */
    boolean current(FarTerrain.TileSource tiles) {
        return version(tiles.tile(pos, lod)) == versions[0] && version(tiles.tile(east, lod)) == versions[1]
                && version(tiles.tile(south, lod)) == versions[2] && version(tiles.tile(southEast, lod)) == versions[3];
    }

    private static long version(@Nullable TerrainTile t) {
        return t == null ? Long.MIN_VALUE : t.version();
    }

    float height(int x, int z) {
        return heights[z * points + x];
    }

    int colour(int x, int z) {
        return colours[z * points + x];
    }

    boolean known(int x, int z) {
        return x >= 0 && z >= 0 && x < points && z < points && !Float.isNaN(heights[z * points + x]);
    }

    /** Whether the quad with its north-west corner at grid point x, z has all four corners known. */
    boolean whole(int x, int z) {
        return known(x, z) && known(x + 1, z) && known(x, z + 1) && known(x + 1, z + 1);
    }

    /**
     * Opacity at a known point, 0–255: see-through next to an unknown point inside the grid. Beyond the grid (the next
     * shard's own points) counts as known: that shard fades its own side.
     */
    int alpha(int x, int z) {
        for (int[] d : AXES) {
            int nx = x + d[0], nz = z + d[1];
            if (nx >= 0 && nz >= 0 && nx < points && nz < points && Float.isNaN(heights[nz * points + nx])) return 0;
        }
        return 255;
    }

    private static final int[][] AXES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** A neighbour's height for the slope: off the grid or unknown, the point's own height (flat, never NaN). */
    private float around(int x, int z, float own) {
        if (x < 0 || z < 0 || x >= points || z >= points) return own;
        float h = heights[z * points + x];
        return Float.isNaN(h) ? own : h;
    }

    /** The unit normal at a known grid point, into {@code out} (x, y, z); never NaN. */
    void normal(int x, int z, float[] out) {
        float own = height(x, z);
        float dx = (around(x + 1, z, own) - around(x - 1, z, own)) / (2f * step);
        float dz = (around(x, z + 1, own) - around(x, z - 1, own)) / (2f * step);
        float length = (float) Math.sqrt(dx * dx + 1 + dz * dz);
        out[0] = -dx / length;
        out[1] = 1 / length;
        out[2] = -dz / length;
    }

    /** Blocks from the shard's west edge to a grid column's point (a sample stands for the middle of its square). */
    float localX(int x) {
        return x * step + step / 2f;
    }

    float localZ(int z) {
        return z * step + step / 2f;
    }

    /** Quads of skirt: one per outer edge segment whose two ends are known. */
    private int skirtQuads() {
        int n = 0;
        for (int i = 0; i < side; i++) {
            if (known(i, 0) && known(i + 1, 0)) n++;
            if (known(i, side) && known(i + 1, side)) n++;
            if (known(0, i) && known(0, i + 1)) n++;
            if (known(side, i) && known(side, i + 1)) n++;
        }
        return n;
    }

    /** Where the quads go: four corners each, counter-clockwise seen from outside. */
    interface QuadSink {
        void vertex(float x, float y, float z, int rgb, int alpha, float nx, float ny, float nz);
    }

    /** Every quad: the surface, then the skirts. */
    void emit(QuadSink out) {
        float[] n = new float[3];
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                if (!whole(x, z)) continue;
                // Counter-clockwise seen from above: north-west, south-west, south-east, north-east.
                point(out, x, z, n);
                point(out, x, z + 1, n);
                point(out, x + 1, z + 1, n);
                point(out, x + 1, z, n);
            }
        }
        float drop = SKIRT_STEPS * step;
        for (int i = 0; i < side; i++) {
            skirt(out, i, 0, i + 1, 0, drop, n);
            skirt(out, i + 1, side, i, side, drop, n);
            skirt(out, 0, i + 1, 0, i, drop, n);
            skirt(out, side, i, side, i + 1, drop, n);
        }
    }

    private void point(QuadSink out, int x, int z, float[] n) {
        normal(x, z, n);
        out.vertex(localX(x), height(x, z), localZ(z), colour(x, z), alpha(x, z), n[0], n[1], n[2]);
    }

    /** A strip hanging {@code drop} blocks below the edge from point a to point b. */
    private void skirt(QuadSink out, int ax, int az, int bx, int bz, float drop, float[] n) {
        if (!known(ax, az) || !known(bx, bz)) return;
        point(out, ax, az, n);
        normal(ax, az, n);
        out.vertex(localX(ax), height(ax, az) - drop, localZ(az), colour(ax, az), alpha(ax, az), n[0], n[1], n[2]);
        normal(bx, bz, n);
        out.vertex(localX(bx), height(bx, bz) - drop, localZ(bz), colour(bx, bz), alpha(bx, bz), n[0], n[1], n[2]);
        point(out, bx, bz, n);
    }

    /** Bytes the quads take on the GPU (position, colour, normal: 20 bytes a vertex). */
    long bytes() {
        return quads * 4L * 20;
    }

    /** The map colour as RGB, water darker with depth; no hill shading: the light on the normals does that here. */
    static int rgb(int id, int depth) {
        int rgb = id == MapColor.NONE.id ? 0x101014 : MapColor.byId(id).col;
        if (depth <= 0) return rgb;
        float f = MapShading.water(depth);
        return Math.round((rgb >> 16 & 0xFF) * f) << 16 | Math.round((rgb >> 8 & 0xFF) * f) << 8 | Math.round((rgb & 0xFF) * f);
    }
}
