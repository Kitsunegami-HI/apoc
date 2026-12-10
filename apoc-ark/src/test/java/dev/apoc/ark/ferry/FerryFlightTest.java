package dev.apoc.ark.ferry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FerryFlightTest {
    private static final FerryFlight COMING = FerryFlight.coming(1000, 1300);

    @Test
    void comesDownFastThenSlow() {
        assertEquals(FerryFlight.HEIGHT, COMING.at(1000).up(), 0.2);
        assertEquals(0, COMING.at(1300).up(), 1e-6);
        assertEquals(0, COMING.at(1300).on(), 1e-6);
        double last = Double.MAX_VALUE;
        for (int t = 1000; t <= 1300; t += 10) {
            assertTrue(COMING.at(t).up() < last, "it went up at " + t);
            last = COMING.at(t).up();
        }
        double first = COMING.at(1000).up() - COMING.at(1020).up(), end = COMING.at(1280).up();
        assertTrue(first > 10 * end, first + " blocks in the first second, " + end + " in the last");
    }

    @Test
    void sinksAndSettlesAndOpensItsDoors() {
        assertTrue(COMING.at(1304).up() < -0.1);
        assertEquals(0, COMING.at(1400).up(), 0.01);
        assertEquals(0, COMING.at(1300).doors(), 1e-6);
        assertEquals(1, COMING.at(1340).doors(), 1e-6);
        assertEquals(1, COMING.at(1300).legs(), 1e-6);
        assertFalse(COMING.gone(1_000_000));
    }

    @Test
    void shutsItsDoorsThenFliesOff() {
        FerryFlight leaving = COMING.leaving(1500, false);
        assertEquals(1, leaving.at(1500).doors(), 1e-6);
        assertEquals(0, leaving.at(1500 + FerryFlight.SHUTTING).doors(), 1e-6);
        assertEquals(0, leaving.at(1500 + FerryFlight.SHUTTING).up(), 0.01);
        FerryFlight.Pose late = leaving.at(1500 + FerryFlight.SHUTTING + FerryFlight.CLIMBING - 1);
        assertTrue(late.up() > FerryFlight.HEIGHT && late.on() > 20 && late.turned() == 0, late.toString());
        assertFalse(leaving.gone(1500 + FerryFlight.SHUTTING + FerryFlight.CLIMBING - 1));
        assertTrue(leaving.gone(1500 + FerryFlight.SHUTTING + FerryFlight.CLIMBING));
    }

    @Test
    void waitsWithItsDoorsShutUntilItLiftsOff() {
        FerryFlight leaving = COMING.leaving(1500, 1580L);
        FerryFlight.Pose waits = leaving.at(1500 + FerryFlight.SHUTTING), off = leaving.at(1580);
        assertEquals(0, waits.doors(), 1e-6);
        assertTrue(waits.thrust() < off.thrust(), waits + " then " + off);
        assertEquals(0, off.up(), 0.01);
        assertTrue(leaving.at(1600).up() > 0.5);
        assertTrue(leaving.gone(1580 + FerryFlight.CLIMBING) && !leaving.gone(1580 + FerryFlight.CLIMBING - 1));
    }

    @Test
    void keepsItsDoorsShutUntilItOpensThem() {
        FerryFlight shut = FerryFlight.shut(1000);
        assertEquals(0, shut.at(9000).doors(), 1e-6);
        assertEquals(0, shut.at(1000).up(), 1e-6);
        FerryFlight opening = shut.opening(1200).leaving(1320, false);
        assertEquals(0, opening.at(1200).doors(), 1e-6);
        assertEquals(1, opening.at(1260).doors(), 1e-6);
        assertEquals(0, opening.at(1320 + FerryFlight.SHUTTING).doors(), 1e-6);
    }

    @Test
    void turnsBackFromWhereItIs() {
        for (long at = 1000; at <= 1300; at += 25) {
            FerryFlight off = COMING.leaving(at, true);
            for (double t = at - 1; t < at + FerryFlight.SHUTTING + FerryFlight.CLIMBING; t += 0.5) {
                FerryFlight.Pose a = off.at(t), b = off.at(t + 0.5);
                assertTrue(Math.abs(a.up() - b.up()) < 1 && Math.abs(a.on() - b.on()) < 1 && b.up() > -0.5, "called off at " + at + ": " + a + " then " + b);
            }
            FerryFlight.Pose end = off.at(at + FerryFlight.SHUTTING + FerryFlight.CLIMBING);
            assertEquals(180, end.turned(), 0.01);
            assertTrue(end.up() > 50 && end.on() < -20, end.toString());
        }
    }

    @Test
    void oneThatWasThereAllAlongStands() {
        FerryFlight there = FerryFlight.coming(5000, 5000);
        FerryFlight.Pose pose = there.at(5000);
        assertEquals(0, pose.up(), 1e-6);
        assertEquals(0, pose.on(), 1e-6);
        assertEquals(1, pose.doors(), 1e-6);
    }
}
