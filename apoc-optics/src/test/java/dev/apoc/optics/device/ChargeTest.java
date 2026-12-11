package dev.apoc.optics.device;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChargeTest {
    /** It is told as a share, rounded each time: the rounding must not add up. */
    @Test
    void itLastsExactlyItsMinutes() {
        for (int minutes : new int[] {1, 6, 7, 10, 12, 15, 20, 45}) {
            float charge = 1;
            for (int second = 5; second <= minutes * 60; second += 5) {
                charge = Charge.after(charge, minutes, 5);
                assertEquals(1 - second / (minutes * 60.0), charge, 1e-6, "after " + second + " seconds of " + minutes + " minutes");
            }
            assertEquals(0, charge);
            assertEquals(0, Charge.after(charge, minutes, 5));
        }
    }

    @Test
    void itIsToldInMinutes() {
        assertEquals(20, Charge.minutes(1, 20));
        assertEquals(20, Charge.minutes(0.96F, 20));
        assertEquals(10, Charge.minutes(0.5F, 20));
        assertEquals(1, Charge.minutes(1 / 240F, 20));
        assertEquals(0, Charge.minutes(0, 20));
    }
}
