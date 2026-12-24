package dev.apoc.fx.atmosphere;

import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * How the land lies round the camera, for the mist: {@link #CELLS} by {@link #CELLS} cells of {@link #CELL} blocks. A cell
 * keeps its place in the array wherever the camera goes (the array repeats), so a move reads only what came into reach.
 *
 * <p>Out of the heights as read come two values for each cell: the ground without what stands up from it narrower than
 * three cells (houses, rocks, what is left of a tree), and how deep a pool of mist would be there. Mist runs into what is
 * lower than the land round it and has a level top: over the lowest ground near by {@link #FILL} of the depth, {@link #DEEPEST}
 * at the most; what is higher stands out of it. And how high a house stands there, for there is no mist in its rooms.
 */
public final class GroundMap {
    public static final int CELLS = 128, CELL = 4, SPAN = CELLS * CELL;
    /** Cells read in a tick when many are missing; those read again in every tick, so that all are within some seconds. */
    static final int NEW = 1024, AGAIN = 128;
    /** The land round a place: twice as many cells each way as this, those further off counting less. */
    static final int ROUND = 12;
    /** Cells each way in which the lowest ground is the bottom of a pool. */
    static final int NEAR = 6;
    public static final float FILL = 0.75f, DEEPEST = 12;
    /** What stands this high over the ground was built. */
    static final float BUILT = 2.5f;
    /** Ticks for a cell's mist to come up once it is known. */
    private static final int RISE = 20;

    /** Reads the height of the ground at a column; NaN where it is not known (yet). */
    @FunctionalInterface
    public interface Ground {
        float at(int x, int z);
    }

    /** The cells round the camera's, the nearest first. */
    private static final int[] ORDER = IntStream.range(0, CELLS * CELLS).boxed()
            .sorted(Comparator.comparingInt((Integer i) -> square(i % CELLS - CELLS / 2) + square(i / CELLS - CELLS / 2))).mapToInt(i -> i).toArray();

    private final int[] cellX = new int[CELLS * CELLS], cellZ = new int[CELLS * CELLS];
    private final boolean[] read = new boolean[CELLS * CELLS];
    private final float[] height = new float[CELLS * CELLS], known = new float[CELLS * CELLS];
    private final float[] texels = new float[CELLS * CELLS * 4];
    private int middleX = Integer.MIN_VALUE, middleZ, again;
    private boolean missing = true, changed;

    private static int square(int v) {
        return v * v;
    }

    /** Everything forgotten: another level. */
    public void clear() {
        Arrays.fill(read, false);
        Arrays.fill(known, 0);
        Arrays.fill(height, Float.NaN);
        Arrays.fill(texels, 0);
        missing = changed = true;
        middleX = Integer.MIN_VALUE;
    }

    /** A chunk has come: what of it was asked for before and not there is asked for again now, and not when its turn comes. */
    public void arrived(int chunkX, int chunkZ) {
        int cells = 16 / CELL;
        for (int j = 0; j < cells; j++) for (int i = 0; i < cells; i++) {
            int cx = chunkX * cells + i, cz = chunkZ * cells + j, at = at(cx, cz);
            if (!read[at] || cellX[at] != cx || cellZ[at] != cz || !Float.isNaN(height[at])) continue;
            read[at] = false;
            missing = true;
        }
    }

    /** Reads what is missing round the camera, and some of the rest again. Returns whether {@link #texels} are new. */
    public boolean tick(int eyeX, int eyeZ, Ground ground) {
        int x = Math.floorDiv(eyeX, CELL), z = Math.floorDiv(eyeZ, CELL);
        if (x != middleX || z != middleZ) {
            middleX = x;
            middleZ = z;
            missing = true;
        }
        if (missing) {
            int left = NEW;
            missing = false;
            for (int o : ORDER) {
                int cx = x + o % CELLS - CELLS / 2, cz = z + o / CELLS - CELLS / 2, at = at(cx, cz);
                if (read[at] && cellX[at] == cx && cellZ[at] == cz) continue;
                if (left-- == 0) {
                    missing = true;
                    break;
                }
                read[at] = true;
                cellX[at] = cx;
                cellZ[at] = cz;
                known[at] = 0;
                height[at] = Float.NaN;
                read(at, ground);
            }
        }
        for (int i = 0; i < AGAIN; i++) {
            again = (again + 1) % read.length;
            if (read[again]) read(again, ground);
        }
        boolean rising = false;
        for (int i = 0; i < known.length; i++) {
            if (Float.isNaN(height[i]) || known[i] >= 1) continue;
            known[i] = Math.min(1, known[i] + 1f / RISE);
            rising = true;
        }
        if (!changed && !rising) return false;
        if (changed) lay();
        for (int i = 0; i < known.length; i++) texels[i * 4 + 2] = known[i] * known[i] * (3 - 2 * known[i]);
        changed = false;
        return true;
    }

    private static int at(int cx, int cz) {
        return Math.floorMod(cz, CELLS) * CELLS + Math.floorMod(cx, CELLS);
    }

    private void read(int at, Ground ground) {
        float h = ground.at(cellX[at] * CELL + CELL / 2, cellZ[at] * CELL + CELL / 2), was = height[at];
        // A chunk that went out of reach leaves its height.
        if (Float.isNaN(h) || h == was) return;
        height[at] = h;
        changed = true;
    }

    /** Four values a cell, row by row, for a texture that repeats: the ground, how deep the pool over it is (below 0: none), how much of it is known, how high a house stands on it. */
    public float[] texels() {
        return texels;
    }

    private void lay() {
        int n = CELLS;
        float[] raw = new float[n * n], low = new float[n * n], open = new float[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int at = at(middleX + i - n / 2, middleZ + j - n / 2);
            raw[j * n + i] = read[at] && cellX[at] == middleX + i - n / 2 && cellZ[at] == middleZ + j - n / 2 ? height[at] : Float.NaN;
        }
        // The lowest round each cell, then the highest of those: slopes and hollows stay, what is narrow and high goes.
        round(raw, low, false);
        round(low, open, true);
        float[] wide = blur(blur(open, ROUND), ROUND);
        // As far as the lowest is looked for it is evened out: in the middle of a hollow that is its own ground, and it is over it nowhere.
        float[] floor = blur(lowest(open), NEAR);
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int from = j * n + i, to = at(middleX + i - n / 2, middleZ + j - n / 2) * 4;
            boolean there = !Float.isNaN(open[from]);
            float mean = Float.isNaN(wide[from]) ? 0 : wide[from], g = there ? open[from] : mean;
            texels[to] = g;
            texels[to + 1] = there ? floor[from] + Math.min(DEEPEST, FILL * (mean - floor[from])) - g : 0;
            texels[to + 3] = there && raw[from] - g >= BUILT ? raw[from] - g : 0;
        }
    }

    private static void round(float[] from, float[] to, boolean highest) {
        int n = CELLS;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float best = Float.NaN;
            for (int b = Math.max(0, j - 1); b <= Math.min(n - 1, j + 1); b++) for (int a = Math.max(0, i - 1); a <= Math.min(n - 1, i + 1); a++) {
                float v = from[b * n + a];
                if (!Float.isNaN(v) && (Float.isNaN(best) || (highest ? v > best : v < best))) best = v;
            }
            to[j * n + i] = Float.isNaN(from[j * n + i]) ? Float.NaN : best;
        }
    }

    /** The least within {@link #NEAR} cells each way, along the rows and then along the columns. */
    private static float[] lowest(float[] from) {
        int n = CELLS;
        float[] row = new float[n * n], to = new float[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float least = Float.POSITIVE_INFINITY;
            for (int a = Math.max(0, i - NEAR); a <= Math.min(n - 1, i + NEAR); a++) if (from[j * n + a] < least) least = from[j * n + a];
            row[j * n + i] = least;
        }
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float least = Float.POSITIVE_INFINITY;
            for (int b = Math.max(0, j - NEAR); b <= Math.min(n - 1, j + NEAR); b++) least = Math.min(least, row[b * n + i]);
            to[j * n + i] = least == Float.POSITIVE_INFINITY ? Float.NaN : least;
        }
        return to;
    }

    /** The mean of what is known within {@code round} cells each way. */
    private static float[] blur(float[] from, int round) {
        int n = CELLS;
        double[] sum = new double[(n + 1) * (n + 1)];
        int[] count = new int[(n + 1) * (n + 1)];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float v = from[j * n + i];
            int at = (j + 1) * (n + 1) + i + 1;
            sum[at] = (Float.isNaN(v) ? 0 : v) + sum[at - 1] + sum[at - n - 1] - sum[at - n - 2];
            count[at] = (Float.isNaN(v) ? 0 : 1) + count[at - 1] + count[at - n - 1] - count[at - n - 2];
        }
        float[] to = new float[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int x0 = Math.max(0, i - round), x1 = Math.min(n, i + round + 1), z0 = Math.max(0, j - round) * (n + 1), z1 = Math.min(n, j + round + 1) * (n + 1);
            int c = count[z1 + x1] - count[z0 + x1] - count[z1 + x0] + count[z0 + x0];
            to[j * n + i] = c == 0 ? Float.NaN : (float) ((sum[z1 + x1] - sum[z0 + x1] - sum[z1 + x0] + sum[z0 + x0]) / c);
        }
        return to;
    }
}
