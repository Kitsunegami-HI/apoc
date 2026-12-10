package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LockQueryTest {
    @Test
    void withoutAProviderNothingIsLocked() {
        assertTrue(LockQuery.ABSENT.locksRound(null, null).isEmpty());
    }
}
