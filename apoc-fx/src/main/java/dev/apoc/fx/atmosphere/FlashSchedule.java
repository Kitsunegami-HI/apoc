package dev.apoc.fx.atmosphere;

import java.util.function.DoubleSupplier;

/**
 * When an atmosphere's flashes come, held to the photosensitivity rules: each fades in over {@link #IN} ticks and out
 * over {@link #OUT} (at least six each), two never start less than {@link #MIN_GAP} ticks apart (so no second has more
 * than one swing from dark to light and back, under the limit of three), and with vanilla's "hide lightning flashes" on
 * there are none. Within that they come at random, {@code rate} a tick on average.
 */
public final class FlashSchedule {
    public static final int IN = 6, OUT = 10, MIN_GAP = 20;
    /** The most a flash may lift the picture. */
    public static final float MAX_BRIGHTNESS = 0.6f;

    private long lastStart = Long.MIN_VALUE / 2;

    /**
     * Called once a tick: maybe starts a flash. {@code rate} is the chance per tick; {@code random} gives 0–1.
     * Returns whether one started.
     */
    public boolean tick(long tick, double rate, boolean allowed, DoubleSupplier random) {
        if (!allowed || rate <= 0 || tick - lastStart < MIN_GAP) return false;
        if (random.getAsDouble() >= rate) return false;
        lastStart = tick;
        return true;
    }

    /** How much of a flash shows at {@code now} (ticks, with the frame's fraction): 0–1, eased in and out. */
    public float amount(double now) {
        double t = now - lastStart;
        if (t < 0 || t >= IN + OUT) return 0;
        if (t < IN) return smooth((float) (t / IN));
        return smooth((float) (1 - (t - IN) / OUT));
    }

    /** Forgets the last flash (a new world). */
    public void reset() {
        lastStart = Long.MIN_VALUE / 2;
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
