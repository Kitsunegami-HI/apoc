package dev.apoc.guns.wear;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WearTest {
    private static void is(double left, double most, Wear wear) {
        assertEquals(left, wear.left(), 1e-9, "left of " + wear);
        assertEquals(most, wear.most(), 1e-9, "most of " + wear);
    }

    @Test
    void itWearsDownToNothing() {
        is(0.9, 1, Wear.NEW.less(0.1));
        is(0, 1, new Wear(0.05, 1).less(0.1));
        is(0.3, 0.8, new Wear(0.6, 0.8).to(0.3));
        is(0.2, 1, new Wear(0.2, 1).to(0.3));
    }

    @Test
    void itLastsForSoManyShotsAndNoMore() {
        for (int shots : new int[] {1, 3, 600, 2500, 20000}) {
            Wear wear = Wear.NEW;
            for (int i = 0; i < shots; i++) {
                assertTrue(wear.left() > 0, "worn out after " + i + " of " + shots);
                wear = wear.less(1.0 / shots);
            }
            assertEquals(0, wear.left(), "after " + shots);
        }
    }

    @Test
    void whatARepairGivesCostsALossOfIt() {
        is(0.65, 0.9625, new Wear(0.5, 1).repaired(0.15, 0.25));
        is(0.65, 1, new Wear(0.5, 1).repaired(0.15, 0));
    }

    @Test
    void itIsGivenNoMoreThanItCanHaveAgain() {
        is(0.9, 0.9, new Wear(0.5, 1).repaired(1, 0.25));
        is(0.9, 0.9, new Wear(0.9, 0.9).repaired(1, 0.25));
        is(1, 1, Wear.NEW.repaired(1, 0.25));
        is(0.5, 0.5, new Wear(0, 1).repaired(1, 1));
    }

    @Test
    void itIsNeverMoreThanItCanBe() {
        is(0.6, 0.6, new Wear(0.9, 0.6));
        is(1, 1, new Wear(3, 2));
        is(0, 0, new Wear(-1, -1));
    }

    @Test
    void howFarItIsPastAPoint() {
        assertEquals(0, new Wear(0.7, 1).past(0.7));
        assertEquals(0, Wear.NEW.past(0.7));
        assertEquals(0.5, new Wear(0.35, 1).past(0.7), 1e-9);
        assertEquals(1, new Wear(0, 1).past(0.7));
        assertEquals(0, new Wear(0, 1).past(0));
    }
}
