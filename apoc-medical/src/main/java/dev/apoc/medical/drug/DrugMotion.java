package dev.apoc.medical.drug;

/**
 * The rhythm of a drug's use motion (#132), shared by what is drawn (first and third person, on the client) and what is
 * heard (on the server): everything goes by how far the use has got, so a use that takes longer (while downed) moves
 * and sounds slower, beat for beat. No client classes.
 */
public final class DrugMotion {
    private DrugMotion() {}

    /**
     * How far a use has got, 0–1: {@code duration} ticks in all, {@code remaining} of them left, {@code partial} of a
     * tick since the last.
     */
    public static float progress(int duration, int remaining, float partial) {
        if (duration <= 0) return 1;
        float used = duration - remaining + partial;
        return Math.max(0, Math.min(1, used / duration));
    }

    /** Where the motion is: its beat count so far, the whole part the beats done and the fraction the way into the next. */
    public static float cycle(Drug.Animation animation, float progress) {
        return animation.beats * Math.max(0, Math.min(1, progress));
    }

    /** How far into the current beat, 0–1. */
    public static float phase(Drug.Animation animation, float progress) {
        float c = cycle(animation, progress);
        return progress >= 1 ? 1 : c - (float) Math.floor(c);
    }

    /** 0 at the ends of a beat, 1 half way: a pull, a press, a reach and back. */
    public static float pulse(Drug.Animation animation, float progress) {
        float s = (float) Math.sin(Math.PI * phase(animation, progress));
        return s * s;
    }

    /** Smoothly from 0 to 1 as {@code x} goes from {@code from} to {@code to}. */
    public static float ease(float x, float from, float to) {
        float t = Math.max(0, Math.min(1, (x - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /**
     * Whether a beat's sound falls in the tick that took the use from {@code remaining + 1} ticks left to
     * {@code remaining}: each beat sounds once, at {@link Drug.Animation#soundAt} of the way through it.
     */
    public static boolean soundsNow(Drug.Animation animation, int duration, int remaining) {
        if (!animation.custom() || duration <= 0 || remaining < 0 || remaining >= duration) return false;
        // In whole ticks over the duration, so a beat that falls exactly on a tick is not lost to rounding.
        double now = (double) animation.beats * (duration - remaining) / duration - animation.soundAt;
        double before = (double) animation.beats * (duration - remaining - 1) / duration - animation.soundAt;
        return now >= 0 && Math.floor(now) > Math.floor(before);
    }
}
