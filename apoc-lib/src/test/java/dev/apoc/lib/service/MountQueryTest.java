package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MountQueryTest {
    @Test
    void withoutAProviderNothingIsMounted() {
        assertTrue(MountQuery.ABSENT.mounted(null).isEmpty());
    }
}
