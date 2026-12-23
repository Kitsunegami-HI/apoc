package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SupplyPodTest {
    @Test
    void noProviderMakesAnOrdinaryMarkAndMovesNothing() {
        assertFalse(SupplyPod.ABSENT.landed(null));
        assertTrue(SupplyPod.ABSENT.offers(null, null).isEmpty());
        assertFalse(SupplyPod.ABSENT.allocate(null, null, java.util.List.of()));
        assertEquals(0, SupplyPod.ABSENT.collect(null, null, null, 0, 10, null));
    }
}
