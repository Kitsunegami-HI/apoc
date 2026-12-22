package dev.apoc.city.dressing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PatchesTest {
    @Test
    void wallsHavePatchesWithGapsBetweenThem() {
        int covered = 0, runs = 0;
        boolean in = false;
        for (int at = -4000; at < 4000; at++) {
            float thick = Patches.along(3, 77, at, 8, 0.25f);
            assertTrue(thick >= 0 && thick <= 1);
            if (thick > 0) covered++;
            if (thick > 0 && !in) runs++;
            in = thick > 0;
        }
        // A quarter of the 1000 stretches of 8 have one, about 6 across; some run together.
        assertTrue(runs > 150 && runs < 280, runs + " patches");
        assertTrue(covered > 900 && covered < 1900, covered + " of 8000 covered");
    }

    @Test
    void thePlaceAloneDecides() {
        assertEquals(Patches.across(3, -17, 40, 6, 0.5f), Patches.across(3, -17, 40, 6, 0.5f));
        int same = 0;
        for (int i = 0; i < 400; i++) if (Patches.across(3, i, 40, 6, 0.5f) == Patches.across(4, i, 40, 6, 0.5f)) same++;
        assertTrue(same < 250, "another rule, other patches");
        for (int i = 0; i < 400; i++) assertEquals(0, Patches.across(3, i, 40, 6, 0), "no chance, no patch");
    }
}
