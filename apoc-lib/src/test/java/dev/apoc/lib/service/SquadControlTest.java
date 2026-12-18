package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SquadControlTest {
    @Test
    void withoutAProviderThereIsNoSquadAndNothingIsDone() {
        SquadControl none = SquadControl.ABSENT;
        assertTrue(none.members(UUID.randomUUID()).isEmpty());
        assertTrue(none.invitation(null).isEmpty());
        for (SquadControl.Outcome o : new SquadControl.Outcome[] {none.invite(null, null), none.accept(null), none.decline(null), none.leave(null),
                none.kick(null, UUID.randomUUID())}) {
            assertFalse(o.done());
            assertFalse(o.message().getString().isEmpty());
        }
    }
}
