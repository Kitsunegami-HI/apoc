package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FootingTest {
    /** A yard 21 across within a wall 4 high, a house 6 high with a stair up one side of it, a hill of steps, and a house at the very edge. */
    private static float height(int x, int z) {
        int out = Math.max(Math.abs(x), Math.abs(z));
        if (out == 10) return 4;
        if (x >= 20 && x < 28 && z >= 0 && z < 8) return 6;
        if (x >= 14 && x < 20 && z == 3) return x - 13;
        if (x < -20 && z < -20) return Math.min(12, Math.min(-20 - x, -20 - z) / 2F);
        if (x >= 44 && z >= 20 && z < 30) return 9;
        return 0;
    }

    @Test
    void theyStandWhereTheyCanHaveWalked() {
        Footing footing = new Footing(0, 0, FootingTest::height);
        assertTrue(footing.has(30.5, 30.5) && footing.has(11.5, 0.5), "not in the open, or not at the wall");
        assertFalse(footing.has(0.5, 0.5) || footing.has(10.5, 0.5), "in the yard, or on its wall");
        assertTrue(footing.has(24.5, 4.5), "not on a roof with a stair to it");
        assertTrue(footing.has(-40.5, -40.5), "not up a hill");
        assertFalse(footing.has(46.5, 25.5), "on a house that reaches over the edge of what is looked at");
        assertTrue(footing.has(60, 0), "further off nobody asks");
    }

    /** With nothing to go by nobody stands there. */
    @Test
    void notWhereNothingIsKnown() {
        assertFalse(new Footing(0, 0, (x, z) -> x > 10 ? Float.NaN : 0).has(20.5, 0.5));
    }
}
