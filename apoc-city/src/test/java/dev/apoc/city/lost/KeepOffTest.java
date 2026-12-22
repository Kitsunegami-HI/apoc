package dev.apoc.city.lost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.region.RegionPos;
import org.junit.jupiter.api.Test;

class KeepOffTest {
    @Test
    void theMiddleOfARegionIsTheSameInEveryRegion() {
        for (int region = -3; region <= 3; region++) {
            for (int i = 0; i < 32; i++) assertEquals(i >= 11 && i <= 20, KeepOff.middle(region * 32 + i, 32), "column " + i + " of region " + region);
        }
    }

    @Test
    void onlyWhereRowAndColumnMeetIsKeptOff() {
        int size = RegionPos.sizeChunks(), middle = size / 2;
        assertTrue(KeepOff.here(1, middle, middle));
        assertTrue(KeepOff.here(1, middle - size, middle + size));
        assertFalse(KeepOff.here(1, middle, 0), "beside it there may be a town");
    }

    @Test
    void aHighwayTakesTheNearestRowThatCrossesNoMiddle() {
        int size = RegionPos.sizeChunks(), middle = size / 2;
        int moved = KeepOff.road(1, middle, middle, size, true);
        assertFalse(KeepOff.middle(moved, size));
        for (int row = Math.min(moved, middle) + 1; row < Math.max(moved, middle); row++) assertTrue(KeepOff.middle(row, size), "row " + row + " is nearer");
        assertEquals(1, KeepOff.road(1, 1, 1, size, true), "one that crosses none stays");
        assertEquals(middle, KeepOff.road(1, middle, 1, 3, true), "with none in its cell it stays");
    }
}
