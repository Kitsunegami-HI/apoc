package dev.apoc.ark.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FuelTest {
    /** Each region's width of the way, or part of one, is a region crossed; at least one. */
    @Test
    void aVoyageCrossesTheRegionsItsLengthReaches() {
        assertEquals(1, Fuel.regions(512, 512), "the region next door");
        assertEquals(2, Fuel.regions(Math.hypot(512, 512), 512), "the region diagonally next door");
        assertEquals(2, Fuel.regions(513, 512), "a little more than one region's width");
        assertEquals(2, Fuel.regions(1024, 512), "two regions east");
        assertEquals(1, Fuel.regions(10, 512), "a short hop");
        assertEquals(1, Fuel.regions(0, 512), "no way at all");
    }

    @Test
    void itBurnsSoMuchARegion() {
        assertEquals(8, Fuel.cost(1024, 512, 4));
        assertEquals(12, Fuel.cost(Math.hypot(1024, 512), 512, 4), "1145 blocks is three regions' widths, or part of one");
        assertEquals(0, Fuel.cost(1024, 512, 0), "free when a region costs nothing");
        assertEquals(Integer.MAX_VALUE, Fuel.cost(1e12, 512, 10_000), "more than a number holds");
    }
}
