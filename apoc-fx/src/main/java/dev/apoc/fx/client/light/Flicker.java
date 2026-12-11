package dev.apoc.fx.client.light;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/** How bright a lamp is from one moment to the next. The same for everyone who sees it: it goes by the time and the place. */
public enum Flicker {
    /** Always as bright. */
    STEADY {
        @Override
        float at(long seed, double seconds) {
            return 1;
        }

        @Override
        float calm() {
            return 1;
        }
    },
    /** Broken: none too bright, and every few seconds it goes out twice in a row, or for a second or so. */
    FAULTY {
        private static final double CYCLE = 6;

        @Override
        float at(long seed, double seconds) {
            long cycle = (long) Math.floor(seconds / CYCLE), chance = mix(seed ^ mix(cycle));
            double t = seconds - cycle * CYCLE, kind = unit(chance), start = 0.4 + 3.6 * unit(mix(chance));
            double out;
            if (kind < 0.55) out = Math.max(out(t, start, 0.12), out(t, start + 0.38, 0.16));
            else if (kind < 0.8) out = out(t, start, 0.7 + 0.8 * unit(mix(chance + 1)));
            else out = 0;
            double hum = 0.78 + 0.04 * Math.sin(seconds * 7 + unit(seed) * Math.TAU);
            return (float) (hum * (1 - 0.94 * out));
        }

        @Override
        float calm() {
            return 0.7f;
        }
    },
    /** An alarm's: slowly up and down. */
    PULSE {
        @Override
        float at(long seed, double seconds) {
            return 0.7f + 0.3f * (float) Math.sin(seconds * Math.TAU / 2.6);
        }

        @Override
        float calm() {
            return 0.85f;
        }
    };

    abstract float at(long seed, double seconds);

    /** To those who have vanilla hide flashes. */
    abstract float calm();

    static long seed(BlockPos at) {
        return mix(at.asLong());
    }

    /** 1 from {@code start} on, for {@code length}; with hardly any time to go out and come on in. */
    private static double out(double t, double start, double length) {
        return Mth.clamp(Math.min(t - start, start + length - t) / 0.03, 0, 1);
    }

    private static long mix(long x) {
        x += 0x9E3779B97F4A7C15L;
        x = (x ^ x >>> 30) * 0xBF58476D1CE4E5B9L;
        x = (x ^ x >>> 27) * 0x94D049BB133111EBL;
        return x ^ x >>> 31;
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1p-53;
    }
}
