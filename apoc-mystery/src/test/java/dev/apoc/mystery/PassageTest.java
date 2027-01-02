package dev.apoc.mystery;

import static dev.apoc.mystery.Passage.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class PassageTest {
    @Test void aFreshMapHasNoRouteOrLanding() {
        int visible = Landmark.INITIAL;
        for (Landmark l : Landmark.values()) {
            if (l.visit(72,17,124,at(72,17,124)) > 0) visible |= l.bit();
        }
        assertEquals(Landmark.GATE.bit() | Landmark.STAGE.bit(),visible);
        assertEquals(0, Landmark.STREAM.visit(72,17,40,at(72,17,40)));
        assertEquals(0, Landmark.RAFT.visit(125,17,96,at(125,17,96)));
        assertEquals(0, Landmark.RAFT.visit(125,8,96,at(125,8,96)));
        assertEquals(2, Landmark.RAFT.visit(125,9,96,at(125,9,96)));
        assertEquals(2, Landmark.STREAM.visit(72,7,62,at(72,7,62)));
    }

    @Test void visitorsNeedNeitherAnActNorAnOperaVisit() {
        assertEquals(1, Landmark.SHEN.visit(38,17,32,at(38,17,32)));
        assertEquals(2, Landmark.SHEN.visit(38,17,21,at(38,17,21)));
        assertEquals(0, Landmark.BACK.visit(72,17,47,at(72,17,47)));
        assertEquals(2, Landmark.BACK.visit(72,17,40,at(72,17,40)));
    }

    @Test void theAccountRequiresAllFourFacts() {
        for (int i = 0; i < 16; i++) assertEquals(i == 10, trueAccount(i));
    }

    @Test void sixActsAndTwoGongs() {
        assertEquals(54000, LIMIT);
        long[] starts = {0, 10800, 21600, 32400, 43200, 52800};
        for (int i = 0; i < starts.length; i++) {
            assertEquals(i, act(starts[i]));
            if (i > 0) assertEquals(i-1, act(starts[i]-1));
        }
        assertEquals(0, face(LIMIT-1001));
        assertEquals(1, face(LIMIT-1000));
        assertEquals(1, face(LIMIT-601));
        assertEquals(2, face(LIMIT-600));
    }

    @Test void onlyTheDeckIsAnExit() {
        assertEquals(Place.HATCH, at(72,17,40));
        assertEquals(Place.MOUTH, at(72,6,40));
        assertEquals(Place.FORK, at(72,7,62));
        assertEquals(Place.AIR, at(96,7,62));
        assertEquals(Place.AIR, at(96,7,90));
        assertEquals(Place.RED, at(72,9,87));
        assertEquals(Place.EAST, at(116,9,64));
        assertEquals(Place.BANK, at(125,7,96));
        assertEquals(Place.RAFT, at(125,9,96));
        for (int y = 10; y <= 43; y++) assertNotEquals(Place.RAFT, at(125,y,96));
    }
}
