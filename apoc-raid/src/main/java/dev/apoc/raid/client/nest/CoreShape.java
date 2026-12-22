package dev.apoc.raid.client.nest;

/**
 * A nest's core in voxels, a sixteenth of a block each: a lumpy mass of flesh with glowing veins over it, roots that crawl
 * out over the floor from under it, and at its front (+Z) a slit with an eye in it, which is a shape of its own so that it
 * can turn. Made from fixed seeds: each core is the same one, turned its own way. Two blocks across; bigger and smaller
 * ones are drawn scaled.
 *
 * <p>A cell is its colour's place in the first row of {@code textures/entity/nest_core.png} (drawn by {@code
 * tools/art/apoc_art/nest.py}).
 */
final class CoreShape {
    static final byte EMPTY = 0, FLESH = 1, GLOW = 6, SCLERA = 11, IRIS = 12, IRIS_DARK = 13, PUPIL = 14;
    /** How many blocks across the mass is. */
    static final float ACROSS = 2;
    private static final int ROOTS = 7, ROOT_LENGTH = 30;

    /** How wide and deep, and how high, in voxels. */
    final int n, h;
    final byte[] cells;
    /** Where the eye's middle is, and how big it is. */
    float eyeX, eyeY, eyeZ, eyeRadius;

    CoreShape(int n, int h) {
        this.n = n;
        this.h = h;
        cells = new byte[n * h * n];
    }

    static boolean glows(byte c) {
        return c >= GLOW && c < GLOW + 5 || c == IRIS || c == IRIS_DARK;
    }

    byte get(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < n && y < h && z < n ? cells[(y * n + z) * n + x] : EMPTY;
    }

    void set(int x, int y, int z, int c) {
        if (x >= 0 && y >= 0 && z >= 0 && x < n && y < h && z < n) cells[(y * n + z) * n + x] = (byte) c;
    }

    // ---- Noise.

    static double hash(int x, int y, int z, int seed) {
        long v = x * 374761393L + y * 668265263L + z * 2147483647L + seed * 144665L;
        v = (v ^ (v >> 13)) * 1274126177L;
        return ((v ^ (v >> 16)) & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    static double noise(double x, double y, double z, double cell, int seed) {
        x /= cell;
        y /= cell;
        z /= cell;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double tx = smooth(x - x0), ty = smooth(y - y0), tz = smooth(z - z0), v = 0;
        for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 2; dy++) for (int dz = 0; dz < 2; dz++) {
            v += (dx == 0 ? 1 - tx : tx) * (dy == 0 ? 1 - ty : ty) * (dz == 0 ? 1 - tz : tz) * hash(x0 + dx, y0 + dy, z0 + dz, seed);
        }
        return v;
    }

    // ---- The mass.

    static CoreShape flesh() {
        int body = Math.round(ACROSS * 16);
        double r = body / 2.0 * 0.95, cy = r * 0.85;
        int start = (int) Math.round(r * 0.6), n = 2 * (start + ROOT_LENGTH + 3) + 2;
        CoreShape s = new CoreShape(n, body + 3);
        double c = n / 2.0;
        int lo = (int) Math.floor(c - r * 1.3), hi = (int) Math.ceil(c + r * 1.3);
        for (int x = lo; x <= hi; x++) for (int y = 0; y < s.h; y++) for (int z = lo; z <= hi; z++) {
            double dx = x + 0.5 - c, dy = (y + 0.5 - cy) * 1.1, dz = z + 0.5 - c, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > r + (noise(x, y, z, r / 2, 1) - 0.5) * r * 0.5) continue;
            double vein = Math.abs(noise(x, y, z, r / 3, 2) - 0.5);
            int shade = (int) Math.clamp(noise(x, y, z, 3, 3) * 5, 0, 4);
            s.set(x, y, z, vein < 0.035 && d > r * 0.6 ? GLOW + (vein < 0.015 ? 3 : 2) : FLESH + shade);
        }
        s.roots(c, start);
        s.slit(c, cy, r);
        return s;
    }

