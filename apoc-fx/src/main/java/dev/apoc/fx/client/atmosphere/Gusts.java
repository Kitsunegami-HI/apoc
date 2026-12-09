package dev.apoc.fx.client.atmosphere;

/**
 * Smooth noise for gusts and sway: −1 to 1, changing at about one swing per unit of {@code t}, with no corners
 * (random values on whole numbers, eased between them).
 */
final class Gusts {
    private Gusts() {}

    static float at(double t) {
        long i = (long) Math.floor(t);
        double f = t - i;
        double s = f * f * (3 - 2 * f);
        return (float) (value(i) + (value(i + 1) - value(i)) * s);
    }

    /** A fixed random value in −1..1 for each whole number. */
    private static double value(long i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }
}
