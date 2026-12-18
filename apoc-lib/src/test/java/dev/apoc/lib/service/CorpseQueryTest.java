package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;

class CorpseQueryTest {
    @Test
    void withoutAProviderThereAreNone() {
        assertEquals(List.of(), CorpseQuery.ABSENT.lying(null));
    }

    @Test
    void withoutAProviderNoneIsLeft() {
        assertEquals(Optional.empty(), CorpseQuery.ABSENT.leave(null, UUID.randomUUID(), List.of()));
    }

    /** A provider from before lib 1.26.0 lists corpses and leaves none for anyone else. */
    @Test
    void anOlderProviderLeavesNone() {
        CorpseQuery old = (MinecraftServer server) -> List.of();
        assertEquals(Optional.empty(), old.leave(null, UUID.randomUUID(), List.of()));
    }
}
