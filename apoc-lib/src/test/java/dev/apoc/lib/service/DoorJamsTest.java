package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DoorJamsTest {
    @Test
    void withoutAProviderNoDoorJams() {
        assertTrue(DoorJams.ABSENT.door(null, null).isEmpty());
        assertTrue(DoorJams.ABSENT.by(null, null).isEmpty());
        assertFalse(DoorJams.ABSENT.jam(null, null, null, 0));
        assertFalse(DoorJams.ABSENT.free(null, null, null));
        assertFalse(DoorJams.jammed(null, null));
    }
}
