package dev.apoc.fx.client.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HushTest {
    @Test
    void theWindGoesWithTheHushAndUnderARoof() {
        assertEquals(1, Hush.left(0, 0));
        assertEquals(0.2f, Hush.left(0.8f, 0), 1e-6);
        assertEquals(0.2f, Hush.left(0, 1), 1e-6);
        assertEquals(0.04f, Hush.left(0.8f, 1), 1e-6, "one hears the silence begin");
        assertEquals(0, Hush.left(1, 0));
    }
}
