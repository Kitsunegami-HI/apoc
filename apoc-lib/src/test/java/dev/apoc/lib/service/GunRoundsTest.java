package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class GunRoundsTest {
    @Test
    void withoutAProviderNothingChanges() {
        assertDoesNotThrow(() -> {
            GunRounds.ABSENT.fill(null, null);
            GunRounds.ABSENT.mark(null, null);
        });
    }
}
