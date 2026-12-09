package dev.apoc.fx.client.dissolve;

import java.util.List;

/**
 * How fine ghost blocks are cut when a new group arrives, all ghosts sharing one budget of cells. Everyone goes down a
 * level together rather than the first ones taking it all: the level starts where the number of blocks puts it, and
 * while the ghosts already there and the new ones do not fit, all of them go one level coarser. At the coarsest, as many
 * of the new blocks as fit get a ghost (in the order given) and the rest only throw sparks. Plain numbers, so it can be
 * tested without a game.
 */
final class GhostBudget {
    /** Levels of detail, finest first: 0 to {@code LEVELS - 1}. */
    static final int LEVELS = DissolveMesh.Detail.values().length;

    /**
     * The plan: every ghost (old and new) is cut at {@code level} or coarser; the first {@code accepted} new blocks get
     * a ghost, the rest throw sparks.
     */
    record Plan(int level, int accepted) {}

    private GhostBudget() {}

    /**
     * @param budget    cells all ghosts may hold
     * @param live      for each ghost already showing: its cells at each level, and its level now ({@code [LEVELS]} is the level)
     * @param incoming  for each new block: its cells at each level
     * @param start     the level the number of blocks dissolving at once calls for
     */
    static Plan plan(int budget, List<int[]> live, List<int[]> incoming, int start) {
        for (int level = start; level < LEVELS; level++) {
            long total = liveCells(live, level);
            for (int[] c : incoming) total += c[level];
            if (total <= budget) return new Plan(level, incoming.size());
        }
        int coarsest = LEVELS - 1;
        long total = liveCells(live, coarsest);
        int accepted = 0;
        for (int[] c : incoming) {
            if (total + c[coarsest] > budget) break;
            total += c[coarsest];
            accepted++;
        }
        return new Plan(coarsest, accepted);
    }

    /** The cells of the ghosts already showing once each is at {@code level} or coarser. */
    static long liveCells(List<int[]> live, int level) {
        long total = 0;
        for (int[] c : live) total += c[Math.max(c[LEVELS], level)];
        return total;
    }
}
