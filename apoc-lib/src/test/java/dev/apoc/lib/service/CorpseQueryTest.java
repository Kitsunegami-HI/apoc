package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CorpseQueryTest {
    @Test
    void withoutAProviderThereAreNone() {
        assertEquals(List.of(), CorpseQuery.ABSENT.lying(null));
    }
}
