package dev.apoc.fx.client.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ParticlesTest {
    /** What drifts under trees is let through by no height map, and would shine in a cellar under the wood. */
    @Test
    void whatIsUnderTreesIsNotIndoors() {
        assertEquals(1, AtmosphereRenderer.share(false, 0), "under trees and in the open");
        assertEquals(0, AtmosphereRenderer.share(false, 1), "in a cellar");
        assertEquals(0.5f, AtmosphereRenderer.share(false, 0.5f), 1e-6, "at its door");
        assertEquals(1, AtmosphereRenderer.share(true, 1), "ash before a window is still to be seen from the room");
    }
}
