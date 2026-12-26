package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class FieldSearchTest {
    @Test
    void discoveryAndSessionsAreUnavailableWithoutAProvider() {
        assertNull(FieldSearch.ABSENT.browsing(null));
        assertNull(FieldSearch.ABSENT.inspect(null, null));
        assertNull(FieldSearch.ABSENT.open(null, null, null));
    }
}
