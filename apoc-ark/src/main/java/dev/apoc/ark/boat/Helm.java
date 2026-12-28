package dev.apoc.ark.boat;

/** How the boat answers whoever steers it: heavily. Arithmetic alone, one step a tick. */
final class Helm {
    /** Blocks a tick at full speed, ahead and astern: 8 and 3 a second. */
    static final double AHEAD = 8 / 20.0, ASTERN = 3 / 20.0;
    /** Degrees a tick: 20 a second. */
    static final double TURN = 20 / 20.0;
    /** Ticks to full speed, and from it to a stop with the engine off. */
    private static final double SPEEDS_UP = 60, RUNS_OUT = 100;
    /** Ticks to turning as fast as it does, and back. */
    private static final double SWINGS = 20;
    /** What the rudder does without way on her, of what it does at full speed. */
    private static final double RUDDER_AT_REST = 0.4;

    private Helm() {}

    /** The speed after {@code speed}, the engine going {@code ahead} (1), astern (-1) or not at all; {@code left} is what those who hold her leave her of her pace, from 0 to 1. */
    static double speed(double speed, int ahead, double left) {
        double want = ahead > 0 ? AHEAD : ahead < 0 ? -ASTERN : 0;
        // Against her way, the engine and the water both.
        double by = ahead == 0 ? AHEAD / RUNS_OUT : AHEAD / SPEEDS_UP + (want * speed < 0 ? AHEAD / RUNS_OUT : 0);
        double next = towards(speed, want, by), most = (speed < 0 ? ASTERN : AHEAD) * left;
        // Faster than they let her go she loses her way as she would with the engine against it.
        return Math.abs(next) <= most ? next : Math.signum(next) * Math.max(most, Math.abs(speed) - AHEAD / SPEEDS_UP - AHEAD / RUNS_OUT);
    }

    /** The turning after {@code turn}, the helm put to starboard (1), to port (-1) or midships. */
    static double turn(double turn, int starboard, double speed) {
        return towards(turn, starboard * TURN * (RUDDER_AT_REST + (1 - RUDDER_AT_REST) * Math.min(1, Math.abs(speed) / AHEAD)), TURN / SWINGS);
    }

    static double towards(double from, double to, double by) {
        return from + Math.clamp(to - from, -by, by);
    }
}
