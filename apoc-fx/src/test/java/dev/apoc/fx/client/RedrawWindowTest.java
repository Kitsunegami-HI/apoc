package dev.apoc.fx.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RedrawWindowTest {
    private static final long[] NONE = {};

    /** Lets {@code ticks} ticks go by, none of which may hand anything back. */
    private static void quiet(RedrawWindow w, int ticks) {
        for (int i = 0; i < ticks; i++) assertArrayEquals(NONE, w.tick());
    }

    @Test
    void whatChangedIsDrawnAgainOnce() {
        RedrawWindow w = new RedrawWindow(40, 20);
        w.open();
        w.note(7);
        quiet(w, 39);
        assertTrue(w.noting(), "a change in the last tick counts");
        w.note(8);
        w.note(8);
        quiet(w, 1);
        assertFalse(w.noting());
        w.note(9);
        quiet(w, 19);
        long[] again = w.tick();
        Arrays.sort(again);
        assertArrayEquals(new long[] {7, 8}, again, "20 ticks after the last of them, each once; later changes are not its business");
        quiet(w, 200);
    }

    @Test
    void nothingIsNotedOutsideTheWindow() {
        RedrawWindow w = new RedrawWindow(40, 20);
        w.note(1);
        quiet(w, 100);
        w.open();
        quiet(w, 60);
        w.note(2);
        quiet(w, 100);
    }

    /** Iris has every chunk rebuilt once its pipeline is ready: what changed before that is still drawn again. */
    @Test
    void rebuildingEveryChunkStartsTheTimeOverAndKeepsTheNotes() {
        RedrawWindow w = new RedrawWindow(40, 20);
        w.open();
        w.note(1);
        quiet(w, 50);
        w.restart();
        w.note(2);
        quiet(w, 59);
        long[] again = w.tick();
        Arrays.sort(again);
        assertArrayEquals(new long[] {1, 2}, again);
    }

    @Test
    void anotherLevelForgetsTheLastOne() {
        RedrawWindow w = new RedrawWindow(40, 20);
        w.open();
        w.note(1);
        quiet(w, 10);
        w.open();
        quiet(w, 60);
        w.open();
        w.note(1);
        w.close();
        quiet(w, 100);
    }
}
