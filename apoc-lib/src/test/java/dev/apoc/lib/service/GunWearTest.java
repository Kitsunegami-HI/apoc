package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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
}
