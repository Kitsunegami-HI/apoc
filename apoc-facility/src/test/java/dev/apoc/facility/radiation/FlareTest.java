package dev.apoc.facility.radiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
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

    /** The icebreaker's: they knock for the last eight seconds that are quiet, further and further on, and it falls once a round. */
    @Test
    void thePipesKnockBeforeItRises() {
        Flare flare = new Flare(3300, 300, 900, 300, 24);
        for (long round : new long[] {0, 4800, 4800 * 1_000_000L}) {
            List<Flare.Knock> knocks = new ArrayList<>();
            List<Long> falls = new ArrayList<>();
            for (long t = round; t < round + 4800; t++) {
                Flare.Knock knock = flare.knock(t);
                if (flare.fades(t)) falls.add(t - round);
                if (knock == null) continue;
                assertEquals(0, flare.share(t), "it knocks while it is quiet");
                assertTrue(t - round >= 3300 - Flare.WARNS && t - round < 3300, "at " + (t - round));
                assertEquals(knocks.size(), knock.which());
                assertTrue(knocks.isEmpty() ? knock.along() == 0 : knock.along() > knocks.getLast().along(), "further on each time");
                assertTrue(knock.hard() > 0 && knock.hard() <= 1);
                knocks.add(knock);
            }
            assertNotNull(flare.knock(round + 3300 - Flare.WARNS));
            assertEquals(1, knocks.getLast().along());
            assertTrue(flare.share(round + 3301) > 0);
            assertEquals(List.of(4500L), falls);
            assertEquals(1, flare.share(round + 4500));
            assertTrue(flare.share(round + 4501) < 1);
        }
    }

    @Test
    void nothingIsHeardOfWhatDoesNotCome() {
        Flare never = new Flare(400, 0, 0, 0, 24), always = new Flare(0, 0, 400, 0, 24), sudden = new Flare(50, 0, 20, 0, 24);
        for (long t = 0; t < 1000; t++) {
            assertNull(never.knock(t));
            assertNull(always.knock(t));
            assertFalse(never.fades(t) || always.fades(t));
            // Less quiet than the warning is long: what there is of it. Without a fall it is over at its last moment.
            if (sudden.knock(t) != null) assertTrue(t % 70 < 50);
            assertEquals(t % 70 == 69, sudden.fades(t));
        }
        assertNotNull(sudden.knock(47));
    }
}
