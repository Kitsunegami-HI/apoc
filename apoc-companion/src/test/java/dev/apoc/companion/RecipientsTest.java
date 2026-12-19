package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.apoc.companion.squad.Beds;
import dev.apoc.companion.squad.Recipients;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Whom orders are for, stepped by the mouse wheel; and who goes to lie down in a bed ordered for the whole squad. */
class RecipientsTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    @Test
    void theWheelStepsFromTheSquadThroughEachAndRound() {
        List<UUID> his = List.of(A, B);
        assertEquals(A, Recipients.step(his, null, 1));
        assertEquals(B, Recipients.step(his, A, 1));
        assertNull(Recipients.step(his, B, 1), "past the last is the whole squad");
        assertEquals(B, Recipients.step(his, null, -1), "back from the whole squad is the last");
        assertEquals(A, Recipients.step(his, B, -1));
        assertNull(Recipients.step(his, A, -1));
        assertEquals(B, Recipients.step(his, null, 2));
    }

    @Test
    void oneNoLongerHisCountsAsTheSquadAndNoneLeavesTheSquad() {
        assertEquals(A, Recipients.step(List.of(A, B), C, 1), "one gone counts as the whole squad");
        assertNull(Recipients.step(List.of(), null, 1), "with none of his, it stays the whole squad");
        assertNull(Recipients.step(List.of(), A, -1));
    }

    @Test
    void aSurgeryBedGoesToWhoNeedsItMostElseTheNearest() {
        Beds.Candidate nearFine = new Beds.Candidate(A, 0, 2), farLeg = new Beds.Candidate(B, 1, 12), farLethal = new Beds.Candidate(C, Beds.need(true, 0), 20);
        assertEquals(B, Beds.choose(List.of(nearFine, farLeg), true), "the nearer one went before one with a part at zero");
        assertEquals(C, Beds.choose(List.of(nearFine, farLeg, farLethal), true), "a lethal wound comes before a part at zero");
        assertEquals(A, Beds.choose(List.of(farLeg, nearFine), false), "an ordinary bed goes to the nearest");
        assertEquals(A, Beds.choose(List.of(new Beds.Candidate(B, 0, 9), nearFine), true), "none needing it, the nearest");
        assertEquals(B, Beds.choose(List.of(new Beds.Candidate(A, 1, 9), new Beds.Candidate(B, 1, 3)), true), "of two in the same need, the nearer");
        assertNull(Beds.choose(List.of(), true));
    }
}
