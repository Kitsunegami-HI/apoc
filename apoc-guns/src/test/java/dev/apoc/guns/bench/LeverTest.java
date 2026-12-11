package dev.apoc.guns.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.guns.bench.Lever.Result;
import org.junit.jupiter.api.Test;

class LeverTest {
    /** Holds it for {@code ticks} and lets go; returns what came of letting go. */
    private static Result press(Lever lever, int ticks) {
        lever.hold();
        for (int i = 0; i < ticks; i++) lever.tick();
        return lever.letGo(true);
    }

    @Test
    void heldAllTheWayItGoesThroughAllFour() {
        Lever lever = new Lever();
        lever.hold();
        int strokes = 0;
        for (int i = 1; i <= Lever.LENGTH * Lever.STROKES; i++) {
            Result result = lever.tick();
            assertEquals(i % Lever.LENGTH == 0 ? Result.DONE : Result.NONE, result, "at " + i);
            if (result == Result.DONE) strokes++;
        }
        assertEquals(Lever.STROKES, strokes);
        assertTrue(lever.done() && lever.well() == 0);
        assertEquals(Result.NONE, lever.tick(), "it goes on");
        assertEquals(Result.NONE, lever.letGo(true));
    }

    @Test
    void letGoInTimeIsWell() {
        Lever lever = new Lever();
        for (int i = 0; i < Lever.STROKES; i++) assertEquals(Result.WELL, press(lever, i % 2 == 0 ? Lever.GOOD : Lever.HARD - 1));
        assertTrue(lever.done() && lever.well() == Lever.STROKES);
    }

    @Test
    void letGoTooSoonItSpringsBack() {
        Lever lever = new Lever();
        assertEquals(Result.NONE, press(lever, Lever.GOOD - 1));
        assertTrue(lever.at() == 0 && lever.stroke() == 0);
        assertEquals(Result.NONE, lever.letGo(true), "it was not held");
        assertEquals(Result.NONE, lever.tick());
        assertEquals(0, lever.at(), "it goes down by itself");
    }

    @Test
    void letGoLateIsDoneAndNoMore() {
        Lever lever = new Lever();
        assertEquals(Result.DONE, press(lever, Lever.HARD));
        assertTrue(lever.stroke() == 1 && lever.well() == 0);
    }

    @Test
    void thePrimerGoesOffIfItIsLetGoLate() {
        Lever lever = new Lever();
        assertEquals(Result.WELL, press(lever, Lever.GOOD));
        assertEquals(Lever.PRIMER, lever.stroke());
        assertEquals(Result.BANG, press(lever, Lever.LENGTH - 1));
        assertTrue(lever.stroke() == 0 && lever.well() == 0, "it goes on where it was");
    }

    @Test
    void withNoPrimerNothingGoesOff() {
        Lever lever = new Lever();
        press(lever, Lever.GOOD);
        lever.hold();
        for (int i = 0; i < Lever.LENGTH - 1; i++) lever.tick();
        assertEquals(Result.DONE, lever.letGo(false));
        assertTrue(lever.stroke() == 2 && lever.well() == 1);
    }

    @Test
    void eachDoneWellIsATenthMore() {
        assertEquals(30, Lever.made(30, 0));
        assertEquals(42, Lever.made(30, 4));
        assertEquals(11, Lever.made(10, 1));
        assertEquals(4, Lever.made(3, 4));
    }
}
