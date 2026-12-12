package dev.apoc.map.client;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.Arrays;
import javax.annotation.Nullable;

/**
 * The ground under one far-view node: per cell (one sample at the node's level of detail) its height, map colour, water
 * depth and where it came from, over the node and a margin of {@link #margin} cells round it (for the walls on its edges
 * and for blending). No GL: made on a background thread from tiles {@link Tiles collected} on the main one.
 *
 * <p>A cell is surveyed where its tile says so, and estimated elsewhere if there is an estimate (estimated tiles start
 * at level 1; level 0 stretches them, a cell to each 2 × 2). Where the two meet, the estimated side turns into the
 * surveyed one over a band up to {@link #BLEND_BLOCKS} blocks wide ({@link #blend} cells, at least 5), narrowed to a
 * little over half in places by a smooth noise, so its outer edge never runs straight along the survey's chunk-aligned
 * edge:
 * <ul>
 *     <li>each estimated cell is raised or lowered by how far the survey's ground stands above the estimate's at the
 *     nearest surveyed cell (the lowest top round it, so a tree there doesn't count), less with distance, so heights
 *     meet without a cliff;</li>
 *     <li>and, more often the nearer it is, takes the look of the surveyed cell as far inside the survey as it is
 *     outside (the survey mirrored across its edge): that cell's colour, and its height over the ground round it (a tree
 *     stays a tree, a field a field). So the survey's own forests and fields, not a copy of one row, run out into the
 *     estimate, thinning cell by cell.</li>
 * </ul>
 * Each node's margin holds every cell its own cells' blending reads (twice the band), so it works out its cells the same
 * whichever node gathered them, and the choices are by the cells' own numbers, the same in every node.
 */
final class FarField {
    /** About how many blocks wide the band is, at most, where estimated ground turns into surveyed ground. */
    static final int BLEND_BLOCKS = 80;
    /** Where a cell came from. */
    static final byte NONE = 0, SURVEYED = 1, ESTIMATED = 2;

    /** Cells over which estimated ground turns into surveyed ground at a level, at most: about {@link #BLEND_BLOCKS}, at least 5. */
    static int blend(int lod) {
        return Math.max(5, BLEND_BLOCKS / FarNodes.cell(lod));
    }

    /** Cells gathered beyond each side of a node at a level: room for the band and its mirror. */
    static int margin(int lod) {
        return 2 * blend(lod) + 2;
    }

    final int lod, nx, nz;
    /** This level's margin and band, and cells along a side of the gathered square. */
    final int margin, blend, side;
    /** Per cell of the gathered square, row by row from its north-west corner (the node's own start at margin, margin). */
    final int[] height;
    final byte[] colour;
    final byte[] depth;
    final byte[] source;
    /** The lowest and highest top among the node's own cells (0, 0 when it has none). */
    int minY, maxY;
    /** Cells of the node itself that have ground. */
    int cells;

    private FarField(int lod, int nx, int nz) {
        this.lod = lod;
        this.nx = nx;
        this.nz = nz;
        this.blend = blend(lod);
        this.margin = margin(lod);
        this.side = FarNodes.CELLS + 2 * margin;
        height = new int[side * side];
        colour = new byte[side * side];
        depth = new byte[side * side];
        source = new byte[side * side];
    }

    /** The node's first cell, in cells of its level from the world's origin. */
    int cellX0() {
        return nx * FarNodes.CELLS;
    }

    int cellZ0() {
        return nz * FarNodes.CELLS;
    }

