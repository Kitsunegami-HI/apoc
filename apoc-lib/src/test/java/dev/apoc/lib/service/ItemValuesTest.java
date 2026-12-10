package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ItemValuesTest {
    @Test
    void withoutAProviderNothingIsWorthAnything() {
        assertEquals(0, ItemValues.ABSENT.value(null));
    }
}
