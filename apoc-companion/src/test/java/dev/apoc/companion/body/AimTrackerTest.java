package dev.apoc.companion.body;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AimTrackerTest {
    @Test void turningAndReacquisitionTakeTime() {
        AimTracker a = new AimTracker();
        assertFalse(a.track(0, 1, 0, 0, 178, 0, 0));
        assertEquals(7, a.yaw());
        for (int i = 1; i < 9; i++) assertFalse(a.track(i, 1, 0, 0, 178, 0, 0));
        for (int i = 9; i <= 20; i++) a.track(i, 1, 0, 0, 178, 0, 0);
        assertTrue(a.error() < 1);
        assertFalse(a.track(25, 1, 178, 0, -179, 0, 0));
        assertFalse(a.track(26, 1, 178, 0, -179, 0, 0));
        assertTrue(a.track(27, 1, 178, 0, -179, 0, 0));
        assertFalse(a.track(28, 2, 178, 0, 0, 0, 0));
        assertTrue(a.error() > 150);
    }

    @Test void sustainedFireCapsAndRecovers() {
        AimTracker a = new AimTracker();
        for (int i = 0; i < 80; i++) {
            a.cool(i * 2);
            if (i == 0) assertEquals(1, a.multiplier());
            if (i == 2) assertEquals(1.14, a.multiplier(), 0.01);
            if (i == 9) assertEquals(1.63, a.multiplier(), 0.01);
            if (i == 19) assertEquals(2.03, a.multiplier(), 0.01);
            a.shot(i * 2, 0.12);
        }
        assertEquals(2.2, a.multiplier());
        a.cool(180);
        assertEquals(1, a.multiplier());
    }
}
