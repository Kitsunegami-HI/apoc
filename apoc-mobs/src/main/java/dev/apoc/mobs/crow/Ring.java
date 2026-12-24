package dev.apoc.mobs.crow;

import net.minecraft.util.Mth;

/**
 * Where the birds of a flock are: out of the time and the seed alone, so that it is the same for everybody and nothing has
 * to be sent. Each has a circle of its own, about a middle that wanders, at its own height and pace; a few go round the
 * other way, one now and then breaks out and comes back, and the whole of it draws together and apart.
 *
 * @param height over the marker, in blocks, of the middle of the ring
 * @param radius no bird is further out than this
 * @param spread no bird is further over or under {@code height} than this
 * @param speed  blocks a tick, about
 */
public record Ring(float height, float radius, float spread, float speed, int seed) {
    /** At what time of day they leave, one after the other, and when they come back; how long one takes to go down or come up. */
    static final int DUSK = 12200, DAWN = 22900, WINDOW = 1100, SINKS = 170;
    /** At most so many of them are down while it rains. */
    private static final float WET = 0.55F;
    /** Beats of the wings: radians a tick. */
    private static final double BEAT = Mth.TWO_PI * 4.1 / 20;

    /** One bird at one moment, from the marker. The same object is filled for each. */
    public static final class Bird {
        public double x, y, z;
        /** As an entity's, in degrees; how far it leans to its right, in radians; how steep it climbs, in degrees. */
        public float yaw, bank, climb;
        public float wing, glide;
    }

    /** What there is of a bird: 0 it circles, 1 it has gone down and is not to be seen. */
    public static float gone(int seed, int bird, long dayTime, float rain, boolean always) {
        float gone = 0;
        if (!always) {
            float hour = Math.floorMod(dayTime, 24000L), own = chance(seed, bird, 20) * WINDOW;
            float left = (hour - DUSK - own) / SINKS, back = (hour - DAWN - own) / SINKS;
            gone = Math.min(Mth.clamp(left, 0, 1), 1 - Mth.clamp(back, 0, 1));
        }
        return Math.max(gone, Mth.clamp((rain * WET - chance(seed, bird, 21)) / 0.06F, 0, 1));
    }

