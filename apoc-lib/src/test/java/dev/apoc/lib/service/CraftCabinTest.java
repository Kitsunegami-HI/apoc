package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CraftCabinTest {
    @Test
    void withoutAProviderNobodyIsAboardOrHasAPlace() {
        CraftCabin none = CraftCabin.ABSENT;
        assertFalse(none.aboard(null));
        assertTrue(none.placeWith(null).isEmpty());
        assertFalse(none.takePlace(null, null) || none.placed(null) || none.placedWith(null, null) || none.takenAlong(null));
    }
}
