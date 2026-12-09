package dev.apoc.ui.client;

/**
 * A number that eases to new values over time instead of jumping (ease-out cubic): a balance counting up, a bar
 * filling. Times are milliseconds from any clock ({@code Util.getMillis()} in the game).
 */
public final class Transition {
    private double from;
    private double to;
    private long start;
    private int duration;

    public Transition(double value) {
        from = to = value;
    }

    /** Starts easing from where it is now to {@code target}. */
    public void set(double target, long now, int durationMs) {
        if (target == to) return;
        from = value(now);
        to = target;
        start = now;
        duration = Math.max(0, durationMs);
    }

    /** Goes to {@code value} at once. */
    public void jump(double value) {
        from = to = value;
        duration = 0;
    }

    public double target() {
        return to;
    }

    public double value(long now) {
        if (duration == 0 || now >= start + duration) return to;
        if (now <= start) return from;
        double t = (now - start) / (double) duration;
        double eased = 1 - Math.pow(1 - t, 3);
        return from + (to - from) * eased;
    }

    public boolean running(long now) {
        return duration > 0 && now < start + duration;
    }

    /** +1 while rising, -1 while falling, 0 when still. */
    public int direction(long now) {
        return running(now) ? Double.compare(to, from) : 0;
    }
}
