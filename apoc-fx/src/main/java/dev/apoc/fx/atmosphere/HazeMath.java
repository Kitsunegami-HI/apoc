package dev.apoc.fx.atmosphere;

/**
 * The haze's arithmetic, as the shaders do it ({@code shaders/include/haze.glsl}), here for the tests and for choosing
 * densities. The haze is an exponential fog: a density (per block) that is the same at and below a base height and
 * halves every {@code falloff} blocks above it. Along a line of sight it adds up to an optical depth τ, and the haze
 * covers {@code 1 − e^−τ} of what lies behind. The integral has a closed form, so nothing is stepped through.
 */
public final class HazeMath {
    /** −ln(0.05): the optical depth at which the haze covers 95%. */
    public static final float COVERED = (float) Math.log(20);
    /** How far a line of sight to the sky is followed, in blocks. */
    public static final float SKY_DISTANCE = 4096;

    private HazeMath() {}

    /** The density (per block) at which the haze covers 95% at {@code visibility} blocks. */
    public static float densityFor(float visibility) {
        return COVERED / visibility;
    }

    /** How much of what lies behind an optical depth of {@code tau} the haze covers. */
    public static double cover(double tau) {
        return 1 - Math.exp(-tau);
    }

    /**
     * The optical depth along a line of sight from {@code t0} to {@code t1} blocks, leaving height {@code y0} and rising
     * {@code dy} per block (the line's direction, normalised, has {@code dy} as its y). {@code density} applies at and
     * below {@code base}; above it halves every {@code falloff} blocks (0: no change with height).
     */
    public static double opticalDepth(double density, double y0, double dy, double base, double falloff, double t0, double t1) {
        if (t1 <= t0 || density <= 0) return 0;
        if (falloff <= 0) return density * (t1 - t0);
        double k = Math.log(2) / falloff;
        if (Math.abs(dy) < 1e-5) return density * relative(y0, base, k) * (t1 - t0);
        double tc = (base - y0) / dy;
        // Split where the line crosses the base: the part at or below it has the full density, the part above thins out.
        double below;
        double above;
        if (dy > 0) {
            double split = Math.clamp(tc, t0, t1);
            below = split - t0;
            above = rising(y0, dy, base, k, split, t1);
        } else {
            double split = Math.clamp(tc, t0, t1);
            below = t1 - split;
            above = rising(y0, dy, base, k, t0, split);
        }
        return density * (below + above);
    }

    /** The density at height y, relative to the density at the base. */
    private static double relative(double y, double base, double k) {
        return y <= base ? 1 : Math.exp(-k * (y - base));
    }

    /** ∫ e^(−k(y0 + dy·t − base)) dt from ta to tb, over a stretch that lies wholly at or above the base. */
    private static double rising(double y0, double dy, double base, double k, double ta, double tb) {
        if (tb <= ta) return 0;
        double ea = Math.exp(-k * (y0 + dy * ta - base));
        double eb = Math.exp(-k * (y0 + dy * tb - base));
        return (ea - eb) / (k * dy);
    }
}
