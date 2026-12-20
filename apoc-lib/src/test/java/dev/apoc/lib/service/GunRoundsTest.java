package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.util.List;
import org.junit.jupiter.api.Test;

class GunRoundsTest {
    @Test
    void withoutAProviderNothingChanges() {
        assertDoesNotThrow(() -> {
            GunRounds.ABSENT.fill(null, null);
            GunRounds.ABSENT.mark(null, null);
        });
    }

    /** lib 1.36.0: without a provider a gun one not a player loads is left as she loaded it. */
    @Test
    void withoutAProviderALoadIsLeftAsItIs() {
        assertDoesNotThrow(() -> GunRounds.ABSENT.loaded(null, List.of()));
    }
}
