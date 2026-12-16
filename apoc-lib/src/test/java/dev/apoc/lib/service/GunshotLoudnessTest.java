package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GunshotLoudnessTest {
    @Test
    void withoutAProviderEveryShotIsOrdinary() {
        assertEquals(1, GunshotLoudness.ABSENT.of(null));
    }
}
