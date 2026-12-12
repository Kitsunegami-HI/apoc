package dev.apoc.ark.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VoyageVoteTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID(), D = UUID.randomUUID(), GONE = UUID.randomUUID();

    /** More than half: exactly half is not enough, and nobody online passes nothing. */
    @Test
    void itTakesMoreThanHalf() {
        assertTrue(VoyageVote.passes(1, 1));
        assertFalse(VoyageVote.passes(1, 2));
        assertTrue(VoyageVote.passes(2, 3));
        assertFalse(VoyageVote.passes(2, 4));
        assertTrue(VoyageVote.passes(3, 4));
        assertFalse(VoyageVote.passes(0, 0));
        for (int online = 1; online <= 20; online++) {
            int needed = VoyageVote.needed(online);
            assertTrue(VoyageVote.passes(needed, online), needed + " of " + online);
            assertFalse(VoyageVote.passes(needed - 1, online), needed - 1 + " of " + online);
        }
    }

    /** Everyone online counts, those who have not voted against; ballots of those gone do not count. */
    @Test
    void theTallyIsOfEveryoneOnline() {
        VoyageVote vote = VoyageVote.propose(3, A, "a", 3, -2, 1792, -768, 8, 100, 1200).with(B, true).with(GONE, true).with(C, false);
        VoyageVote.Tally tally = vote.tally(List.of(A, B, C, D));
        assertEquals(2, tally.yes());
        assertEquals(1, tally.no());
        assertEquals(1, tally.abstained());
        assertEquals(4, tally.online());
        assertFalse(tally.passes(), "two of four is half");
        assertFalse(tally.complete(), "one has not voted");
        VoyageVote.Tally all = vote.with(D, true).tally(List.of(A, B, C, D));
        assertTrue(all.passes() && all.complete());
        assertTrue(vote.tally(List.of(A, B, C)).passes(), "two of three, once the fourth has gone");
    }

    /** With nobody online (a server just restarted) nothing is complete: the vote waits for its time, and fails then. */
    @Test
    void nobodyOnlineIsNotEveryoneHavingVoted() {
        VoyageVote.Tally nobody = VoyageVote.propose(3, A, "a", 0, 1, 256, 768, 4, 0, 1200).tally(List.of());
        assertFalse(nobody.complete());
        assertFalse(nobody.passes());
    }

    /** The proposer is for it from the start; a ballot cast again replaces the one before. */
    @Test
    void ballotsCanBeChanged() {
        VoyageVote vote = VoyageVote.propose(3, A, "a", 0, 1, 256, 768, 4, 0, 1200);
        assertEquals(Boolean.TRUE, vote.ballot(A));
        assertNull(vote.ballot(B));
        assertEquals(1200, vote.ends());
        VoyageVote changed = vote.with(B, true).with(B, false);
        assertEquals(Boolean.FALSE, changed.ballot(B));
        assertEquals(2, changed.ballots().size());
    }

    @Test
    void itIsSavedAndReadBack() {
        VoyageVote vote = VoyageVote.propose(3, A, "a", 3, -2, 1792, -768, 8, 100, 1200).with(B, false).with(C, true);
        assertEquals(vote, VoyageVote.load(vote.save()));
        assertEquals(3, VoyageVote.load(vote.save()).number());
        assertEquals(List.of(A, B, C), List.copyOf(VoyageVote.load(vote.save()).ballots().keySet()), "the order of the ballots is lost");
    }
}
