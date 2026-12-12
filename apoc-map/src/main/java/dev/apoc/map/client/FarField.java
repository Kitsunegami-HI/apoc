package dev.apoc.map.client;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.Arrays;
import javax.annotation.Nullable;

/**
 * The ground under one far-view node: per cell (one sample at the node's level of detail) its height, map colour, water
 * depth and where it came from, over the node and a margin of {@link #MARGIN} cells round it (for the walls on its edges
 * and for blending). No GL: made on a background thread from tiles {@link Tiles collected} on the main one.
 *
 * <p>A cell is surveyed where its tile says so, and estimated elsewhere if there is an estimate (estimated tiles start
 * at level 1; level 0 stretches them, a cell to each 2 × 2). Where the two meet, the estimated side bends to meet the
 * surveyed one: within {@link #BLEND} cells of a surveyed cell an estimated cell is raised or lowered by the difference
 * between the surveyed height and the estimate there, less with distance, and takes the surveyed colour now and then,
 * more often nearer. So the survey's trees, villages and the noise's small errors run out over a few cells instead of
 * ending in a cliff or a seam. Each node sees every surveyed cell within {@link #BLEND} of its own cells, so two nodes
 * work out the same heights along their common edge.
 */
final class FarField {
    /** Cells gathered beyond each side of a node. */
    static final int MARGIN = 7;
    /** Cells over which estimated ground bends to meet surveyed ground. */
    static final int BLEND = 5;
    /** Cells along a side of the gathered square. */
    static final int SIDE = FarNodes.CELLS + 2 * MARGIN;
    /** Where a cell came from. */
    static final byte NONE = 0, SURVEYED = 1, ESTIMATED = 2;

    final int lod, nx, nz;
    /** Per cell of the gathered square, row by row from its north-west corner (the node's own start at MARGIN, MARGIN). */
    final int[] height = new int[SIDE * SIDE];
    final byte[] colour = new byte[SIDE * SIDE];
    final byte[] depth = new byte[SIDE * SIDE];
    final byte[] source = new byte[SIDE * SIDE];
    /** The lowest and highest top among the node's own cells (0, 0 when it has none). */
    int minY, maxY;
    /** Cells of the node itself that have ground. */
    int cells;

    private FarField(int lod, int nx, int nz) {
        this.lod = lod;
        this.nx = nx;
        this.nz = nz;
    }

    /** The node's first cell, in cells of its level from the world's origin. */
    int cellX0() {
        return nx * FarNodes.CELLS;
    }

    int cellZ0() {
        return nz * FarNodes.CELLS;
    }

    static int index(int i, int j) {
        return j * SIDE + i;
    }

    boolean has(int i, int j) {
        return source[index(i, j)] != NONE;
    }

    /**
     * The tiles a node is made from: surveyed and estimated, for each shard its cells and margin fall in. Collected on the
     * main thread (asking for what is missing), read on the builder thread: tiles are immutable.
     */
    static final class Tiles {
        final int lod, nx, nz, sx0, sz0, w, h;
        final TerrainTile[] surveyed, estimated;
        /** Some shard under the node itself (not its margin) has a tile still on its way. */
        final boolean waiting;

        private Tiles(int lod, int nx, int nz, int sx0, int sz0, int w, int h, TerrainTile[] surveyed, TerrainTile[] estimated, boolean waiting) {
            this.lod = lod;
            this.nx = nx;
            this.nz = nz;
            this.sx0 = sx0;
            this.sz0 = sz0;
            this.w = w;
            this.h = h;
            this.surveyed = surveyed;
            this.estimated = estimated;
            this.waiting = waiting;
        }

        static Tiles collect(FarTerrain.TileSource source, int lod, int nx, int nz) {
            int[] s = FarNodes.shards(lod, nx, nz, MARGIN), own = FarNodes.shards(lod, nx, nz, 0);
            int w = s[1] - s[0] + 1, h = s[3] - s[2] + 1;
            TerrainTile[] surveyed = new TerrainTile[w * h], estimated = new TerrainTile[w * h];
            int estimateLod = Math.max(lod, TerrainClient.ESTIMATED_FINEST);
            boolean waiting = false;
            for (int z = 0; z < h; z++) {
                for (int x = 0; x < w; x++) {
                    ShardPos pos = new ShardPos(s[0] + x, s[2] + z);
                    surveyed[z * w + x] = source.tile(pos, lod);
                    estimated[z * w + x] = source.estimate(pos, estimateLod);
                    boolean mine = pos.x() >= own[0] && pos.x() <= own[1] && pos.z() >= own[2] && pos.z() <= own[3];
                    if (mine && source.waiting(pos, lod, estimateLod)) waiting = true;
                }
            }
            return new Tiles(lod, nx, nz, s[0], s[2], w, h, surveyed, estimated, waiting);
        }

        /** Whether these are the same tiles, at the same versions, as {@code other}'s. */
        boolean same(@Nullable Tiles other) {
            if (other == null || other.w != w || other.h != h || other.sx0 != sx0 || other.sz0 != sz0) return false;
            for (int i = 0; i < surveyed.length; i++) {
                if (version(surveyed[i]) != version(other.surveyed[i]) || version(estimated[i]) != version(other.estimated[i])) return false;
            }
            return true;
        }

        private static long version(@Nullable TerrainTile t) {
            return t == null ? Long.MIN_VALUE : t.version();
        }

