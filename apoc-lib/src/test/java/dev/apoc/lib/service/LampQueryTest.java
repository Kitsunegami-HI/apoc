package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class LampQueryTest {
    @Test
    void withoutAProviderNobodyHasALampOn() {
        assertFalse(LampQuery.ABSENT.lit(null));
    }
}
