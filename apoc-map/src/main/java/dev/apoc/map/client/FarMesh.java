package dev.apoc.map.client;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.Arrays;
import net.minecraft.world.level.material.MapColor;

/**
 * The samples of a far view laid out as one grid, as {@link FarTerrain} draws them: a quad wherever four neighbouring
 * samples are known, coloured by map colour (water darker with depth), with normals from the heights around. No GL:
 * tested on its own.
 */
final class FarMesh {
    final int columns, rows, step, x0, z0;
    /** Height per grid point; NaN where unknown. */
    final float[] heights;
    final int[] colours;
    private final long[] versions;
    private final ShardPos from, to;
    final int quads;

    private FarMesh(int columns, int rows, int step, int x0, int z0, ShardPos from, ShardPos to) {
        this.columns = columns;
        this.rows = rows;
        this.step = step;
        this.x0 = x0;
        this.z0 = z0;
        this.from = from;
        this.to = to;
        heights = new float[columns * rows];
        Arrays.fill(heights, Float.NaN);
        colours = new int[columns * rows];
        versions = new long[(to.x() - from.x() + 1) * (to.z() - from.z() + 1)];
        quads = 0;
    }

    private FarMesh(FarMesh m, int quads) {
        columns = m.columns;
        rows = m.rows;
        step = m.step;
        x0 = m.x0;
        z0 = m.z0;
        heights = m.heights;
        colours = m.colours;
        versions = m.versions;
        from = m.from;
        to = m.to;
        this.quads = quads;
    }

    /** Gathers the samples of a view's area at its level of detail; shards not there yet leave holes. */
    static FarMesh build(FarTerrain.TileSource tiles, int minX, int minZ, int maxX, int maxZ, int lod) {
        int step = TerrainTile.step(lod);
        int x0 = Math.floorDiv(minX, step), z0 = Math.floorDiv(minZ, step);
        int columns = Math.max(1, Math.floorDiv(maxX, step) - x0 + 1), rows = Math.max(1, Math.floorDiv(maxZ, step) - z0 + 1);
        ShardPos from = ShardPos.ofBlock(minX, minZ), to = ShardPos.ofBlock(maxX, maxZ);
        FarMesh m = new FarMesh(columns, rows, step, x0, z0, from, to);
        int i = 0;
        for (int sz = from.z(); sz <= to.z(); sz++) {
            for (int sx = from.x(); sx <= to.x(); sx++, i++) {
                TerrainTile tile = tiles.tile(new ShardPos(sx, sz), lod);
                m.versions[i] = tile == null ? Long.MIN_VALUE : tile.version();
                if (tile == null) continue;
                ShardPos pos = tile.pos();
                for (int tz = 0; tz < tile.side(); tz++) {
                    for (int tx = 0; tx < tile.side(); tx++) {
                        int gx = Math.floorDiv(pos.minBlockX(), step) + tx - x0, gz = Math.floorDiv(pos.minBlockZ(), step) + tz - z0;
                        if (gx < 0 || gz < 0 || gx >= columns || gz >= rows || !tile.known(tx, tz)) continue;
                        int o = gz * columns + gx;
                        m.heights[o] = tile.height(tx, tz);
                        m.colours[o] = rgb(tile.colour(tx, tz), tile.depth(tx, tz));
                    }
                }
            }
        }
        int quads = 0;
        for (int z = 0; z + 1 < rows; z++) for (int x = 0; x + 1 < columns; x++) if (m.whole(x, z)) quads++;
        return new FarMesh(m, quads);
    }

    /** Whether the tiles are still the ones this mesh was made from. */
    boolean current(FarTerrain.TileSource tiles, int minX, int minZ, int maxX, int maxZ, int lod) {
        if (TerrainTile.step(lod) != step || Math.floorDiv(minX, step) != x0 || Math.floorDiv(minZ, step) != z0
                || !ShardPos.ofBlock(minX, minZ).equals(from) || !ShardPos.ofBlock(maxX, maxZ).equals(to)) {
            return false;
        }
        int i = 0;
        for (int sz = from.z(); sz <= to.z(); sz++) {
            for (int sx = from.x(); sx <= to.x(); sx++, i++) {
                TerrainTile tile = tiles.tile(new ShardPos(sx, sz), lod);
                if ((tile == null ? Long.MIN_VALUE : tile.version()) != versions[i]) return false;
            }
        }
        return true;
    }

    /** Whether the quad with its north-west corner at grid point x, z has all four corners known. */
    boolean whole(int x, int z) {
        int o = z * columns + x;
        return !Float.isNaN(heights[o]) && !Float.isNaN(heights[o + 1]) && !Float.isNaN(heights[o + columns])
                && !Float.isNaN(heights[o + columns + 1]);
    }

    float height(int x, int z) {
        return heights[z * columns + x];
    }

    int colour(int x, int z) {
        return colours[z * columns + x];
    }

    /**
     * A neighbour's height for the slope at a known point: off the grid or unknown (a hole, a shard not there yet), the
     * point's own height, so the slope there is flat rather than undefined.
     */
    private float around(int x, int z, float own) {
        if (x < 0 || z < 0 || x >= columns || z >= rows) return own;
        float h = heights[z * columns + x];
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

    /** The block x of a grid column's sample centre (a sample stands for the middle of its square of columns). */
    double blockX(int x) {
        return (x0 + x) * (double) step + step / 2.0;
    }

    double blockZ(int z) {
        return (z0 + z) * (double) step + step / 2.0;
    }

    /** The map colour as RGB, water darker with depth; no hill shading: the light on the normals does that here. */
    static int rgb(int id, int depth) {
        int rgb = id == MapColor.NONE.id ? 0x101014 : MapColor.byId(id).col;
        if (depth <= 0) return rgb;
        float f = MapShading.water(depth);
        return Math.round((rgb >> 16 & 0xFF) * f) << 16 | Math.round((rgb >> 8 & 0xFF) * f) << 8 | Math.round((rgb & 0xFF) * f);
    }
}
