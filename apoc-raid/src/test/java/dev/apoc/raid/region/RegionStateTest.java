package dev.apoc.raid.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegionStateTest {
    private static final RegionRules R = RegionRules.DEFAULT;
    private static final long HOUR = RegionRules.TICKS_PER_HOUR;

    @Test
    void presenceRaisesMiasmaUpTo100() {
        RegionState s = RegionState.fresh(0, 0).withOccupied(true, 0, R, 0);
        assertEquals(12, s.at(HOUR, R, 0).miasma(), 1e-4);
        assertEquals(24, s.at(2 * HOUR, R, 0).miasma(), 1e-4);
        assertEquals(100, s.at(100 * HOUR, R, 0).miasma(), 1e-4);
        // Depletion does not recover while someone is there, and the epoch stands still.
        RegionState depleted = s.plus(0, 40, 0, R, 0);
        assertEquals(40, depleted.at(10 * HOUR, R, 0).depletion(), 1e-4);
        assertEquals(0, depleted.at(100 * HOUR, R, 0).emptyEpochs());
    }

    @Test
    void emptinessBringsMiasmaBackToItsBaseAndDepletionToZero() {
        RegionState s = new RegionState(50, 30, 0, false, 0, 0, false);
        assertEquals(40, s.at(HOUR, R, 0).miasma(), 1e-4);
        assertEquals(22, s.at(HOUR, R, 0).depletion(), 1e-4);
        assertEquals(0, s.at(10 * HOUR, R, 0).miasma(), 1e-4);
        assertEquals(0, s.at(10 * HOUR, R, 0).depletion(), 1e-4);
        // A base above zero is where it stops; below its base, it climbs back up.
        assertEquals(20, s.at(10 * HOUR, R, 20).miasma(), 1e-4);
        assertEquals(15, new RegionState(5, 0, 0, false, 0, 0, false).at(HOUR, R, 20).miasma(), 1e-4);
    }

    @Test
    void depletionHoldsWhileTheArkIsAnchored() {
        RegionState s = new RegionState(50, 30, 0, false, 0, 0, false).withArkAnchored(true, 0, R, 0);
        assertEquals(30, s.at(5 * HOUR, R, 0).depletion(), 1e-4);
        assertEquals(0, s.at(5 * HOUR, R, 0).miasma(), 1e-4);
        // From the moment the ark leaves, it recovers again.
        RegionState left = s.withArkAnchored(false, 5 * HOUR, R, 0);
        assertEquals(22, left.at(6 * HOUR, R, 0).depletion(), 1e-4);
    }

    @Test
    void anEpochPassesForEachStretchStoodEmpty() {
        RegionState s = RegionState.fresh(0, 0);
        assertEquals(0, s.at(6 * HOUR - 1, R, 0).emptyEpochs());
        assertEquals(1, s.at(6 * HOUR, R, 0).emptyEpochs());
        assertEquals(2, s.at(13 * HOUR, R, 0).emptyEpochs());
        // Someone came at hour 13 and left at hour 14: the stretch starts again from when they left.
        RegionState visited = s.withOccupied(true, 13 * HOUR, R, 0).withOccupied(false, 14 * HOUR, R, 0);
        assertEquals(2, visited.at(19 * HOUR, R, 0).emptyEpochs());
        assertEquals(3, visited.at(20 * HOUR, R, 0).emptyEpochs());
    }

    @Test
    void settlingInBetweenChangesNothing() {
        RegionState s = new RegionState(70, 55, 0, false, 0, 0, false);
        RegionState once = s.at(17 * HOUR + 123, R, 3);
        RegionState stepped = s;
        for (long t = 0; t <= 17 * HOUR + 123; t += 4321) stepped = stepped.at(t, R, 3);
        stepped = stepped.at(17 * HOUR + 123, R, 3);
        assertEquals(once.miasma(), stepped.miasma(), 1e-3);
        assertEquals(once.depletion(), stepped.depletion(), 1e-3);
        assertEquals(once.emptyEpochs(), stepped.emptyEpochs());
        assertEquals(once.emptySince(), stepped.emptySince());
    }

    @Test
    void timeNeverRunsBackwards() {
        RegionState s = new RegionState(70, 55, 1000, false, 1000, 0, false);
        assertSame(s, s.at(500, R, 0));
        assertSame(s, s.at(1000, R, 0));
    }

    @Test
    void addingStaysWithinBoundsAndDepletionDrawsMiasma() {
        RegionState s = RegionState.fresh(0, 0);
        RegionState opened = s.plus(0, 20, 0, R, 0);
        assertEquals(20, opened.depletion(), 1e-4);
        assertEquals(5, opened.miasma(), 1e-4); // 0.25 miasma per point of depletion
        RegionState purged = opened.plus(-50, -50, 0, R, 0);
        assertEquals(0, purged.miasma(), 1e-4);
        assertEquals(0, purged.depletion(), 1e-4);
        assertEquals(100, s.plus(500, 500, 0, R, 0).miasma(), 1e-4);
        assertEquals(100, s.plus(500, 500, 0, R, 0).depletion(), 1e-4);
    }

    @Test
    void notANumberAddsNothing() {
        RegionState s = new RegionState(30, 20, 0, false, 0, 0, false);
        RegionState after = s.plus(Float.NaN, Float.POSITIVE_INFINITY, 0, R, 0);
        assertEquals(30, after.miasma(), 1e-6);
        assertEquals(20, after.depletion(), 1e-6);
        assertEquals(35, s.plus(5, Float.NaN, 0, R, 0).miasma(), 1e-6);
    }

    @Test
    void tierRisesWithDistanceFromTheOrigin() {
        assertEquals(1, R.tierAt(256, 256));
        assertEquals(1, R.tierAt(-700, 700));
        assertEquals(2, R.tierAt(1024, 0));
        assertEquals(3, R.tierAt(0, -3000));
        assertEquals(4, R.tierAt(4000, 4000));
        assertEquals(5, R.tierAt(-9000, 0));
        assertEquals(5, R.tierAt(Integer.MAX_VALUE, Integer.MIN_VALUE));
        RegionRules flat = new RegionRules(R.dimensions(), 1, 1, 1, 0, 0, 6, List.of());
        assertEquals(1, flat.tierAt(1_000_000, 0));
    }

    @Test
    void stateSurvivesItsCodec() {
        RegionState s = new RegionState(12.5f, 40, 123_456_789_012L, true, 99, 7, true);
        RegionState back = RegionState.MAP_CODEC.codec().parse(JsonOps.INSTANCE,
                RegionState.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, s).getOrThrow()).getOrThrow();
        assertEquals(s, back);
        assertTrue(back.occupied());
        assertFalse(RegionState.fresh(5, 0).occupied());
        RegionState refreshed = new RegionState(12.5f, 40, 0, false, 0, 7, true, 3);
        assertEquals(refreshed, RegionState.MAP_CODEC.codec().parse(JsonOps.INSTANCE,
                RegionState.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, refreshed).getOrThrow()).getOrThrow());
    }

    @Test
    void aDisastersEyeRefreshesTheRegion() {
        RegionState s = new RegionState(30, 20, 0, true, 0, 2, false);
        assertEquals(0, s.refreshes());
        RegionState after = s.refreshed(HOUR, R, 0);
        assertEquals(1, after.refreshes());
        assertEquals(2, after.emptyEpochs(), "standing empty counts on its own");
        assertEquals(HOUR, after.settledAt(), "settled first, as every change is");
        assertEquals(s.at(HOUR, R, 0).miasma(), after.miasma(), 1e-6);
        assertEquals(1, after.withOccupied(false, HOUR, R, 0).plus(5, 5, HOUR * 2, R, 0).refreshes(), "kept through other changes");
    }
}
