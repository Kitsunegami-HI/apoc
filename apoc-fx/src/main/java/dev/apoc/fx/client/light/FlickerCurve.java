package dev.apoc.fx.client.light;

import net.minecraft.util.Mth;

/**
 * Deterministic, zero-allocation, photosensitivity-safe flicker curve for broken bunker lights.
 */
public final class FlickerCurve {
    private static final double CYCLE_SECONDS = 5.0;

    private FlickerCurve() {}

    /** Derives a deterministic 64-bit seed from block coordinates. */
    public static long seedOf(int x, int y, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xBF58476D1CE4E5B9L ^ z * 0x94D049BB133111EBL;
        return splitMix64(h);
    }

    /**
     * Samples the lamp's brightness in {@code [0, 1]} at {@code seconds}.
     * When {@code hideFlash} is true (vanilla's "Hide Lightning Flashes" accessibility option),
     * returns a gentle slow breathing glow instead of sharp flickers.
     */
    public static float sample(long seed, double seconds, boolean hideFlash) {
        if (!Double.isFinite(seconds)) seconds = 0.0;
        if (hideFlash) {
            double phase = unit(splitMix64(seed)) * Math.PI * 2.0;
            return Mth.clamp(0.22f + 0.10f * (float) Math.sin(seconds * 1.2 + phase), 0f, 1f);
        }

        long cycle = (long) Math.floor(seconds / CYCLE_SECONDS);
        double local = seconds - cycle * CYCLE_SECONDS;
        long h0 = splitMix64(seed ^ (cycle * 0x9E3779B97F4A7C15L));
        long h1 = splitMix64(h0 + 0xBF58476D1CE4E5B9L);
        long h2 = splitMix64(h1 + 0x94D049BB133111EBL);

        double mode = unit(h0);
        float value;
        if (mode < 0.55) {
            // Brief double-flicker burst inside a mostly dark 5s window (pulse spacing 0.38s -> < 3 Hz).
            double start = 0.7 + unit(h1) * 3.1;
            double p1 = pulse(local, start, 0.18);
            double p2 = pulse(local, start + 0.38, 0.18);
            double amp1 = 0.85 + 0.15 * unit(h2);
            double amp2 = 0.85 + 0.15 * unit(splitMix64(h2));
            value = Math.max(0.04f, (float) Math.max(p1 * amp1, p2 * amp2));
        } else if (mode < 0.80) {
            // Single brief flash with subtle warm-up sag.
            double start = 0.8 + unit(h1) * 3.2;
            double p = pulse(local, start, 0.22);
            double sag = Math.exp(-Math.max(0.0, local - (start + 0.11)) * 2.4) * (local >= start + 0.08 ? 0.18 : 0.0);
            value = (float) Math.max(0.03, Math.max(p * (0.8 + 0.2 * unit(h2)), sag));
        } else {
            // Dark or faint dim buzz.
            value = unit(h1) < 0.5
                    ? 0.02f
                    : (float) (0.12 + 0.08 * (0.5 + 0.5 * Math.sin(local * 5.0 + unit(h2) * 6.283)));
        }
        return Mth.clamp(value, 0f, 1f);
    }

    private static double pulse(double t, double start, double width) {
        double u = (t - start) / width;
        if (u <= 0.0 || u >= 1.0) return 0.0;
        double s = Math.sin(u * Math.PI);
        return s * s;
    }

    private static long splitMix64(long x) {
        x += 0x9E3779B97F4A7C15L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return x ^ (x >>> 31);
    }

    private static double unit(long h) {
        return ((h >>> 11) & 0x1FFFFFFFFFFFFFL) * (1.0 / (1L << 53));
    }
}
