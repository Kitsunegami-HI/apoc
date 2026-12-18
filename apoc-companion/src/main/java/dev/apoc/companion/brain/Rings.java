package dev.apoc.companion.brain;

import java.util.List;

/** Handing out ways round a ring so that, all together, they turn the least from the ways they had. */
final class Rings {
    /** Up to how many the search is exact; past it, in order. */
    static final int EXACT = 6;

    private Rings() {}

    /** For each of {@code had} (degrees), which of {@code ring} is hers, so that the turns add up to the least. */
    static int[] least(List<Float> had, List<Float> ring) {
        int n = had.size();
        int[] best = new int[n];
        for (int i = 0; i < n; i++) best[i] = i;
        if (n > EXACT) return best;
        double[] most = {Double.MAX_VALUE};
        search(had, ring, 0, new boolean[n], new int[n], 0, most, best);
        return best;
    }

    private static void search(List<Float> had, List<Float> ring, int i, boolean[] taken, int[] chosen, double sum, double[] most, int[] best) {
        if (sum >= most[0]) return;
        if (i == had.size()) {
            most[0] = sum;
            System.arraycopy(chosen, 0, best, 0, chosen.length);
            return;
        }
        for (int r = 0; r < ring.size(); r++) {
            if (taken[r]) continue;
            taken[r] = true;
            chosen[i] = r;
            search(had, ring, i + 1, taken, chosen, sum + Math.abs(Formation.wrap(had.get(i) - ring.get(r))), most, best);
            taken[r] = false;
        }
    }
}
