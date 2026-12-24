package dev.apoc.fx.atmosphere;

/**
 * The one texture the clouds and the mist are drawn with, made here and not loaded: {@link #SIZE} by {@link #SIZE}, four
 * values a texel, and it repeats without a seam. In each channel every value from 0 to 1 is as frequent as any other, so
 * what is over {@code 1 - cover} of one channel is just {@code cover} of the whole.
 * <ol>
 *     <li>red: masses of cloud, {@link #MASSES} across, rounded and drawn out of shape;</li>
 *     <li>green: finer billows, {@link #BILLOWS} across, to break up their edges;</li>
 *     <li>blue: patches of mist, {@link #PATCHES} across;</li>
 *     <li>alpha: where there is more of anything and where less, {@link #REGIONS} across.</li>
 * </ol>
 */
public final class AirNoise {
    public static final int SIZE = 512, CHANNELS = 4;
    public static final int MASSES = 6, BILLOWS = 10, PATCHES = 8, REGIONS = 3;
    /** How wide the texture lies over the sky for the masses and for the billows, in heights of the clouds; as in {@code clouds.glsl}. */
    public static final float MASSES_WIDE = 11, BILLOWS_WIDE = 5.3f;

    private AirNoise() {}

    /** The texels row by row, four values each, as unsigned shorts. */
    public static short[] make() {
        float[][] channels = new float[CHANNELS][SIZE * SIZE];
        java.util.stream.IntStream.range(0, SIZE).parallel().forEach(j -> {
            for (int i = 0; i < SIZE; i++) {
                double x = (double) i / SIZE, y = (double) j / SIZE;
                int at = j * SIZE + i;
                // Drawn out of shape: strokes and folds rather than blots. Little of what is fine: a broad brush.
                double wx = x + 0.06 * swirl(x, y, 3, 2, 11), wy = y + 0.06 * swirl(x, y, 3, 2, 12);
                channels[0][at] = (float) (swirl(wx, wy, MASSES, 4, 1) - 0.5 * creases(wx, wy, MASSES * 2, 2, 2));
                channels[1][at] = (float) (swirl(wx, wy, BILLOWS, 3, 3) - 0.7 * creases(wx, wy, BILLOWS, 3, 4));
                channels[2][at] = (float) swirl(wx, wy, PATCHES, 3, 5);
                channels[3][at] = (float) swirl(x, y, REGIONS, 2, 6);
            }
        });
        short[] out = new short[SIZE * SIZE * CHANNELS];
        for (int c = 0; c < CHANNELS; c++) {
            float[] even = even(channels[c]);
            for (int i = 0; i < even.length; i++) out[i * CHANNELS + c] = (short) Math.round(even[i] * 65535);
        }
        return out;
    }

    /** Each value by how many are less than it, 0 to 1. */
    private static float[] even(float[] v) {
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float x : v) {
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        int[] below = new int[1 << 14];
        float scale = (below.length - 2) / Math.max(1e-6f, max - min);
        for (float x : v) below[(int) ((x - min) * scale) + 1]++;
        for (int i = 1; i < below.length; i++) below[i] += below[i - 1];
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            float at = (v[i] - min) * scale;
            int bin = (int) at;
            out[i] = (below[bin] + (at - bin) * (below[bin + 1] - below[bin])) / v.length;
        }
        return out;
    }

    /** Smooth noise of {@code octaves}, the widest with {@code across} swings over the texture. */
    private static double swirl(double x, double y, int across, int octaves, int seed) {
        double sum = 0, high = 1;
        for (int o = 0; o < octaves; o++) {
            sum += high * gradient(x * across, y * across, across, seed * 31 + o);
            across *= 2;
            high *= 0.5;
        }
        return sum;
    }

    /** The same with every swing folded up: round bellies, and narrow creases between them. */
    private static double creases(double x, double y, int across, int octaves, int seed) {
        double sum = 0, high = 1;
        for (int o = 0; o < octaves; o++) {
            double n = gradient(x * across, y * across, across, seed * 37 + o);
            sum += high * (0.35 - Math.sqrt(n * n + 0.002));
            across *= 2;
            high *= 0.5;
        }
        return sum;
    }

    /** Gradient noise, about -0.7 to 0.7, that repeats every {@code period} whole numbers. */
    private static double gradient(double x, double y, int period, int seed) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        double fx = x - i, fy = y - j, u = fx * fx * fx * (fx * (fx * 6 - 15) + 10), v = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        double a = corner(i, j, fx, fy, period, seed), b = corner(i + 1, j, fx - 1, fy, period, seed);
        double c = corner(i, j + 1, fx, fy - 1, period, seed), d = corner(i + 1, j + 1, fx - 1, fy - 1, period, seed);
        double top = a + (b - a) * u, low = c + (d - c) * u;
        return top + (low - top) * v;
    }

    private static double corner(int i, int j, double dx, double dy, int period, int seed) {
        int h = Math.floorMod(i, period) * 0x1B873593 ^ Math.floorMod(j, period) * 0x7feb352d ^ seed * 0x846ca68b;
        h ^= h >>> 15;
        h *= 0x7feb352d;
        h ^= h >>> 13;
        h *= 0x846ca68b;
        h ^= h >>> 16;
        double angle = (h & 0xFFFF) * (2 * Math.PI / 65536);
        return Math.cos(angle) * dx + Math.sin(angle) * dy;
    }
}
