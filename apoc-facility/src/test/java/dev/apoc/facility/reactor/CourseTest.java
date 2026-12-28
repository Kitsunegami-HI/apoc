package dev.apoc.facility.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.facility.radiation.Flare;
import dev.apoc.lib.service.RegionQuery;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CourseTest {
    private static final long N = Course.NEVER;
    private static final int MINUTE = 1200;
    /** The icebreaker's; at these times it is quiet by itself. */
    private static final Flare FLARE = new Flare(3300, 300, 900, 300, 24);
    private static final long NOW = 4800 * 1_000_000L;

    private static int stretch(int since, int until) {
        return Course.stretch(new RegionQuery.Cycle((long) since * MINUTE, (long) until * MINUTE));
    }

    @Test
    void theTimeBetweenTwoRefreshesHasThreeStretches() {
        assertEquals(0, stretch(0, 132));
        assertEquals(0, stretch(9, 123));
        assertEquals(1, stretch(10, 122));
        assertEquals(1, stretch(65, 67));
        assertEquals(2, stretch(66, 66));
        assertEquals(2, stretch(102, 30));
        assertEquals(3, stretch(103, 29));
        assertEquals(3, stretch(132, 0));
    }

    @Test
    void whatIsDoneToItShowsAtOnce() {
        Course once = new Course(NOW, N, N, N, N);
        assertEquals(0, once.share(NOW, FLARE));
        assertEquals(0.5, once.share(NOW + 10, FLARE));
        assertEquals(1, once.share(NOW + 20, FLARE));
        assertEquals(1, once.share(NOW + 919, FLARE));
        assertEquals(0.5, once.share(NOW + 20 + 900 + 150, FLARE));
        assertEquals(0, once.share(NOW + 20 + 900 + 300, FLARE));
        assertEquals(0, once.share(NOW + 3000, FLARE));
        // Its own clock goes on.
        assertEquals(1, once.share(NOW + 3700, FLARE));
        Course stays = new Course(NOW, NOW + 100, N, N, N);
        for (int t = 120; t < 10_000; t += 7) assertEquals(1, stays.share(NOW + t, FLARE));
    }

    /** It rises and stays, and turns white, most of it at the end; drawn, and nothing of it is to be seen before its time. */
    @Test
    void theLightTurnsWhite() {
        Course drawn = new Course(N, N, NOW + 500, NOW + 500 + Course.OMEN, N);
        assertEquals(0, drawn.share(NOW + 499, FLARE));
        assertEquals(0, drawn.white(NOW + 499));
        assertEquals(1, drawn.share(NOW + 600, FLARE));
        assertEquals(0.25, drawn.white(NOW + 500 + 600));
        assertEquals(1, drawn.white(NOW + 500 + 1200));
        assertEquals(1, drawn.share(NOW + 500 + 1199, FLARE));
        Course blown = new Course(N, N, NOW, NOW + 1200, NOW + 1200);
        assertEquals(0, blown.share(NOW + 3700, FLARE));
        assertEquals(0, blown.white(NOW + 1300));
        assertEquals(-1, blown.knock(NOW + 1300));
    }

    /** Never as much as a second between two, less and less, and none left out. */
    @Test
    void thePipesKnockFasterAndFaster() {
        for (int lasts : new int[] {Course.OMEN, Course.HORN}) {
            Course c = new Course(N, N, NOW, NOW + lasts, N);
            List<Long> at = new ArrayList<>();
            for (long t = NOW - 100; t < NOW + lasts + 100; t++) {
                if (c.knock(t) < 0) continue;
                assertEquals(at.size(), c.knock(t));
                at.add(t);
            }
            assertEquals(NOW, at.getFirst());
            assertTrue(at.getLast() < NOW + lasts);
            for (int i = 1; i < at.size(); i++) assertTrue(at.get(i) - at.get(i - 1) <= 14, "at " + (at.get(i) - NOW));
            assertTrue(at.get(1) - at.get(0) >= 12 && at.getLast() - at.get(at.size() - 2) <= 3);
        }
    }

    @Test
    void theHornsSoundAgainAndAgain() {
        Course c = new Course(N, N, NOW, NOW + Course.HORN, N);
        List<Long> at = new ArrayList<>();
        for (long t = NOW - 100; t < NOW + 600; t++) if (c.horn(t)) at.add(t - NOW);
        assertEquals(List.of(0L, 130L, 260L), at);
    }

    /** More than anybody has just outside of where it kills everybody, and still near half of what a body has at the edge. */
    @Test
    void whoIsInTheOpenIsHurtByHowNearHeIs() {
        assertEquals(80, Blast.hurts(17), 1e-4);
        assertEquals(56, Blast.hurts(31), 1e-4);
        assertEquals(32, Blast.hurts(45), 1e-4);
    }
}
