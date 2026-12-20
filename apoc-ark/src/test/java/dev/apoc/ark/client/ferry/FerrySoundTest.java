package dev.apoc.ark.client.ferry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FerrySoundTest {
    @Test
    void pulseRateStaysInRangeAndDistinguishesApproachFromDeparture() {
        float idle = FerrySound.pitch(0, 0);
        assertEquals(10.92f, 13f * idle, 0.001f);
        assertEquals(idle, FerrySound.pitch(0, 1));
        assertTrue(FerrySound.pitch(1, 0.3f) > FerrySound.pitch(1, 0));
        assertTrue(FerrySound.pitch(1, 0) > FerrySound.pitch(1, -0.3f));
        for (int i = 0; i <= 10; i++) {
            assertTrue(13f * FerrySound.pitch(i / 10f, -3) >= 10.9f);
            assertTrue(13f * FerrySound.pitch(i / 10f, 3) <= 15.4f);
        }
    }
}