    /** Roots along the floor: thick and two high by the mass, thinner further out. */
    private void roots(double c, int start) {
        for (int k = 0; k < ROOTS; k++) {
            double a = k * Math.PI * 2 / ROOTS + hash(k, 0, 0, 4) * 0.8, x = c + Math.cos(a) * start, z = c + Math.sin(a) * start;
            for (int i = 0; i < ROOT_LENGTH; i++) {
                a += (hash(k, i, 1, 4) - 0.5) * 0.5;
                x += Math.cos(a);
                z += Math.sin(a);
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z), ox = (int) Math.round(-Math.sin(a)), oz = (int) Math.round(Math.cos(a));
                double t = i / (double) ROOT_LENGTH;
                boolean glow = i % 4 == 0;
                set(bx, 0, bz, glow ? GLOW + 2 : FLESH + 3);
                if (t < 0.55) set(bx, 1, bz, glow ? GLOW + 1 : FLESH + 2);
                if (t < 0.7) set(bx + ox, 0, bz + oz, FLESH + 2);
                if (t < 0.4) set(bx - ox, 0, bz - oz, FLESH + 3);
            }
        }
    }

    /** The slit at the front, its rim alight here and there, and in it the eye's place. */
    private void slit(double c, double cy, double r) {
        double ey = cy + r * 0.08, ez = c + r * 0.35;
        int lo = (int) Math.floor(c - r * 1.3), hi = (int) Math.ceil(c + r * 1.3);
        for (int x = lo; x <= hi; x++) for (int y = 0; y < h; y++) for (int z = lo; z <= hi; z++) {
            double side = Math.abs(x + 0.5 - c), up = Math.abs(y + 0.5 - ey);
            if (z + 0.5 - ez >= -r * 0.2 && side < r * 0.55 && up < r * 0.32 * (1 - side / (r * 0.55))) set(x, y, z, EMPTY);
        }
        for (int x = lo; x <= hi; x++) for (int y = 0; y < h; y++) for (int z = lo; z <= hi; z++) {
            byte v = get(x, y, z);
            if (v == EMPTY || glows(v)) continue;
            double dx = x + 0.5 - c, dy = y + 0.5 - ey, dz = z + 0.5 - ez;
            if (dx * dx + dy * dy + dz * dz > r * r * 0.25 || hash(x, y, z, 21) >= 0.6) continue;
            if (get(x + 1, y, z) == EMPTY || get(x - 1, y, z) == EMPTY || get(x, y + 1, z) == EMPTY || get(x, y, z + 1) == EMPTY) set(x, y, z, GLOW + 3);
        }
        eyeX = (float) c;
        eyeY = (float) cy;
        eyeZ = (float) (c + r * 0.15);
        eyeRadius = (float) (r * 0.55);
    }

    /** The eye: a ball about its box's middle, its pupil, an upright slit, towards +Z; a little blood in the white. */
    static CoreShape eyeball(float radius) {
        int m = (int) Math.ceil(radius) * 2 + 2;
        CoreShape s = new CoreShape(m, m);
        double c = m / 2.0;
        for (int x = 0; x < m; x++) for (int y = 0; y < m; y++) for (int z = 0; z < m; z++) {
            double dx = x + 0.5 - c, dy = y + 0.5 - c, dz = z + 0.5 - c, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > radius) continue;
            double facing = dz / Math.max(d, 1e-6);
            int colour = SCLERA;
            if (facing > 0.55) {
                colour = Math.abs(dx / radius) < 0.09 && Math.abs(dy / radius) < 0.42 ? PUPIL : facing > 0.8 ? IRIS : IRIS_DARK;
            } else if (facing > 0.45) {
                colour = IRIS_DARK;
            } else if (hash(x, y, z, 9) < 0.08) {
                colour = GLOW + 1;
            }
            s.set(x, y, z, colour);
        }
        return s;
    }

    /** The same, coarser, for further off: each two by two by two voxels as one, of the first colour in them. */
    CoreShape half() {
        CoreShape s = new CoreShape((n + 1) / 2, (h + 1) / 2);
        for (int x = 0; x < s.n; x++) for (int y = 0; y < s.h; y++) for (int z = 0; z < s.n; z++) {
            byte pick = EMPTY;
            for (int k = 0; k < 8 && pick == EMPTY; k++) pick = get(2 * x + (k & 1), 2 * y + (k >> 1 & 1), 2 * z + (k >> 2 & 1));
            s.set(x, y, z, pick);
        }
        return s;
    }
}
