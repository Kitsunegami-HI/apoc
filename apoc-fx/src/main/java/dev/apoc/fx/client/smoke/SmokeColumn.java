package dev.apoc.fx.client.smoke;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A tall column of smoke, rising from a point on the ground and leaning with the wind: a mark seen from hundreds of blocks
 * away. What it is at a given age is worked out here, the same on client and server; the shader ({@code smoke_column})
 * draws it.
 *
 * @param base   where it comes out of the ground
 * @param height how high it reaches, in blocks
 * @param radius how wide it is at the top, in blocks
 * @param color  {@code 0xRRGGBB}
 * @param seed   sets one column's billows apart from another's
 */
public record SmokeColumn(Vec3 base, float height, float radius, int color, float seed) {
    public static final float MIN_HEIGHT = 4, MAX_HEIGHT = 160, MIN_RADIUS = 0.5f, MAX_RADIUS = 16;
    /** Columns are drawn to {@link #FAR} blocks away, across; from {@link #NEAR} on they fade. */
    public static final float NEAR = 560, FAR = 768;
    /** How fast the smoke rises, in blocks a second. */
    public static final float RISE = 2.6f;
    /** How long it takes to reach its height, and, once put out, to drift away. */
    public static final int GROW_TICKS = 240, END_TICKS = 200;
    /** Blocks it leans sideways for each block up. */
    static final float LEAN = 0.16f;
    /** Ticks for the wind to go round once. */
    private static final long WIND_TICKS = 72_000;

    /**
     * How much of a column there is.
     *
     * @param bottom blocks above the ground its lower end is: 0 while it burns, rising once it is put out
     * @param top    blocks above the ground its upper end is
     * @param thick  how thick it is, 0–1
     */
    public record State(float bottom, float top, float thick) {
        public static final State NONE = new State(0, 0, 0);

        public boolean any() {
            return thick > 1.0e-3f && top > bottom;
        }
    }

    /**
     * What there is of it {@code age} ticks after it was lit and {@code ended} ticks after it was put out (negative while it
     * burns). It shoots up at first and slows down towards its height; put out, it comes off the ground, rises, and thins.
     */
    public State state(double age, double ended) {
        if (age < 0 || ended >= END_TICKS) return State.NONE;
        double left = 1 - Mth.clamp(age / GROW_TICKS, 0, 1);
        float top = (float) (height * (1 - left * left));
        if (ended < 0) return new State(0, top, smooth(age / 20));
        double gone = ended / END_TICKS;
        return new State((float) Math.min(ended / 20 * RISE, height), top, smooth(age / 20) * (1 - smooth(gone)));
    }

    /** How wide it is where it comes out of the ground. */
    public float foot() {
        return 0.35f + radius * 0.11f;
    }

    /** How strongly it is seen from {@code across} blocks away, height left out. */
    public static float seen(double across) {
        if (!(across < FAR)) return 0;
        return (float) Mth.clamp((FAR - across) / (FAR - NEAR), 0, 1);
    }

    /** How far {@code from} is from it, across. */
    public double across(Vec3 from) {
        return Math.sqrt(Mth.square(from.x - base.x) + Mth.square(from.z - base.z));
    }

    /** Which way every column leans at {@code gameTime}, in radians: the wind goes round slowly, the same for everyone. */
    public static double wind(double gameTime) {
        return (gameTime % WIND_TICKS) / WIND_TICKS * 2 * Math.PI;
    }

    /** Whether all its numbers are ones that can be drawn. */
    public boolean sound() {
        return Double.isFinite(base.x) && Double.isFinite(base.y) && Double.isFinite(base.z) && Float.isFinite(seed)
                && height >= MIN_HEIGHT && height <= MAX_HEIGHT && radius >= MIN_RADIUS && radius <= MAX_RADIUS;
    }

    private static float smooth(double x) {
        float c = (float) Mth.clamp(x, 0, 1);
        return c * c * (3 - 2 * c);
    }
}
