package dev.apoc.ark.landing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BearingTest {
    @Test
    void tellsTheWayAndHowFar() {
        assertEquals(new Bearing(0, 100), Bearing.of(0, -100));
        assertEquals(new Bearing(1, 141), Bearing.of(100, -100));
        assertEquals(new Bearing(2, 100), Bearing.of(100, 0));
        assertEquals(new Bearing(4, 100), Bearing.of(0, 100));
        assertEquals(new Bearing(6, 100), Bearing.of(-100, 0));
        assertEquals(new Bearing(7, 50), Bearing.of(-30, -40));
    }

    /** The nearest of the eight: the line between north and north-east is at 22.5 degrees. */
    @Test
    void picksTheNearestWay() {
        assertEquals(0, Bearing.of(41, -100).way());
        assertEquals(1, Bearing.of(42, -100).way());
        assertEquals(0, Bearing.of(-41, -100).way());
        assertEquals(7, Bearing.of(-42, -100).way());
    }
}