        /** Whether any tile at all is there. */
        boolean any() {
            for (int i = 0; i < surveyed.length; i++) if (surveyed[i] != null || estimated[i] != null) return true;
            return false;
        }
    }

    /** The field of a node from its tiles. Any thread. */
    static FarField of(Tiles tiles) {
        FarField f = new FarField(tiles.lod, tiles.nx, tiles.nz);
        int side = TerrainTile.side(tiles.lod), shrink = tiles.lod < TerrainClient.ESTIMATED_FINEST ? 1 << TerrainClient.ESTIMATED_FINEST - tiles.lod : 1;
        // The estimate under each surveyed cell, for how far the two differ there.
        int[] estimateUnder = new int[SIDE * SIDE];
        Arrays.fill(estimateUnder, Integer.MIN_VALUE);
        for (int j = 0; j < SIDE; j++) {
            for (int i = 0; i < SIDE; i++) {
                int gx = f.cellX0() - MARGIN + i, gz = f.cellZ0() - MARGIN + j;
                int sx = Math.floorDiv(gx, side), sz = Math.floorDiv(gz, side), lx = gx - sx * side, lz = gz - sz * side;
                int t = (sz - tiles.sz0) * tiles.w + (sx - tiles.sx0), o = index(i, j);
                TerrainTile s = tiles.surveyed[t], e = tiles.estimated[t];
                boolean estimated = e != null && e.known(lx / shrink, lz / shrink);
                if (estimated) estimateUnder[o] = e.height(lx / shrink, lz / shrink);
                if (s != null && s.known(lx, lz)) {
                    f.set(o, s.height(lx, lz), s.colour(lx, lz), s.depth(lx, lz), SURVEYED);
                } else if (estimated) {
                    f.set(o, e.height(lx / shrink, lz / shrink), e.colour(lx / shrink, lz / shrink), e.depth(lx / shrink, lz / shrink), ESTIMATED);
                }
            }
        }
        f.blend(estimateUnder);
        f.bounds();
        return f;
    }

    private void set(int o, int h, int c, int d, byte from) {
        height[o] = h;
        colour[o] = (byte) c;
        depth[o] = (byte) d;
        source[o] = from;
    }

    /**
     * Bends estimated ground towards surveyed ground near it: a search out from every surveyed cell, up to {@link #BLEND}
     * cells, each estimated cell taking the nearest surveyed cell's difference (surveyed height less the estimate there)
     * and colour.
     */
    private void blend(int[] estimateUnder) {
        int n = SIDE * SIDE;
        int[] queue = new int[n], from = new int[n];
        byte[] distance = new byte[n];
        Arrays.fill(distance, Byte.MAX_VALUE);
        int head = 0, tail = 0;
        for (int o = 0; o < n; o++) {
            if (source[o] != SURVEYED) continue;
            distance[o] = 0;
            from[o] = o;
            if (nextTo(o, ESTIMATED)) queue[tail++] = o;
        }
        if (tail == 0) return;
        while (head < tail) {
            int o = queue[head++], d = distance[o] + 1;
            if (d > BLEND) continue;
            int i = o % SIDE, j = o / SIDE;
            for (int k = 0; k < 4; k++) {
                int ni = i + DX[k], nj = j + DZ[k];
                if (ni < 0 || nj < 0 || ni >= SIDE || nj >= SIDE) continue;
                int p = index(ni, nj);
                if (source[p] != ESTIMATED || distance[p] <= d) continue;
                distance[p] = (byte) d;
                from[p] = from[o];
                queue[tail++] = p;
            }
        }
        for (int o = 0; o < n; o++) {
            if (source[o] != ESTIMATED || distance[o] > BLEND) continue;
            int s = from[o];
            float weight = 1 - distance[o] / (float) (BLEND + 1);
            boolean dry = depth[o] == 0, sourceDry = depth[s] == 0;
            // Water stays at the sea's level; only dry land bends.
            if (dry && estimateUnder[s] != Integer.MIN_VALUE) height[o] += Math.round((height[s] - estimateUnder[s]) * weight);
            if (dry && sourceDry && hash(o) < weight * 0.85f) colour[o] = colour[s];
        }
    }

    private static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};

    private boolean nextTo(int o, byte kind) {
        int i = o % SIDE, j = o / SIDE;
        for (int k = 0; k < 4; k++) {
            int ni = i + DX[k], nj = j + DZ[k];
            if (ni >= 0 && nj >= 0 && ni < SIDE && nj < SIDE && source[index(ni, nj)] == kind) return true;
        }
        return false;
    }

    /** A cell's own number from 0 to 1, the same in every node that gathers it. */
    private float hash(int o) {
        int gx = cellX0() - MARGIN + o % SIDE, gz = cellZ0() - MARGIN + o / SIDE;
        long h = gx * 0x9E3779B97F4A7C15L ^ gz * 0xC2B2AE3D27D4EB4FL ^ lod * 0x165667B19E3779F9L;
        h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 40) / (float) (1L << 24);
    }

    private void bounds() {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, n = 0;
        for (int j = MARGIN; j < MARGIN + FarNodes.CELLS; j++) {
            for (int i = MARGIN; i < MARGIN + FarNodes.CELLS; i++) {
                int o = index(i, j);
                if (source[o] == NONE) continue;
                n++;
                lo = Math.min(lo, height[o]);
                hi = Math.max(hi, height[o]);
            }
        }
        cells = n;
        minY = n == 0 ? 0 : lo;
        maxY = n == 0 ? 0 : hi;
    }
}
