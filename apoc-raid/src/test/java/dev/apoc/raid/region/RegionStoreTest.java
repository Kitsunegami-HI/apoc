package dev.apoc.raid.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.region.RegionPos;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class RegionStoreTest {
    private static final RegionRules R = RegionRules.DEFAULT;
    private static final long HOUR = RegionRules.TICKS_PER_HOUR;
    private static final RegionPos A = new RegionPos(3, -2);
    private static final RegionPos B = new RegionPos(-40, 17);

    private static LongSet present(RegionPos... regions) {
        LongSet set = new LongOpenHashSet();
        for (RegionPos r : regions) set.add(r.asLong());
        return set;
    }

    @Test
    void peopleComingAndGoingSettleTheRegion() {
        RegionStore store = new RegionStore();
        assertNull(store.get(A));
        store.updateOccupancy(present(A), 0, R, RegionStore.BaseMiasma.NONE);
        assertTrue(store.get(A).occupied());
        assertEquals(present(A), store.occupied());

        // An hour later they walk over to B: A settles at an hour of presence, then starts to clear.
        store.updateOccupancy(present(B), HOUR, R, RegionStore.BaseMiasma.NONE);
        assertFalse(store.get(A).occupied());
        assertEquals(12, store.get(A).miasma(), 1e-4);
        assertEquals(2, store.get(A).at(2 * HOUR, R, 0).miasma(), 1e-4);
        assertTrue(store.get(B).occupied());
        assertEquals(present(B), store.occupied());

        // Nobody anywhere.
        store.updateOccupancy(present(), 3 * HOUR, R, RegionStore.BaseMiasma.NONE);
        assertTrue(store.occupied().isEmpty());
        assertEquals(24, store.get(B).miasma(), 1e-4);
        assertEquals(2, store.size());
    }

    @Test
    void aNewRegionStartsAtItsBase() {
        RegionStore store = new RegionStore();
        store.updateOccupancy(present(A), 0, R, region -> 30);
        assertEquals(30, store.get(A).miasma(), 1e-4);
        assertEquals(42, store.get(A).at(HOUR, R, 30).miasma(), 1e-4);
    }

    @Test
    void savedAndLoaded() {
        RegionStore store = new RegionStore();
        store.updateOccupancy(present(A), 0, R, RegionStore.BaseMiasma.NONE);
        store.update(B, 5, 0, s -> s.plus(10, 20, 5, R, 0));
        RegionStore back = RegionStore.load(store.save(new CompoundTag(), null), null);
        assertEquals(store.get(A), back.get(A));
        assertEquals(store.get(B), back.get(B));
        assertEquals(present(A), back.occupied());
        assertEquals(2, back.size());
    }

    @Test
    void aRegionThatCannotBeSavedDoesNotTakeTheOthersWithIt() {
        RegionStore store = new RegionStore();
        store.update(A, 0, 0, s -> new RegionState(Float.NaN, 0, 0, false, 0, 0, false));
        store.update(B, 0, 0, s -> s.plus(10, 0, 0, R, 0));
        RegionStore back = RegionStore.load(store.save(new CompoundTag(), null), null);
        assertNull(back.get(A));
        assertEquals(store.get(B), back.get(B));
    }

    /** Under the ark depletion does not recover, in every region its landing area reaches into, and only there. */
    @Test
    void theArkHoldsEveryRegionItIsOverAndNoOther() {
        RegionStore store = new RegionStore();
        RegionPos c = new RegionPos(7, 7), untouched = new RegionPos(7, 8);
        for (RegionPos r : new RegionPos[] {A, B, c}) store.update(r, 0, 0, s -> s.plus(0, 40, 0, R, 0));

        store.setArkAnchors(Set.of(A, B, untouched), 0, R, RegionStore.BaseMiasma.NONE);
        for (RegionPos r : new RegionPos[] {A, B, untouched}) assertTrue(store.get(r).arkAnchored(), r + " is under the ark");
        assertFalse(store.get(c).arkAnchored());
        assertEquals(40, store.get(A).at(HOUR, R, 0).depletion(), 1e-4);
        assertEquals(40, store.get(B).at(HOUR, R, 0).depletion(), 1e-4);
        assertEquals(32, store.get(c).at(HOUR, R, 0).depletion(), 1e-4);

        // It moves on: B is still under it, A lets go, c comes under it.
        store.setArkAnchors(Set.of(B, c), HOUR, R, RegionStore.BaseMiasma.NONE);
        assertFalse(store.get(A).arkAnchored());
        assertFalse(store.get(untouched).arkAnchored());
        assertTrue(store.get(B).arkAnchored());
        assertTrue(store.get(c).arkAnchored());
        // Held until the hour it let go, recovering from then on; and the other way round.
        assertEquals(32, store.get(A).at(2 * HOUR, R, 0).depletion(), 1e-4);
        assertEquals(40, store.get(B).at(2 * HOUR, R, 0).depletion(), 1e-4);
        assertEquals(32, store.get(c).at(2 * HOUR, R, 0).depletion(), 1e-4);

        // No ark: everything lets go.
        store.setArkAnchors(Set.of(), 2 * HOUR, R, RegionStore.BaseMiasma.NONE);
        for (RegionPos r : new RegionPos[] {A, B, c, untouched}) assertFalse(store.get(r).arkAnchored(), r + " is still held");
    }

    @Test
    void activeTimeOnlyRunsWithSomeoneOnline() {
        WorldClock clock = new WorldClock();
        clock.tick(false);
        assertEquals(0, clock.activeTicks());
        clock.tick(true);
        clock.tick(true);
        clock.tick(false);
        assertEquals(2, clock.activeTicks());
        clock.endSurge();
        WorldClock back = WorldClock.load(clock.save(new CompoundTag(), null), null);
        assertEquals(2, back.activeTicks());
        assertEquals(1, back.surgeEpochs());
    }
}
