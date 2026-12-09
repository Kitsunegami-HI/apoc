package dev.apoc.fx.atmosphere;

/**
 * A strength on its way to a target: it leaves its value and speed of the moment and arrives at the target at rest,
 * {@code duration} ticks later (a cubic Hermite curve). Started from rest it is the usual smoothstep. A new target in
 * the middle carries the speed over, so a server that moves the target every few ticks (raid's local strength as a
 * player walks across a region border) gives one smooth motion, without a stop and a fresh start each time. Values stay
 * within 0–1.
 */
public record Ramp(float from, float velocity, float to, double start, float duration) {
    /** No change of strength takes fewer ticks than this (the photosensitivity rules' shortest fade). */
    public static final int MIN_TICKS = 6;

    /** Standing still at {@code value}. */
    public static Ramp at(float value) {
        return new Ramp(value, 0, clamp01(value), 0, 0);
    }

    /** The strength at {@code now} (ticks on the effect clock). */
    public float value(double now) {
        if (duration <= 0 || now >= start + duration) return to;
        if (now <= start) return from;
        double s = (now - start) / duration;
        double s2 = s * s, s3 = s2 * s;
        double v = (2 * s3 - 3 * s2 + 1) * from + (s3 - 2 * s2 + s) * duration * velocity + (-2 * s3 + 3 * s2) * to;
        return clamp01((float) v);
    }

    /** How fast it is changing at {@code now}, per tick. */
    public float speed(double now) {
        if (duration <= 0 || now >= start + duration || now < start) return 0;
        double s = (now - start) / duration;
        double s2 = s * s;
        double d = (6 * s2 - 6 * s) * from + (3 * s2 - 4 * s + 1) * duration * velocity + (-6 * s2 + 6 * s) * to;
        return (float) (d / duration);
    }

    /**
     * From where it is at {@code now} to {@code target} over {@code ticks} (at least {@link #MIN_TICKS}). The speed of
     * the moment carries over. Already heading for a target that is close, it arrives sooner rather than overshoot
     * (this curve passes its target once the carried speed times the duration is more than three times the gap); only
     * where even {@link #MIN_TICKS} is too long is the speed cut.
     */
    public Ramp toward(float target, int ticks, double now) {
        float t = clamp01(target);
        float v = value(now);
        float speed = speed(now);
        float gap = t - v;
        float d = Math.max(MIN_TICKS, ticks);
        if (gap != 0 && Math.signum(speed) == Math.signum(gap)) d = Math.max(MIN_TICKS, Math.min(d, 3 * gap / speed));
        float carried = speed * d;
        if (gap > 0 && carried > 0) carried = Math.min(carried, 3 * gap);
        else if (gap < 0 && carried < 0) carried = Math.max(carried, 3 * gap);
        return new Ramp(v, carried / d, t, now, d);
    }

    /**
     * This and {@code other} as one from {@code now}: their values and speeds added, on to this one's target, arriving
     * when the later of the two would (at least {@link #MIN_TICKS} from now).
     */
    public Ramp plus(Ramp other, double now) {
        float v = clamp01(value(now) + other.value(now));
        float s = speed(now) + other.speed(now);
        double end = Math.max(start + duration, other.start + other.duration);
        float left = (float) Math.max(MIN_TICKS, end - now);
        return new Ramp(v, s, to, now, left);
    }

    public boolean settled(double now) {
        return duration <= 0 || now >= start + duration;
    }

    /** Into 0–1; not a number counts as 0 (Math.clamp would pass it through). */
    private static float clamp01(float v) {
        return Float.isNaN(v) ? 0 : Math.clamp(v, 0, 1);
    }
}
