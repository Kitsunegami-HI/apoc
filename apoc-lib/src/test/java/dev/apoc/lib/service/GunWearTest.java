package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class GunWearTest {
    @Test
    void withoutAProviderNothingWears() {
        assertFalse(GunWear.ABSENT.wears(null));
        assertEquals(1, GunWear.ABSENT.left(null));
        assertEquals(1, GunWear.ABSENT.most(null));
        assertEquals(0, GunWear.ABSENT.repair(null, 1, 0.1));
        GunWear.ABSENT.wearTo(null, 0.5);
    }

    /** lib 1.34.0: without a provider nothing repairs anything for one who is not a player. */
    @Test
    void withoutAProviderNobodyRepairs() {
        assertNull(GunWear.ABSENT.planRepair(null, null, null));
        assertEquals(0, GunWear.ABSENT.repairWith(null, null, null));
    }

    /** lib 1.35.0: without a provider no gun jams, and there is nothing to clear. */
    @Test
    void withoutAProviderNothingJams() {
        assertFalse(GunWear.ABSENT.jammed(null));
        assertEquals(0, GunWear.ABSENT.clearTicks());
        assertFalse(GunWear.ABSENT.clearJam(null, null, null));
    }
}
