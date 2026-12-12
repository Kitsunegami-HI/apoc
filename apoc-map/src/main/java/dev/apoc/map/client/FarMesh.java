package dev.apoc.map.client;

/**
 * One far-view node as blocks: each cell a column with a flat top at its height and a wall down to any lower neighbour,
 * as Distant Horizons draws its levels of detail. Flat colour per face, lit as vanilla lights a block's faces (tops full,
 * north and south walls 0.8, east and west 0.6), nothing smoothed: no shared vertices, no normals. Walls show the ground's
 * colour for their top {@link FarPalette#SOIL} blocks and stone (or what lies under that ground) below; from level
 * {@link #BANDED} out a wall is one colour, and dry ground keeps to steps of {@link #heightStep}. No GL: tested on its own.
 *
 * <p>Tops of the same height and colour are merged into larger rectangles (the per-cell variation that makes them read as
 * blocks is added when drawn, by cell, see {@code far_blocks.fsh}), and so are walls along an edge with the same top,
 * bottom and colour. On the node's edges every cell gets a wall (a skirt) down to below its lowest neighbour, whatever
 * that neighbour is: the node next to it may be drawn at another level, and the skirt hides the crack between the two.
 * Walls sit a hair inside their own column, so a wall's pixels belong to its column when they are told apart by cell.
 *
 * <p>Positions are blocks from the node's north-west corner (heights as they are); the node is placed with a matrix.
 */
final class FarMesh {
    /** How far inside its column a wall sits, in blocks. */
    static final float INSET = 0.01f;
    /** How far a wall reaches below the lower top it stands over, out of sight, so no crack shows at its foot. */
    static final int OVERLAP = 1;

    private FarMesh() {}

    /** Where the quads go: four corners each. {@code rgb} has {@link #ESTIMATED} set on faces of estimated ground. */
    interface Sink {
        void vertex(float x, float y, float z, int rgb);
    }

    /** Set above the colour's 24 bits on a face of estimated ground (for {@code FarTerrain.markEstimated}). */
    static final int ESTIMATED = 1 << 24;

    /** What was emitted: quads, and the lowest and highest point of any (0, 0 with none). */
    record Result(int quads, int minY, int maxY) {}

    /** Blocks a skirt hangs below the lowest neighbour of a cell on the node's edge. */
    static int skirt(int lod) {
        return Math.max(4, 2 * FarNodes.cell(lod));
    }

    /** The finest level whose walls are shown in two bands (soil over stone); further out a wall is a few pixels. */
    static final int BANDED = 2;

    /**
     * The height step of a level: dry ground is rounded to it, an eighth of a cell from level 3 (16-block cells, about
     * 2 km off) out, so far slopes are fewer, larger steps of the same shape and merge into fewer faces. Water is never
     * rounded: the sea stays level across levels.
     */
    static int heightStep(int lod) {
        return Math.max(1, FarNodes.cell(lod) / 8);
    }

    static Result emit(FarField f, Sink out) {
        int step = heightStep(f.lod);
        if (step > 1) {
            for (int o = 0; o < f.height.length; o++) {
                if (f.source[o] != FarField.NONE && f.depth[o] == 0) f.height[o] = Math.floorDiv(f.height[o] + step / 2, step) * step;
            }
        }
        int[] stats = {0, Integer.MAX_VALUE, Integer.MIN_VALUE};
        tops(f, out, stats);
        walls(f, out, stats);
        return new Result(stats[0], stats[0] == 0 ? 0 : stats[1], stats[0] == 0 ? 0 : stats[2]);
    }

    private static int topColour(FarField f, int o) {
        return FarPalette.rgb(f.colour[o] & 0xFF, f.depth[o] & 0xFF) | (f.source[o] == FarField.ESTIMATED ? ESTIMATED : 0);
    }

