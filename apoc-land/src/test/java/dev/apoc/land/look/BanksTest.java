package dev.apoc.land.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Random;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** Which bank lies where, by the heights alone. */
class BanksTest {
    /** Nine columns, drawn with north at the top. */
    private static Banks.Bank at(int... rows) {
        int[][] top = new int[3][3];
        for (int i = 0; i < 9; i++) top[i % 3][i / 3] = rows[i];
        return Banks.at(top, 1, 1, 0, 0).orElse(null);
    }

    private static void is(Direction facing, String shape, Banks.Bank bank) {
        assertEquals(new Banks.Bank(facing, shape), bank);
    }

    @Test
    void itLeansOnTheStep() {
        assertNull(at(5, 5, 5, 5, 5, 5, 5, 5, 5));
        is(Direction.NORTH, "straight", at(5, 5, 5, 5, 5, 5, 6, 6, 6));
        is(Direction.WEST, "straight", at(5, 5, 6, 5, 5, 6, 5, 5, 6));
        is(Direction.SOUTH, "straight", at(6, 6, 6, 5, 5, 5, 4, 4, 4));
        // One block alone is enough: it is as wide as the column.
        is(Direction.EAST, "straight", at(5, 5, 5, 6, 5, 5, 5, 5, 5));
        is(Direction.NORTH, "inner", at(5, 5, 6, 5, 5, 6, 6, 6, 6));
        is(Direction.WEST, "inner", at(6, 6, 6, 5, 5, 6, 5, 5, 6));
        is(Direction.NORTH, "outer", at(5, 5, 5, 5, 5, 5, 5, 5, 6));
        is(Direction.EAST, "outer", at(5, 5, 5, 5, 5, 5, 6, 5, 5));
        is(Direction.SOUTH, "outer", at(6, 5, 5, 5, 5, 5, 5, 5, 5));
    }

    /** Not against a wall of two, not at the brink of a cliff, and nowhere where somebody else has a hand in it. */
    @Test
    void elsewhereThereIsNone() {
        assertNull(at(5, 5, 5, 5, 5, 5, 7, 7, 7));
        is(Direction.NORTH, "straight", at(5, 3, 5, 5, 5, 5, 6, 6, 6));
        assertNull(at(5, 2, 5, 5, 5, 5, 6, 6, 6));
        assertNull(at(Relief.NONE, 5, 5, 5, 5, 5, 6, 6, 6));
    }

    /** A pit is filled but for one corner; over a saddle there is a bank on one side. */
    @Test
    void aPitIsAlmostFilled() {
        assertEquals("inner", at(6, 6, 6, 6, 5, 6, 6, 6, 6).shape());
        assertEquals("inner", at(6, 6, 6, 5, 5, 5, 6, 6, 6).shape());
        assertEquals("outer", at(6, 5, 5, 5, 5, 5, 5, 5, 6).shape());
    }

    /** On any land, where two banks lie side by side at one height, the edge they share is as high on both. */
    @Test
    void twoBesideEachOtherMeet() {
        Random random = new Random(7);
        int met = 0;
        for (int n = 0; n < 300; n++) {
            int[][] top = new int[12][12];
            double a = random.nextDouble() * 1.4 - 0.7, b = random.nextDouble() * 1.4 - 0.7;
            for (int i = 0; i < 12; i++) for (int k = 0; k < 12; k++) top[i][k] = (int) Math.floor(64 + a * i + b * k + 1.2 * Math.sin(i * 0.7 + n) + 1.2 * Math.cos(k * 0.6 + n));
            for (int i = 1; i < 10; i++) for (int k = 1; k < 11; k++) {
                if (top[i][k] != top[i + 1][k] || pit(top, i, k) || pit(top, i + 1, k)) continue;
                Banks.Bank one = Banks.at(top, i, k, i, k).orElse(null), other = Banks.at(top, i + 1, k, i + 1, k).orElse(null);
                if (one == null || other == null) continue;
                met++;
                assertEquals(high(one, 1, 0) + " " + high(one, 1, 1), high(other, 0, 0) + " " + high(other, 0, 1), one + " beside " + other);
            }
        }
        assertEquals(true, met > 2000, "only " + met + " lie beside one another");
    }

    /** All corners high, or two across from each other: there one is left out. */
    private static boolean pit(int[][] top, int i, int k) {
        boolean[] high = new boolean[4];
        for (int c = 0; c < 4; c++) for (int d = 0; d < 4; d++) high[c] |= top[i - 1 + c % 2 + d % 2][k - 1 + c / 2 + d / 2] == top[i][k] + 1;
        return high[0] && high[3] || high[1] && high[2];
    }

    /** Whether the corner in the east ({@code x} 1) or west, south ({@code z} 1) or north of a bank is high, by what it is drawn like. */
    private static boolean high(Banks.Bank bank, int x, int z) {
        assertNotNull(bank);
        Direction behind = bank.facing().getOpposite(), right = bank.facing().getClockWise();
        boolean back = x * 2 - 1 == behind.getStepX() || z * 2 - 1 == behind.getStepZ(), onRight = x * 2 - 1 == right.getStepX() || z * 2 - 1 == right.getStepZ();
        return switch (bank.shape()) {
            case "straight" -> back;
            case "inner" -> back || onRight;
            default -> back && onRight;
        };
    }
}
