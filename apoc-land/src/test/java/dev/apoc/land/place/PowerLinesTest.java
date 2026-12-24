package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class PowerLinesTest {
    /** A row runs through the middles of chunks, by the middle of no region, far from the next, and no mast of it stands where another row crosses. */
    @Test
    void rowsKeepOffTheMiddlesOfRegions() {
        for (long seed = 0; seed < 50; seed++) for (Direction.Axis along : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) for (int region : new int[] {1024, 512, 2048}) {
            int last = Integer.MIN_VALUE;
            for (int row = -12; row < 12; row++) {
                int at = PowerLines.line(seed, along, row, region);
                assertEquals(row, Math.floorDiv(at, PowerLines.ROWS), "it is in its strip");
                assertEquals(8, Math.floorMod(at, 16), "it runs through the middle of a chunk");
                assertTrue(Math.floorMod(at - 8, PowerLines.APART) != 0, "a mast of a row that crosses it stands on it");
                assertTrue(Math.abs(Math.floorMod(at, region) - region / 2) >= 60, "row " + row + " at " + at + " goes by the middle of a region of " + region);
                if (row > -12) assertTrue(at - last >= 256, "rows " + (at - last) + " apart");
                last = at;
            }
        }
    }
}