    /** Tops, greedily merged into rectangles of one height and colour. */
    private static void tops(FarField f, Sink out, int[] stats) {
        int n = FarNodes.CELLS, m = FarField.MARGIN, cell = FarNodes.cell(f.lod);
        boolean[] done = new boolean[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int o = FarField.index(m + i, m + j);
                if (done[j * n + i] || f.source[o] == FarField.NONE) continue;
                int h = f.height[o], rgb = topColour(f, o);
                int w = 1;
                while (i + w < n && !done[j * n + i + w] && same(f, FarField.index(m + i + w, m + j), h, rgb)) w++;
                int d = 1;
                rows:
                while (j + d < n) {
                    for (int k = 0; k < w; k++) {
                        if (done[(j + d) * n + i + k] || !same(f, FarField.index(m + i + k, m + j + d), h, rgb)) break rows;
                    }
                    d++;
                }
                for (int b = 0; b < d; b++) for (int a = 0; a < w; a++) done[(j + b) * n + i + a] = true;
                float x0 = i * cell, z0 = j * cell, x1 = (i + w) * cell, z1 = (j + d) * cell;
                out.vertex(x0, h, z0, rgb);
                out.vertex(x0, h, z1, rgb);
                out.vertex(x1, h, z1, rgb);
                out.vertex(x1, h, z0, rgb);
                count(stats, h, h);
            }
        }
    }

    private static boolean same(FarField f, int o, int h, int rgb) {
        return f.source[o] != FarField.NONE && f.height[o] == h && topColour(f, o) == rgb;
    }

    // The four directions a wall faces: +x (east), -x (west), +z (south), -z (north).
    private static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};
    private static final float[] SHADE = {FarPalette.EAST_WEST, FarPalette.EAST_WEST, FarPalette.NORTH_SOUTH, FarPalette.NORTH_SOUTH};

    /**
     * Walls, facing each of the four ways in turn; along a row (for east and west walls, a column) runs of walls with the
     * same top, bottom and colours are merged.
     */
    private static void walls(FarField f, Sink out, int[] stats) {
        int n = FarNodes.CELLS, m = FarField.MARGIN, cell = FarNodes.cell(f.lod), skirt = skirt(f.lod);
        for (int dir = 0; dir < 4; dir++) {
            boolean alongX = DZ[dir] != 0;
            for (int line = 0; line < n; line++) {
                // The run being gathered: its first cell along the line, and the wall all of it has.
                int runStart = -1, runTop = 0, runBottom = 0, runColour = 0;
                for (int t = 0; t <= n; t++) {
                    int top = 0, bottom = 0, colour = -1;
                    if (t < n) {
                        int i = alongX ? t : line, j = alongX ? line : t;
                        int o = FarField.index(m + i, m + j);
                        if (f.source[o] != FarField.NONE) {
                            int ni = i + DX[dir], nj = j + DZ[dir], p = FarField.index(m + ni, m + nj);
                            boolean edge = ni < 0 || nj < 0 || ni >= n || nj >= n, neighbour = f.source[p] != FarField.NONE;
                            top = f.height[o];
                            if (!neighbour) bottom = top - skirt;
                            else if (edge) bottom = Math.min(top, lowestAround(f, m + ni, m + nj)) - skirt;
                            // A block below the lower top: the wall sits a hair inside its column, and a ray just over
                            // the lower top's edge must not slip under the wall's foot (a pixel of sky).
                            else bottom = f.height[p] - OVERLAP;
                            if (bottom < top - (neighbour && !edge ? OVERLAP : 0)) {
                                colour = f.colour[o] & 0xFF | (f.depth[o] & 0xFF) << 8 | (f.source[o] == FarField.ESTIMATED ? 1 << 16 : 0);
                            }
                        }
                    }
                    if (runStart >= 0 && (colour != runColour || top != runTop || bottom != runBottom)) {
                        wall(out, dir, line, runStart, t, runTop, runBottom, runColour, cell, f.lod <= BANDED, stats);
                        runStart = -1;
                    }
                    if (runStart < 0 && colour >= 0) {
                        runStart = t;
                        runTop = top;
                        runBottom = bottom;
                        runColour = colour;
                    }
                }
            }
        }
    }

    /** The lowest top among a cell beyond the node's edge and the cells within two of it there (a coarser neighbour's). */
    private static int lowestAround(FarField f, int i, int j) {
        int lo = Integer.MAX_VALUE;
        for (int b = -2; b <= 2; b++) {
            for (int a = -2; a <= 2; a++) {
                int x = i + a, z = j + b;
                if (x < 0 || z < 0 || x >= FarField.SIDE || z >= FarField.SIDE) continue;
                int o = FarField.index(x, z);
                if (f.source[o] != FarField.NONE) lo = Math.min(lo, f.height[o]);
            }
        }
        return lo;
    }

    /**
     * One wall facing {@code dir} along cells {@code from} (included) to {@code to} (excluded) of a line, from
     * {@code top} down to {@code bottom}: the ground's side colour in its top blocks, what lies under it below.
     */
    private static void wall(Sink out, int dir, int line, int from, int to, int top, int bottom, int packed, int cell, boolean banded, int[] stats) {
        int colour = packed & 0xFF, depth = packed >> 8 & 0xFF, estimated = (packed >> 16 & 1) != 0 ? ESTIMATED : 0;
        float shade = SHADE[dir];
        int side = depth > 0 ? FarPalette.rgb(colour, depth) : FarPalette.rgb(FarPalette.side(colour), 0);
        int deep = depth > 0 ? side : FarPalette.rgb(FarPalette.deep(colour), 0);
        int split = Math.max(bottom, top - FarPalette.SOIL);
        if (banded && deep != side && split > bottom) {
            quad(out, dir, line, from, to, top, split, FarPalette.scale(side, shade) | estimated, cell, stats);
            quad(out, dir, line, from, to, split, bottom, FarPalette.scale(deep, shade) | estimated, cell, stats);
        } else {
            // One band: the soil's colour if the wall is no taller than the soil, stone's (what shows most) if taller.
            int only = !banded && top - bottom > FarPalette.SOIL ? deep : side;
            quad(out, dir, line, from, to, top, bottom, FarPalette.scale(only, shade) | estimated, cell, stats);
        }
    }

    private static void quad(Sink out, int dir, int line, int from, int to, int top, int bottom, int rgb, int cell, int[] stats) {
        if (DZ[dir] != 0) {
            // Facing south (+z) or north (-z): along x, on the line's south or north edge.
            float z = DZ[dir] > 0 ? (line + 1) * cell - INSET : line * cell + INSET, x0 = from * cell, x1 = to * cell;
            out.vertex(x0, top, z, rgb);
            out.vertex(x0, bottom, z, rgb);
            out.vertex(x1, bottom, z, rgb);
            out.vertex(x1, top, z, rgb);
        } else {
            float x = DX[dir] > 0 ? (line + 1) * cell - INSET : line * cell + INSET, z0 = from * cell, z1 = to * cell;
            out.vertex(x, top, z0, rgb);
            out.vertex(x, bottom, z0, rgb);
            out.vertex(x, bottom, z1, rgb);
            out.vertex(x, top, z1, rgb);
        }
        count(stats, bottom, top);
    }

    private static void count(int[] stats, int lo, int hi) {
        stats[0]++;
        stats[1] = Math.min(stats[1], lo);
        stats[2] = Math.max(stats[2], hi);
    }
}
