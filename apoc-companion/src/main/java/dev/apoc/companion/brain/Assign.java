package dev.apoc.companion.brain;

import java.util.Arrays;

/**
 * Hands out jobs, one to each companion and each to one (the squad AI plan, 一: 统一分给队员，一人一件), so that the fits
 * add up to the most: {@code score[m][j]} is how well companion {@code m} fits job {@code j}, {@link #CANNOT} where she
 * cannot do it. The job she is on counts {@code keep} more for her, so a new one must be clearly better before she
 * changes (不来回换活). A job's weight (an order, someone to help up) is in its scores, so it is filled before the rest.
 *
 * <p>Exact for a squad's few companions (a search that drops what cannot beat the best so far); past {@link #EXACT}
 * companions, each in turn takes the best job left.
 */
public final class Assign {
    /** A job she cannot do. */
    public static final double CANNOT = Double.NEGATIVE_INFINITY;
    /** What a companion with no job counts: less than any job she can do, so all who can work do. */
    static final double IDLE = -1000;
    /** Up to how many companions the search is exact. */
    static final int EXACT = 7;

    private Assign() {}

    /**
     * @param score how well each companion fits each job ({@link #CANNOT}: she cannot)
     * @param kept  the job each is on now (an index into the jobs), or -1
     * @param keep  how much more the job she is on counts for her
     * @return the job of each companion, or -1 for none
     */
    public static int[] best(double[][] score, int[] kept, double keep) {
        int members = score.length, jobs = members == 0 ? 0 : score[0].length;
        double[][] s = new double[members][jobs];
        double[] most = new double[members];
        for (int m = 0; m < members; m++) {
            most[m] = IDLE;
            for (int j = 0; j < jobs; j++) {
                s[m][j] = score[m][j] == CANNOT ? CANNOT : score[m][j] + (kept[m] == j ? keep : 0);
                most[m] = Math.max(most[m], s[m][j]);
            }
        }
        if (members > EXACT) return greedy(s);
        Search search = new Search(s, most);
        search.go(0, 0, new boolean[jobs], new int[members]);
        return search.best;
    }

    private static final class Search {
        final double[][] s;
        final double[] most;
        /** What the companions from each on can add at most. */
        final double[] rest;
        int[] best;
        double bestTotal = Double.NEGATIVE_INFINITY;

        Search(double[][] s, double[] most) {
            this.s = s;
            this.most = most;
            this.rest = new double[most.length + 1];
            for (int m = most.length - 1; m >= 0; m--) rest[m] = rest[m + 1] + most[m];
            this.best = new int[most.length];
            Arrays.fill(best, -1);
        }

        void go(int m, double total, boolean[] taken, int[] chosen) {
            if (total + rest[m] <= bestTotal) return;
            if (m == s.length) {
                bestTotal = total;
                best = chosen.clone();
                return;
            }
            // The better jobs first, so a good total is found early and the rest cut short.
            Integer[] order = new Integer[s[m].length];
            for (int j = 0; j < order.length; j++) order[j] = j;
            Arrays.sort(order, (a, b) -> Double.compare(s[m][b], s[m][a]));
            for (int j : order) {
                if (taken[j] || s[m][j] == CANNOT) continue;
                taken[j] = true;
                chosen[m] = j;
                go(m + 1, total + s[m][j], taken, chosen);
                taken[j] = false;
            }
            chosen[m] = -1;
            go(m + 1, total + IDLE, taken, chosen);
        }
    }

    /** Each in turn, the companion and job that fit best of those left. */
    private static int[] greedy(double[][] s) {
        int members = s.length, jobs = s[0].length;
        int[] out = new int[members];
        Arrays.fill(out, -1);
        boolean[] done = new boolean[members], taken = new boolean[jobs];
        for (int round = 0; round < Math.min(members, jobs); round++) {
            int bm = -1, bj = -1;
            double most = CANNOT;
            for (int m = 0; m < members; m++) {
                if (done[m]) continue;
                for (int j = 0; j < jobs; j++) {
                    if (!taken[j] && s[m][j] > most) {
                        most = s[m][j];
                        bm = m;
                        bj = j;
                    }
                }
            }
            if (bm < 0) break;
            out[bm] = bj;
            done[bm] = true;
            taken[bj] = true;
        }
        return out;
    }
}
