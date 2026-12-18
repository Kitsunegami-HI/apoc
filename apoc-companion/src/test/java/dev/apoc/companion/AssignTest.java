package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.Assign;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Handing out jobs (the squad AI plan, 一: 统一分给队员，一人一件): one each and each to one, the fits adding up to the
 * most (not each taking her own best in turn); what she cannot do left to others; a job that weighs more filled first;
 * and the job she is on kept until another is clearly better, so two who fit two jobs about as well do not swap back and
 * forth.
 */
class AssignTest {
    private static final double X = Assign.CANNOT;

    @Test
    void theFitsAddUpToTheMost() {
        // The first fits job 0 a little better than job 1, but only she can do job 1 well.
        double[][] score = {{1.0, 0.9}, {0.95, 0.1}};
        assertArrayEquals(new int[] {1, 0}, Assign.best(score, new int[] {-1, -1}, 0));
    }

    @Test
    void oneEachAndEachToOne() {
        Random random = new Random(7);
        for (int round = 0; round < 200; round++) {
            int members = 1 + random.nextInt(5), jobs = 1 + random.nextInt(7);
            double[][] score = new double[members][jobs];
            for (double[] row : score) for (int j = 0; j < jobs; j++) row[j] = random.nextInt(5) == 0 ? X : random.nextDouble();
            int[] none = new int[members];
            java.util.Arrays.fill(none, -1);
            int[] got = Assign.best(score, none, 0);
            Set<Integer> taken = new HashSet<>();
            for (int m = 0; m < members; m++) {
                if (got[m] < 0) continue;
                assertTrue(taken.add(got[m]), "job " + got[m] + " given twice");
                assertTrue(score[m][got[m]] != X, "a job given to one who cannot do it");
            }
            // None idle while a job she could do is left undone.
            for (int m = 0; m < members; m++) {
                if (got[m] >= 0) continue;
                for (int j = 0; j < jobs; j++) if (score[m][j] != X) assertTrue(taken.contains(j), "idle with job " + j + " she could do undone");
            }
        }
    }

    @Test
    void whatSheCannotDoGoesToAnother() {
        double[][] score = {{X, 0.2}, {0.1, 0.9}};
        assertArrayEquals(new int[] {1, 0}, Assign.best(score, new int[] {-1, -1}, 0));
        double[][] none = {{X, X}};
        assertArrayEquals(new int[] {-1}, Assign.best(none, new int[] {-1}, 0), "given what she cannot do");
    }

    @Test
    void aWeightierJobIsFilledFirst() {
        // Someone to help up (100 more) and two places; the one nearer the downed is the worse fit for the places.
        double[][] score = {{10.9, 10.8, 100.2}, {10.3, 10.2, 100.5}};
        int[] got = Assign.best(score, new int[] {0, 1}, 0.3);
        assertEquals(2, got[1], "the one nearer did not go to help");
        assertEquals(0, got[0]);
    }

    @Test
    void theJobSheIsOnIsKeptUntilAnotherIsClearlyBetter() {
        int[] kept = {0, 1};
        Random random = new Random(3);
        int swaps = 0;
        for (int round = 0; round < 100; round++) {
            // Two jobs both fit about as well, what each fits best flickering from round to round.
            double a = 1 + random.nextDouble() * 0.2, b = 1 + random.nextDouble() * 0.2;
            double[][] score = {{a, b}, {b, a}};
            int[] got = Assign.best(score, kept, 0.3);
            if (got[0] != kept[0]) swaps++;
            kept = got;
        }
        assertEquals(0, swaps, "they swapped jobs back and forth");
        // Clearly better: they swap, once.
        int[] got = Assign.best(new double[][] {{1.0, 2.0}, {2.0, 1.0}}, new int[] {0, 1}, 0.3);
        assertArrayEquals(new int[] {1, 0}, got);
    }

    @Test
    void manyCompanionsStillGetOneEach() {
        int members = 10, jobs = 12;
        double[][] score = new double[members][jobs];
        for (int m = 0; m < members; m++) for (int j = 0; j < jobs; j++) score[m][j] = (m * 7 + j * 3) % 11 / 10.0;
        int[] got = Assign.best(score, new int[members], 0);
        Set<Integer> taken = new HashSet<>();
        for (int j : got) assertTrue(j >= 0 && taken.add(j), "past the exact search, a job given twice or none: " + j);
    }
}
