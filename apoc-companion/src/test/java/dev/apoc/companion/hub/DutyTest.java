package dev.apoc.companion.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** The integrated screen's plain rules: who may switch a companion's duty, when. */
class DutyTest {
    @Test
    void onlyHerOwnerWhileSheCanActAndOnOnlyWithAPlace() {
        assertEquals(Duty.Refusal.NOT_YOURS, Duty.check(false, true, true, true, 3));
        assertEquals(Duty.Refusal.AWAY, Duty.check(true, false, false, false, 3));
        assertEquals(Duty.Refusal.CANNOT_ACT, Duty.check(true, true, false, false, 3));
        assertEquals(Duty.Refusal.CANNOT_ACT, Duty.check(true, true, false, true, 3));
        assertEquals(Duty.Refusal.FULL, Duty.check(true, true, true, true, 0));
        // Off duty frees a place: a full squad does not stop it.
        assertNull(Duty.check(true, true, true, false, 0));
        assertNull(Duty.check(true, true, true, true, 1));
        assertEquals("apoc_companion.duty.cannot_act", Duty.Refusal.CANNOT_ACT.key());
    }
}
