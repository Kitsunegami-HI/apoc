package dev.apoc.ark.client.voyage;

/**
 * How much cloud lies under the deck, by the weather on the surface below and by place: the arithmetic behind
 * {@link VoyageClouds}, kept apart so it can be tested.
 *
 * <p>The weather sets a level of cover: clear low (a few banks), rain high (mostly covered), thunder full (nearly
 * overcast). A slow, large noise over the clouds' own ground ({@link #field}, the same for every client) lifts it or
 * lowers it from place to place, so a voyage goes in and out of banks: in clear weather there is a thick bank here and
 * there, in a storm a gap or two. The cover then says how thick the soft puffs are ({@link #puffs}) and, once it is
 * high, how much of the sheet without gaps lies over them ({@link #sheet}).
 */
public final class CloudCover {
    /** The cover clear, raining and in a thunderstorm, where the field is middling (over 1: overcast even a little below the middle). */
    static final double CLEAR = 0.15, RAIN = 0.85, THUNDER = 1.15;
    /** How far the field moves the cover either way. */
    static final double SPREAD = 0.9;
    /** Blocks across the large and the smaller waves of the field, and how much the field is stretched out from the middle. */
    static final double WIDE = 960, NARROW = 300, STRETCH = 1.6;
    /** Seconds the weather takes to ease most of the way to what the server last said. */
    static final double EASE_SECONDS = 2;
    private static final long SEED = 0x5EAF_C10DL;

    private CloudCover() {}

    /** The cover, 0 (none) to 1 (overcast), with {@code rain} and {@code thunder} (0–1, as vanilla's levels) over a place whose {@link #field} is {@code field}. */
    public static double cover(double rain, double thunder, double field) {
        double weather = CLEAR + (RAIN - CLEAR) * clamp(rain) + (THUNDER - RAIN) * clamp(thunder);
        return clamp(weather + (field - 0.5) * SPREAD);
    }

    /** How thick the puffs are under that cover: none where it is very thin, all of them from moderate on. */
    public static float puffs(double cover) {
        return (float) smoothstep(0.08, 0.45, cover);
    }

    /** How much of the sheet without gaps lies over the puffs under that cover: only where it is heavy. */
    public static float sheet(double cover) {
        return (float) smoothstep(0.6, 0.95, cover);
    }

    /** How light the clouds are: white when clear, greyer in rain, darker in a storm. */
    public static float shade(double rain, double thunder) {
        return (float) (1 - 0.22 * clamp(rain) - 0.25 * clamp(thunder));
    }

    /** {@code current} eased towards {@code target} over {@code seconds}: never past it, never in a jump. */
    public static double ease(double current, double target, double seconds) {
        return current + (target - current) * (1 - Math.exp(-Math.max(0, seconds) / EASE_SECONDS * 3));
    }

    /** The field at {@code x, z} (blocks of the clouds' ground), 0–1: smooth, slow, the same everywhere for everyone. */
    public static double field(double x, double z) {
        return clamp(0.5 + STRETCH * (0.65 * (noise(x / WIDE, z / WIDE, SEED) - 0.5) + 0.35 * (noise(x / NARROW, z / NARROW, SEED + 1) - 0.5)));
    }

    /** Value noise, 0–1, smooth between whole numbers. */
    private static double noise(double x, double z, long seed) {
        long ix = (long) Math.floor(x), iz = (long) Math.floor(z);
        double fx = fade(x - ix), fz = fade(z - iz);
        double a = lattice(ix, iz, seed), b = lattice(ix + 1, iz, seed), c = lattice(ix, iz + 1, seed), d = lattice(ix + 1, iz + 1, seed);
        double top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    private static double lattice(long x, long z, long seed) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) / (double) (1L << 53);
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double smoothstep(double from, double to, double x) {
        double t = clamp((x - from) / (to - from));
        return t * t * (3 - 2 * t);
    }

    private static double clamp(double x) {
        return x < 0 ? 0 : x > 1 ? 1 : x;
    }
}