    int index(int i, int j) {
        return j * side + i;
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
            int[] s = FarNodes.shards(lod, nx, nz, margin(lod)), own = FarNodes.shards(lod, nx, nz, 0);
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
        int[] estimateUnder = new int[f.side * f.side];
        Arrays.fill(estimateUnder, Integer.MIN_VALUE);
        for (int j = 0; j < f.side; j++) {
            for (int i = 0; i < f.side; i++) {
                int gx = f.cellX0() - f.margin + i, gz = f.cellZ0() - f.margin + j;
                int sx = Math.floorDiv(gx, side), sz = Math.floorDiv(gz, side), lx = gx - sx * side, lz = gz - sz * side;
                int t = (sz - tiles.sz0) * tiles.w + (sx - tiles.sx0), o = f.index(i, j);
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
     * Turns estimated ground into surveyed ground near it (see the class comment): a search out from every surveyed cell
     * next to an estimated one, up to the band's width, gives each estimated cell its nearest surveyed cell; then each
     * bends towards it and, now and then, takes the look of its mirror image across the edge.
     */
    private void blend(int[] estimateUnder) {
        int n = side * side;
        int[] queue = new int[n], from = new int[n];
        short[] distance = new short[n];
        Arrays.fill(distance, Short.MAX_VALUE);
        int head = 0, tail = 0;
        for (int o = 0; o < n; o++) {
            if (source[o] == SURVEYED && nextTo(o, ESTIMATED)) {
                distance[o] = 0;
                from[o] = o;
                queue[tail++] = o;
            }
        }
        if (tail == 0) return;
        while (head < tail) {
            int o = queue[head++], d = distance[o] + 1;
            if (d > blend) continue;
            int i = o % side, j = o / side;
            for (int k = 0; k < 4; k++) {
                int ni = i + DX[k], nj = j + DZ[k];
                if (ni < 0 || nj < 0 || ni >= side || nj >= side) continue;
                int p = index(ni, nj);
                if (source[p] != ESTIMATED || distance[p] <= d) continue;
                distance[p] = (short) d;
                from[p] = from[o];
                queue[tail++] = p;
            }
        }
        // The ground under trees: the lowest top in the 3 × 3 round a cell, of the survey and of the estimate.
        int[] surveyedGround = ground(height, SURVEYED), estimatedGround = ground(estimateUnder, (byte) 0);
        // Worked out from the arrays as gathered, written to new ones: a cell's look never depends on what was blended.
        int[] heights = height.clone();
        byte[] colours = colour.clone();
        for (int o = 0; o < n; o++) {
            if (source[o] != ESTIMATED || distance[o] > blend || depth[o] != 0) continue;
            int s = from[o], i = o % side, j = o / side;
            // A smooth noise narrows the band from place to place (to a little over half), so its outer edge wanders.
            float width = blend * (0.55f + 0.45f * noise(cellX0() - margin + i, cellZ0() - margin + j));
            float weight = 1 - distance[o] / width;
            if (weight <= 0) continue;
            // How far the survey's ground stands above the estimate's where they meet; the estimate's own ground here.
            int lift = surveyedGround[s] != Integer.MIN_VALUE && estimatedGround[s] != Integer.MIN_VALUE ? surveyedGround[s] - estimatedGround[s] : 0;
            int bend = Math.round(lift * weight);
            height[o] = heights[o] + bend;
            if (hash(o) >= weight) continue;
            // The surveyed cell as far inside as this one is outside, along the line through the nearest surveyed cell.
            int mi = 2 * (s % side) - i, mj = 2 * (s / side) - j;
            int m = mi >= 0 && mj >= 0 && mi < side && mj < side ? index(mi, mj) : -1;
            if (m < 0 || source[m] != SURVEYED || depth[m] != 0) m = s;
            if (depth[m] != 0) continue;
            colour[o] = colours[m];
            if (surveyedGround[m] != Integer.MIN_VALUE && estimatedGround[o] != Integer.MIN_VALUE) {
                height[o] = estimatedGround[o] + bend + heights[m] - surveyedGround[m];
            }
        }
    }

    /** Per cell, the lowest of {@code tops} in the 3 × 3 round it, over cells of the given kind (0: any; unknown tops are skipped). */
    private int[] ground(int[] tops, byte kind) {
        int[] low = new int[side * side];
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                int lo = Integer.MAX_VALUE;
                for (int b = Math.max(0, j - 1); b <= Math.min(side - 1, j + 1); b++) {
                    for (int a = Math.max(0, i - 1); a <= Math.min(side - 1, i + 1); a++) {
                        int q = index(a, b);
                        if (tops[q] == Integer.MIN_VALUE || kind != 0 && source[q] != kind) continue;
                        lo = Math.min(lo, tops[q]);
                    }
                }
                low[index(i, j)] = lo == Integer.MAX_VALUE ? Integer.MIN_VALUE : lo;
            }
        }
        return low;
    }

    private static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};

    private boolean nextTo(int o, byte kind) {
        int i = o % side, j = o / side;
        for (int k = 0; k < 4; k++) {
            int ni = i + DX[k], nj = j + DZ[k];
            if (ni >= 0 && nj >= 0 && ni < side && nj < side && source[index(ni, nj)] == kind) return true;
        }
        return false;
    }

    /** A cell's own number from 0 to 1 (by its place in the world and the level), the same in every node that gathers it. */
    private float hash(int o) {
        return hash01(cellX0() - margin + o % side, cellZ0() - margin + o / side, lod);
    }

    private static float hash01(int gx, int gz, int salt) {
        long h = gx * 0x9E3779B97F4A7C15L ^ gz * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 40) / (float) (1L << 24);
    }

    /** A smooth noise 0–1 over the cells of this level, its features about two bands across. */
    private float noise(int gx, int gz) {
        int spacing = 2 * blend, x0 = Math.floorDiv(gx, spacing), z0 = Math.floorDiv(gz, spacing);
        float fx = (gx - x0 * spacing) / (float) spacing, fz = (gz - z0 * spacing) / (float) spacing;
        float a = hash01(x0, z0, 101 + lod), b = hash01(x0 + 1, z0, 101 + lod), c = hash01(x0, z0 + 1, 101 + lod), d = hash01(x0 + 1, z0 + 1, 101 + lod);
        float sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
    }

    private void bounds() {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, n = 0;
        for (int j = margin; j < margin + FarNodes.CELLS; j++) {
            for (int i = margin; i < margin + FarNodes.CELLS; i++) {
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
