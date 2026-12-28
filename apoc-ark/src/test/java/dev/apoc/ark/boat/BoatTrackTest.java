package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import java.util.function.DoubleSupplier;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/** What those aboard see of the boat's way, by how the server and the line are. Client ticks are even, 20 a second. */
class BoatTrackTest {
    /** Under way at 8 blocks/s, turning 20 degrees/s to and fro. */
    private static BoatPose sails(int tick) {
        double yaw = 57.3 * 0.35 * Math.sin(tick * 0.05);
        double x = 0, z = tick * 0.4;
        return new BoatPose(x + 3 * Math.sin(tick * 0.02), 62.9 + 0.03 * Math.sin(tick * 0.065), z, yaw);
    }

    /** The slowest and the fastest it went in a tick, the most its speed changed from one tick to the next, in blocks; how often it was drawn past the last word; how far behind that at the end. */
    private record Seen(double slowest, double fastest, double jolt, int past, double behind) {}

    /** When the server's ticks are, in seconds. */
    private static double[] even(double perSecond) {
        double[] at = new double[(int) (60 * perSecond)];
        Arrays.setAll(at, i -> i / perSecond);
        return at;
    }

    /** 20 a second, but for one pause; made up for after it, all at once, as the server does up to two seconds, or not. */
    private static double[] stalled(double seconds, boolean madeUp) {
        double[] at = even(20);
        for (int i = 400; i < at.length; i++) at[i] = madeUp ? Math.max(at[i], 20 + seconds) : at[i] + seconds;
        return at;
    }

    private static Seen draw(String what, double[] ticks, DoubleSupplier line, IntFunction<BoatPose> way) {
        double[] comes = new double[ticks.length];
        for (int i = 0; i < ticks.length; i++) comes[i] = Math.max(i == 0 ? 0 : comes[i - 1], ticks[i] + line.getAsDouble());
        BoatTrack track = new BoatTrack();
        BoatPose last = null;
        double slowest = 99, fastest = 0, jolt = 0, speed = -1;
        int next = 0, past = 0;
        for (int tick = 0; tick < 1150; tick++) {
            while (next < comes.length && comes[next] <= tick * 0.05) track.mark(next + 1, way.apply(++next));
            if (track.empty()) continue;
            BoatPose now = track.next(p -> true);
            // It takes the first five seconds to know the line.
            if (tick > 100) {
                double v = Math.hypot(now.x() - last.x(), now.z() - last.z());
                slowest = Math.min(slowest, v);
                fastest = Math.max(fastest, v);
                if (speed >= 0) jolt = Math.max(jolt, Math.abs(v - speed));
                speed = v;
                if (track.behind() < 0) past++;
            }
            last = now;
        }
        System.out.printf("%s: %.2f to %.2f blocks a tick, changes by at most %.3f; drawn past the last word in %d ticks; %.1f behind at the end%n", what, slowest, fastest, jolt, past, track.behind());
        return new Seen(slowest, fastest, jolt, past, track.behind());
    }

    @Test
    void goesEvenlyAtTheServersPace() {
        for (double perSecond : new double[] {20, 19, 18, 15, 10}) {
            Seen seen = draw(perSecond + " a second", even(perSecond), () -> 0, BoatTrackTest::sails);
            double even = 0.4 * perSecond / 20;
            assertEquals(0, seen.past(), "guessed at " + perSecond);
            assertTrue(seen.slowest() > even * 0.9 && seen.fastest() < even * 1.12, "uneven at " + perSecond + ": " + seen);
            assertTrue(seen.jolt() < 0.02 && seen.behind() < 2, "at " + perSecond + ": " + seen);
        }
    }

    @Test
    void goesEvenlyOnABadLine() {
        for (double perSecond : new double[] {20, 15}) {
            Random random = new Random(1);
            Seen seen = draw(perSecond + " a second, 150 +- 50 ms", even(perSecond), () -> 0.1 + 0.1 * random.nextDouble(), BoatTrackTest::sails);
            double even = 0.4 * perSecond / 20;
            assertEquals(0, seen.past());
            assertTrue(seen.slowest() > even * 0.85 && seen.fastest() < even * 1.17 && seen.jolt() < 0.03 && seen.behind() < 4, seen.toString());
        }
    }

    @Test
    void glidesOverAStall() {
        for (double seconds : new double[] {0.5, 1, 2}) {
            for (boolean madeUp : new boolean[] {true, false}) {
                Seen seen = draw("a stall of " + seconds + (madeUp ? " s, made up for" : " s, lost"), stalled(seconds, madeUp), () -> 0, BoatTrackTest::sails);
                assertTrue(seen.slowest() > (seconds > 1 ? 0.05 : 0.15), "it stood: " + seen);
                assertTrue(seen.fastest() < 0.65 && seen.jolt() < 0.05, "it leapt: " + seen);
                assertTrue(seen.behind() < 2, "it stayed behind: " + seen);
            }
        }
    }

    /** The boat ran into something while nothing was heard of it: it has gone too far here, and comes back without a leap. */
    @Test
    void comesBackFromAGuess() {
        IntFunction<BoatPose> stops = tick -> new BoatPose(0, 0, Math.min(tick, 405) * 0.4, 0);
        BoatTrack track = new BoatTrack();
        double z = 0, most = 0;
        for (int tick = 1; tick < 520; tick++) {
            if (tick <= 400 || tick > 420) track.mark(tick, stops.apply(tick));
            if (tick == 421) for (int i = 401; i < 421; i++) track.mark(i, stops.apply(i));
            double now = track.next(p -> true).z();
            if (tick > 20) most = Math.max(most, Math.abs(now - z));
            z = now;
        }
        assertTrue(most < 0.7, "leapt by " + most);
        assertEquals(405 * 0.4, z, 0.05);
    }

    /** Where it would be drawn on into something it waits instead. */
    @Test
    void isNotDrawnIntoThings() {
        BoatTrack track = new BoatTrack();
        for (int tick = 1; tick <= 100; tick++) {
            track.mark(tick, new BoatPose(0, 0, tick * 0.4, 0));
            track.next(p -> true);
        }
        double z = 0;
        for (int tick = 0; tick < 20; tick++) z = track.next(p -> p.z() < 41).z();
        assertTrue(z < 41 && z > 40, "at " + z);
    }

    /** After it has lain still, and nothing was said of it, it sets off with the first word. */
    @Test
    void setsOffAtOnceAfterARest() {
        BoatTrack track = new BoatTrack();
        track.mark(1, new BoatPose(0, 0, 0, 0));
        for (int i = 0; i < 100; i++) track.next(p -> true);
        for (int i = 0; i < 10; i++) {
            if (i == 0) track.mark(500, new BoatPose(0, 0, 0, 0));
            track.mark(501 + i, new BoatPose(0, 0, (i + 1) * 0.4, 0));
            double z = track.next(p -> true).z();
            assertTrue(z >= i * 0.4 - 0.3 && z <= (i + 1) * 0.4, "after " + i + " ticks at " + z);
        }
    }
}
