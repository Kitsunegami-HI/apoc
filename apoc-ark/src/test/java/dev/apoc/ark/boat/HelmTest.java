package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HelmTest {
    private static double after(int ticks, double from, int ahead) {
        double speed = from;
        for (int i = 0; i < ticks; i++) speed = Helm.speed(speed, ahead);
        return speed;
    }

    @Test
    void takesThreeSecondsToEightBlocksASecond() {
        assertEquals(8, after(61, 0, 1) * 20, 1e-6);
        assertTrue(after(50, 0, 1) * 20 < 7);
        assertEquals(-3, after(200, 0, -1) * 20, 1e-6);
    }

    @Test
    void runsOutByItselfAndStopsSoonerAstern() {
        assertEquals(0, after(100, Helm.AHEAD, 0), 1e-9);
        assertTrue(after(60, Helm.AHEAD, 0) > 0.1);
        assertTrue(after(40, Helm.AHEAD, -1) <= 0);
    }

    @Test
    void turnsNoFasterThanTwentyDegreesASecond() {
        double turn = 0, slow = 0;
        for (int i = 0; i < 100; i++) {
            turn = Helm.turn(turn, 1, Helm.AHEAD);
            slow = Helm.turn(slow, -1, 0);
        }
        assertEquals(20, turn * 20, 1e-6);
        assertEquals(-8, slow * 20, 1e-6);
    }
}