    /**
     * Puts bird {@code n} where it is at {@code time} (ticks).
     *
     * @param fright how far a shot has burst them apart, 0 to 1
     * @param gone   {@link #gone}
     */
    public void place(int n, double time, float fright, float gone, Bird out) {
        double[] at = new double[3];
        where(n, time - 1.5, fright, gone, at);
        double x0 = at[0], y0 = at[1], z0 = at[2];
        where(n, time + 1.5, fright, gone, at);
        double x2 = at[0], y2 = at[1], z2 = at[2];
        where(n, time, fright, gone, at);
        out.x = at[0];
        out.y = at[1];
        out.z = at[2];
        double before = Math.atan2(z0 - at[2], x0 - at[0]) + Math.PI, after = Math.atan2(z2 - at[2], x2 - at[0]);
        double turn = Mth.wrapDegrees((after - before) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD / 1.5;
        double dx = x2 - x0, dz = z2 - z0, flat = Math.sqrt(dx * dx + dz * dz);
        out.yaw = (float) (Math.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
        out.bank = (float) Mth.clamp(turn * 14, -0.95, 0.95);
        out.climb = (float) Mth.clamp(Math.atan2(y2 - y0, flat) * Mth.RAD_TO_DEG, -40, 40);
        // A few beats, then it sails; frightened it beats all the time, and as it climbs more.
        double cycle = 64 + 90 * chance(seed, n, 10), in = Mth.frac(time / cycle + chance(seed, n, 11));
        double share = Mth.clamp(0.36 + out.climb * 0.03 + 0.3 * (chance(seed, n, 12) - 0.5), 0.12, 0.95);
        double soft = 4 / cycle;
        double sails = Mth.clamp((in - share) / soft, 0, 1) * Mth.clamp((1 - in) / soft, 0, 1);
        out.glide = (float) (sails * (1 - fright));
        out.wing = (float) ((time * BEAT * (0.92 + 0.16 * chance(seed, n, 13)) + chance(seed, n, 14) * Mth.TWO_PI) % Mth.TWO_PI);
    }

    /** The place alone. */
    private void where(int n, double time, float fright, float gone, double[] out) {
        // The middle of them all wanders, and each keeps its own middle a little off it.
        double mx = 0.07 * wave(time, 1710, chance(seed, -1, 0)) + 0.02 * wave(time, 610, chance(seed, -1, 1));
        double mz = 0.07 * wave(time, 2270, chance(seed, -1, 2)) + 0.02 * wave(time, 730, chance(seed, -1, 3));
        // (No circle so small that one would spin on it.) The smaller it is the further off the middle it may lie: so they fill
        // the whole of the ring and do not go round a hole.
        double wide = Mth.lerp(chance(seed, n, 2), Mth.clamp(6 / radius, 0.2, 0.5), 0.54);
        double own = chance(seed, n, 0) * Mth.TWO_PI + time / 5200, off = Math.sqrt(chance(seed, n, 1)) * (0.58 - wide);
        mx += off * Math.cos(own);
        mz += off * Math.sin(own);
        // They draw together and apart, each a little against the rest.
        double r = wide * (1 + 0.1 * wave(time, 830, chance(seed, -1, 4)) + 0.07 * wave(time, 330 + 260 * chance(seed, n, 3), chance(seed, n, 4)));
        // Now and then one is off on its own, out to the edge, and comes back.
        double period = 1100 + 1500 * chance(seed, n, 5), when = Mth.frac(time / period + chance(seed, n, 6)) / 0.16;
        double out1 = when < 1 ? Math.sin(when * Math.PI) : 0;
        out1 *= out1;
        r += out1 * Math.max(0, Math.min(0.8 * wide, 0.8 - off - 1.17 * wide));
        double pace = speed * (0.82 + 0.4 * chance(seed, n, 7)), round = chance(seed, n, 8) < 0.17 ? -1 : 1;
        if (chance(seed, -1, 5) < 0.5) round = -round;
        double angle = chance(seed, n, 9) * Mth.TWO_PI + round * (time * pace / (wide * radius) + 0.3 * wave(time, 190 + 170 * chance(seed, n, 15), chance(seed, n, 16)) + 0.8 * fright);
        // Not a circle quite: longer one way, and that way turns.
        double lean = chance(seed, -1, 6) * Mth.TWO_PI + time / 3900, c = Math.cos(angle) * 1.06, s = Math.sin(angle) * 0.86;
        double far = radius * r * (1 + fright * (0.55 + 0.7 * chance(seed, n, 17))) * (1 + 0.25 * gone);
        out[0] = radius * mx + far * (c * Math.cos(lean) - s * Math.sin(lean));
        out[2] = radius * mz + far * (c * Math.sin(lean) + s * Math.cos(lean));
        double layer = 0.68 * (2 * chance(seed, n, 18) - 1) + 0.2 * wave(time, 270 + 240 * chance(seed, n, 19), chance(seed, n, 22)) + 0.12 * wave(time, 1130, chance(seed, -1, 7));
        double y = height + spread * layer + fright * (3 + 7 * chance(seed, n, 23));
        // Down to the roofs and trees, and into them.
        out[1] = y * (1 - gone * gone) - 4 * gone;
    }

    private static double wave(double time, double period, double phase) {
        return Math.sin((time / period + phase) * Mth.TWO_PI);
    }

    /** 0 to 1: one of a bird's own numbers. */
    static float chance(int seed, int bird, int which) {
        long x = seed * 0x9E3779B97F4A7C15L + bird * 0xC2B2AE3D27D4EB4FL + which * 0x165667B19E3779F9L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return ((x ^ (x >>> 31)) & 0xFFFFFF) / (float) 0x1000000;
    }
}
