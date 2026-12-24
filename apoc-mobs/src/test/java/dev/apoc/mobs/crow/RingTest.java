package dev.apoc.mobs.crow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Where the birds of a flock are: out of time and seed alone, inside the radius and the height, and never a carousel. */
class RingTest {
    private static final Ring RING = new Ring(28, 22, 6, 0.36F, 4711);
    private static final long LATE = 180_000_000L; // a world a hundred days old

    private static Ring.Bird at(Ring ring, int n, double time) {
        Ring.Bird b = new Ring.Bird();
        ring.place(n, time, 0, 0, b);
        return b;
    }

    @Test
    void theSameTwice() {
        for (int n = 0; n < 40; n++) {
            Ring.Bird a = at(RING, n, LATE + 0.37), b = at(new Ring(28, 22, 6, 0.36F, 4711), n, LATE + 0.37);
            assertTrue(a.x == b.x && a.y == b.y && a.z == b.z && a.yaw == b.yaw && a.bank == b.bank && a.wing == b.wing && a.glide == b.glide, "bird " + n);
            assertNotEquals(a.x, at(new Ring(28, 22, 6, 0.36F, 4712), n, LATE + 0.37).x, "another seed, the same bird " + n);
        }
    }

    @Test
    void insideTheRadiusAndTheHeight() {
        for (Ring ring : new Ring[] {RING, new Ring(40, 30, 8, 0.36F, 9), new Ring(12, 9, 3, 0.3F, -5), new Ring(60, 4, 0, 0.5F, 77)}) {
            double furthest = 0;
            for (int n = 0; n < 80; n++) for (double t = LATE; t < LATE + 6000; t += 37.3) {
                Ring.Bird b = at(ring, n, t);
                double out = Math.sqrt(b.x * b.x + b.z * b.z);
                furthest = Math.max(furthest, out);
                assertTrue(out <= ring.radius() + 1e-6, "bird " + n + " is " + out + " blocks out of " + ring.radius());
                assertTrue(Math.abs(b.y - ring.height()) <= ring.spread() + 1e-6, "bird " + n + " is at " + b.y);
            }
            assertTrue(furthest > 0.7 * ring.radius(), "none comes near the edge: " + furthest + " of " + ring.radius());
        }
    }

    /** They fly as birds fly: no faster, without a jump, where they look, leaning into the turn. */
    @Test
    void theyFlyAsBirdsDo() {
        double all = 0;
        int count = 0;
        for (int n = 0; n < 60; n++) {
            Ring.Bird was = at(RING, n, LATE);
            for (double t = LATE + 1; t < LATE + 3000; t++) {
                Ring.Bird b = at(RING, n, t);
                double dx = b.x - was.x, dy = b.y - was.y, dz = b.z - was.z, flat = Math.sqrt(dx * dx + dz * dz);
                assertTrue(flat < 1 && Math.abs(dy) < 0.25, "bird " + n + " goes " + flat + " and " + dy + " in a tick");
                double heads = Math.toDegrees(Math.atan2(dz, dx)) - 90, off = Math.abs(turn(heads - b.yaw));
                assertTrue(flat < 0.05 || off < 15, "bird " + n + " flies " + off + " degrees off its bill");
                double turns = turn(b.yaw - was.yaw);
                if (Math.abs(turns) > 1.5) assertEquals(Math.signum(turns), Math.signum(b.bank), "bird " + n + " leans out of its turn");
                all += flat;
                count++;
                was = b;
            }
        }
        assertEquals(0.36, all / count, 0.12, "their pace");
    }

    private static double turn(double degrees) {
        return ((degrees % 360) + 540) % 360 - 180;
    }

    /** Some go the other way, no two at one pace: what lay side by side has drifted apart. */
    @Test
    void notACarousel() {
        int left = 0, right = 0, beats = 0;
        double[] turned = new double[60];
        for (int n = 0; n < 60; n++) {
            Ring.Bird was = at(RING, n, LATE);
            for (double t = LATE + 2; t < LATE + 400; t += 2) {
                Ring.Bird b = at(RING, n, t);
                turned[n] += turn(b.yaw - was.yaw);
                if (b.glide < 0.5) beats++;
                was = b;
            }
            if (turned[n] < 0) left++;
            else right++;
        }
        assertTrue(Math.min(left, right) >= 4 && Math.min(left, right) <= 20, left + " to the left, " + right + " to the right");
        double least = Double.MAX_VALUE, most = 0;
        for (double d : turned) {
            least = Math.min(least, Math.abs(d));
            most = Math.max(most, Math.abs(d));
        }
        assertTrue(most > 1.6 * least, "all turn alike: " + least + " to " + most);
        double share = beats / (60 * 199.0);
        assertTrue(share > 0.2 && share < 0.65, "they beat their wings " + share + " of the time");
    }

    /** All there by day, gone at night one after the other and back in the morning; fewer in rain; one that stays stays. */
    @Test
    void goneAtNight() {
        assertEquals(60, there(6000, 0, false));
        assertEquals(0, there(18000, 0, false));
        assertEquals(60, there(18000, 0, true));
        assertEquals(60, there(1000 + 24000 * 9, 0, false));
        int dusk = there(12850, 0, false), dawn = there(23500, 0, false);
        assertTrue(dusk > 5 && dusk < 55 && dawn > 5 && dawn < 55, dusk + " at dusk, " + dawn + " at dawn");
        int rain = there(6000, 1, false);
        assertTrue(rain > 10 && rain < 45, rain + " in the rain");
        // It goes down, it is not put out.
        Ring.Bird b = new Ring.Bird();
        RING.place(3, LATE, 0, 0.9F, b);
        assertTrue(b.y < 10, "nearly gone it is still at " + b.y);
    }

    private static int there(long time, float rain, boolean always) {
        int there = 0;
        for (int n = 0; n < 60; n++) if (Ring.gone(4711, n, time, rain, always) < 1) there++;
        return there;
    }

    /** Burst apart by a shot they are further out and higher, and it comes on without a jump. */
    @Test
    void burstApart() {
        double calm = 0, wild = 0;
        Ring.Bird b = new Ring.Bird();
        for (int n = 0; n < 60; n++) {
            RING.place(n, LATE, 0, 0, b);
            calm += Math.hypot(b.x, b.z);
            double x = b.x, z = b.z;
            RING.place(n, LATE, 0.02F, 0, b);
            assertTrue(Math.hypot(b.x - x, b.z - z) < 1, "bird " + n + " jumps");
            RING.place(n, LATE, 1, 0, b);
            wild += Math.hypot(b.x, b.z);
            assertTrue(b.y > 22 && b.glide == 0, "frightened bird " + n + " sails, or is low: " + b.y);
        }
        assertTrue(wild > 1.4 * calm, "a shot moves them from " + calm / 60 + " to " + wild / 60);
    }
}
