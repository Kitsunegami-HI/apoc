package dev.apoc.medical.drug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The drug onset curve: delay, rise, hold, fade. */
class CurveTest {
    private static final float EPS = 1e-6f;

    @Test
    void fourStages() {
        Drug.Curve curve = new Drug.Curve(10, 4, 5, 4);
        assertEquals(0, curve.strength(0), EPS);
        assertEquals(0, curve.strength(9), EPS);
        assertEquals(0.25f, curve.strength(10), EPS);
        assertEquals(1, curve.strength(13), EPS);
        assertEquals(14, curve.full());
        assertEquals(1, curve.strength(18), EPS);
        assertEquals(0.75f, curve.strength(19), EPS);
        assertEquals(0, curve.strength(22), EPS);
        assertEquals(23, curve.length());
    }

    @Test
    void indefiniteHoldsUntilTakenOff() {
        Drug.Curve curve = new Drug.Curve(0, 0, -1, 0);
        assertTrue(curve.indefinite());
        assertEquals(1, curve.strength(0), EPS);
        assertEquals(1, curve.strength(1_000_000), EPS);
        assertEquals(Integer.MAX_VALUE, curve.length());
    }

    @Test
    void instantIsFullAtOnceAndOver() {
        assertEquals(0, Drug.Curve.INSTANT.full());
        assertEquals(0, Drug.Curve.INSTANT.length());
    }
}
