package dev.apoc.facility.radiation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FlareTest {
    @Test
    void itRisesStaysAndFallsAndBeginsAgain() {
        Flare flare = new Flare(100, 10, 40, 20, 24);
        assertEquals(170, flare.round());
        for (long round : new long[] {0, 170, 170_000_000_000L}) {
            assertEquals(0, flare.share(round));
            assertEquals(0, flare.share(round + 100));
            assertEquals(0.5, flare.share(round + 105));
            assertEquals(1, flare.share(round + 110));
            assertEquals(1, flare.share(round + 150));
            assertEquals(0.25, flare.share(round + 165));
        }
    }

    @Test
    void whatLastsNoTimeIsPassedOver() {
        assertEquals(1, new Flare(0, 0, 5, 0, 24).share(3));
        assertEquals(1, new Flare(0, 0, 0, 5, 24).share(5));
        assertEquals(0, new Flare(5, 0, 0, 0, 24).share(4));
        assertEquals(0, new Flare(0, 0, 0, 0, 24).share(4));
    }
}
