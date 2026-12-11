package dev.apoc.optics.device;

/** How long a battery lasts. Its charge is told as a share of a full one: 1 is full, 0 dead. */
public final class Charge {
    private Charge() {}

    /** What is left of {@code charge} after so many seconds, of a battery that lasts {@code minutes}. */
    public static float after(float charge, int minutes, int seconds) {
        int full = minutes * 60;
        return Math.max(0, Math.round(charge * full) - seconds) / (float) full;
    }

    /** How many minutes it will do yet, the last one of them counted whole. */
    public static int minutes(float charge, int minutes) {
        return (int) Math.ceil(charge * minutes - 1e-4);
    }
}
