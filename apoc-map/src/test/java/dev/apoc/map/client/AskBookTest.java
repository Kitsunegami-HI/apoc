package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The client's asks: slots come back however an ask ends, and no more go out a tick than the server takes. */
class AskBookTest {
    /** Keys are numbers; odd ones are the second layer. */
    private static AskBook<Integer> book() {
        return new AskBook<>(2, k -> k & 1, 4, 10_000);
    }

    /**
     * The server drops asks it will not answer; nothing asks for those tiles again once the view has moved on. Their
     * slots still come back after the time-out, so the client keeps asking for what it needs now.
     */
    @Test
    void droppedAsksGiveTheirSlotsBackWithoutBeingAskedAgain() {
        AskBook<Integer> b = book();
        for (int k = 0; k < 8; k += 2) b.ask(k, 0);
        assertFalse(b.room(8), "the first layer is full");
        assertTrue(b.room(1), "the other layer has its own slots");
        b.send(100, 100);
        assertEquals(List.of(), b.sweep(9_000), "not timed out yet");
        assertEquals(List.of(0, 2, 4, 6), b.sweep(10_101), "timed out, never asked for again");
        assertTrue(b.room(8));
        assertEquals(0, b.askingIn(0));
        assertFalse(b.asking(Integer.valueOf(0)));
    }

    /** Asks not sent yet do not time out; the time-out runs from when an ask went out. */
    @Test
    void theTimeOutRunsFromSending() {
        AskBook<Integer> b = book();
        b.ask(0, 0);
        assertEquals(List.of(), b.sweep(50_000), "never sent: kept");
        assertEquals(List.of(0), b.send(10, 50_000));
        assertEquals(List.of(), b.sweep(55_000));
        assertEquals(List.of(0), b.sweep(60_001));
    }

    /** No more are sent a tick than asked for; the rest wait for the next. */
    @Test
    void atMostSoManyGoOutATick() {
        AskBook<Integer> b = new AskBook<>(1, k -> 0, 500, 10_000);
        for (int k = 0; k < 192; k++) b.ask(k, 0);
        assertEquals(128, b.send(128, 0).size());
        assertTrue(b.unsent());
        assertEquals(64, b.send(128, 50).size());
        assertFalse(b.unsent());
        assertEquals(192, b.asking());
    }

    /** An answer, or the tile being dropped from the cache while asked for, frees the slot once. */
    @Test
    void answeredOrDroppedAsksFreeTheirSlot() {
        AskBook<Integer> b = book();
        b.ask(0, 0);
        b.ask(0, 5);
        assertEquals(1, b.askingIn(0), "asking twice for one tile takes one slot");
        b.done(0);
        b.done(0);
        assertEquals(0, b.askingIn(0));
        b.ask(2, 0);
        b.done(2);
        assertFalse(b.unsent(), "dropped before it was sent: not sent");
    }
}
