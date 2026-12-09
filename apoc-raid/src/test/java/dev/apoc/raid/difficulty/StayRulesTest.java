package dev.apoc.raid.difficulty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StayRulesTest {
    private static final StayRules R = StayRules.DEFAULT;
    private static final long MINUTE = StayRules.TICKS_PER_MINUTE;
    private static final double E = 1e-9;

    /** x1 for 20 minutes, x1.5 at 40, x2 at 60, x2.5 from 80 (#87). */
    @Test
    void theFactorGrowsAfterTheGrace() {
        assertEquals(1, R.factor(0), E);
        assertEquals(1, R.factor(20 * MINUTE), E);
        assertEquals(1.5, R.factor(40 * MINUTE), E);
        assertEquals(2, R.factor(60 * MINUTE), E);
        assertEquals(2.5, R.factor(80 * MINUTE), E);
        assertEquals(2.5, R.factor(500 * MINUTE), E);
    }

    /** The player is told once, as the grace ends. */
    @Test
    void theGraceEndsOnce() {
        assertFalse(R.graceEnds(0, 19 * MINUTE));
        assertTrue(R.graceEnds(19 * MINUTE, 20 * MINUTE));
        assertFalse(R.graceEnds(20 * MINUTE, 21 * MINUTE));
    }

    /** The first pursuit at 40 minutes, then one every 8, each once however the time is counted out. */
    @Test
    void pursuitsFallDueEveryEightMinutesFromForty() {
        assertEquals(0, R.pursuitsBetween(0, 40 * MINUTE - 1));
        assertEquals(1, R.pursuitsBetween(40 * MINUTE - 20, 40 * MINUTE));
        assertEquals(0, R.pursuitsBetween(40 * MINUTE, 48 * MINUTE - 1));
        assertEquals(1, R.pursuitsBetween(48 * MINUTE - 1, 48 * MINUTE));
        assertEquals(3, R.pursuitsBetween(0, 56 * MINUTE));
        int seen = 0;
        for (long t = 0; t < 100 * MINUTE; t += 20) seen += R.pursuitsBetween(t, t + 20);
        assertEquals(R.pursuitsBetween(0, 100 * MINUTE), seen, "counted out in steps, pursuits came a different number of times");
    }

    /** Off, staying out changes nothing. */
    @Test
    void switchedOffNothingGrows() {
        StayRules off = new StayRules(false, 20, 60, 2.5, 40, 8);
        assertEquals(1, off.factor(500 * MINUTE), E);
        assertEquals(0, off.pursuitsBetween(0, 500 * MINUTE));
        assertFalse(off.graceEnds(0, 500 * MINUTE));
    }
}
