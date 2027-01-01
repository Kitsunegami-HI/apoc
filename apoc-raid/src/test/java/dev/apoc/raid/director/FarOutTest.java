package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class FarOutTest {
    private static final FarOut FAR = new FarOut(true, 4, 3, 8, 100);

    /** Near the origin nothing changes; at the far end all of it does; half-way out, half of it. */
    @Test
    void itGrowsInAStraightLine() {
        DirectorSettings near = DirectorSettings.DEFAULT;
        assertSame(near, FAR.widen(near, 1));
        assertSame(DirectorRoles.DEFAULT, FAR.widen(DirectorRoles.DEFAULT, 1));
        DirectorSettings far = FAR.widen(near, 5), half = FAR.widen(near, 3);
        assertEquals(near.perPlayerNight() * 4, far.perPlayerNight(), 1e-9);
        assertEquals(near.perPlayerNight() * 2.5, half.perPlayerNight(), 1e-9);
        assertEquals(near.capPerPlayer() * 3, far.capPerPlayer());
        assertEquals(near.capPerRegion() * 2, half.capPerRegion());
        assertEquals(near.capServer(), far.capServer());
        assertEquals(16, FAR.widen(DirectorRoles.DEFAULT, 5).elitesPerRegion());
    }

    /** Newcomers are spared the elites and the worst kinds near the origin, and not at the far end. */
    @Test
    void theFarEndSparesNobody() {
        assertEquals(0, FAR.elites(0, 1), 1e-9);
        assertEquals(0.4, FAR.elites(0.4, 1), 1e-9);
        assertEquals(8, FAR.elites(0, 5), 1e-9);
        assertEquals(12, FAR.elites(1.5, 5), 1e-9);
        assertEquals(10, FAR.miasma(10, 1));
        assertEquals(50, FAR.miasma(10, 3));
        assertEquals(100, FAR.miasma(10, 5));
    }
}
