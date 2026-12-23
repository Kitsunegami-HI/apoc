package dev.apoc.city.lost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

class LevelsTest {
    @Test
    void landThatRisesSlowlyIsFollowed() {
        IntBinaryOperator slope = (x, z) -> Math.max(0, Math.min(8, x));
        for (int x = -4; x < 14; x++) assertEquals(slope.applyAsInt(x, 0), Levels.eased(slope, x, 0));
        assertEquals(3, Levels.eased((x, z) -> 3, 5, 5));
    }

    @Test
    void aCliffIsCutAndRaisedByHalves() {
        IntBinaryOperator cliff = (x, z) -> x < 0 ? 0 : 8;
        int[] levels = new int[16];
        for (int i = 0; i < 16; i++) levels[i] = Levels.eased(cliff, i - 8, 0);
        assertEquals(0, levels[0]);
        assertEquals(8, levels[15]);
        for (int i = 1; i < 16; i++) assertTrue(levels[i] >= levels[i - 1] && levels[i] - levels[i - 1] <= Levels.STEP);
        assertTrue(levels[7] > 0 && levels[8] < 8, "the lower side is raised and the upper one cut");
    }

    /** One hill or one hole a chunk wide is not followed; a slope is, where it is. */
    @Test
    void aBumpIsLevelled() {
        assertEquals(2, Levels.smooth((x, z) -> x == 0 && z == 0 ? 8 : 2, 0, 0));
        assertEquals(2, Levels.smooth((x, z) -> x == 0 && z == 0 ? 0 : 2, 0, 0));
        for (int x = 0; x < 8; x++) assertEquals(x, Levels.smooth((a, b) -> a, x, 3));
    }

    /** Whatever the land does, also at once in all directions. */
    @Test
    void noStreetLiesFarAboveTheNext() {
        Random random = new Random(7);
        int[][] land = new int[40][40];
        for (int[] row : land) for (int i = 0; i < row.length; i++) row[i] = random.nextInt(9);
        IntBinaryOperator of = (x, z) -> land[x][z];
        for (int x = 7; x < 32; x++) for (int z = 7; z < 32; z++) {
            int here = Levels.eased(of, x, z);
            assertTrue(here >= 0 && here <= 8);
            assertTrue(Math.abs(here - Levels.eased(of, x + 1, z)) <= Levels.STEP);
            assertTrue(Math.abs(here - Levels.eased(of, x, z + 1)) <= Levels.STEP);
        }
    }
}
