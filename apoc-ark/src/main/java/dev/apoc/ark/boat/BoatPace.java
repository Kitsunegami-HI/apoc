package dev.apoc.ark.boat;

/**
 * When, on the server's count of ticks, a client draws a boat: a little behind the last word of it that came, so that the
 * next is there before it is wanted. The server's ticks come as fast as the server is, and in fits: this follows its real
 * pace, keeps back no more than the line's unevenness asks for, and glides on, ever slower, when nothing comes. It only
 * ever changes speed gently: what is drawn neither stops dead nor leaps. Arithmetic alone, one step a client tick.
 */
final class BoatPace {
    /** Client ticks looked back on: for the pace, and for how late a word may be. */
    private static final int PACE = 60, LATE = 40;
    /** Ticks without a word that are the line's unevenness; more are a stall, which is caught up with, not kept room for. */
    private static final int STALL = 4;
    /** Ticks kept in hand at the latest word. */
    private static final double SPARE = 0.5;
    /** How far past the last word it glides at the very most, in ticks. */
    static final double GLIDE = 30;
    /** The most its speed changes in a tick, in ticks a tick. */
    private static final double GENTLY = 0.04;
    /** Further off than this it starts anew: the boat lay still meanwhile, and nothing was said of it. */
    private static final double ANEW = 200;

    private final int[] heard = new int[PACE];
    private final boolean[] silent = new boolean[PACE], spoke = new boolean[PACE];
    private int ticks, newest = Integer.MIN_VALUE, silence;
    private boolean news;
    private double at = Double.NaN, rate = 1, pace = 1;

    /** Word of the boat at the server's {@code tick}. */
    void came(int tick) {
        newest = Math.max(newest, tick);
        news = true;
    }

    /** One client tick on: the time to draw the boat at. Only once something came. */
    double next() {
        if (Double.isNaN(at) || Math.abs(newest - at) > ANEW) start();
        silence = news ? 0 : silence + 1;
        int now = ticks++ % PACE;
        heard[now] = newest;
        spoke[now] = news;
        silent[now] = silence > STALL;
        if (silence == STALL + 1) for (int age = 1; age <= STALL; age++) silent[Math.floorMod(ticks - 1 - age, PACE)] = true;
        news = false;
        pace += (pace() - pace) * 0.1;
        double off = inHand() - SPARE, want = pace + Math.clamp(off * 0.08, -0.15, off > 60 ? 1 : 0.5), past = at - newest;
        if (past > 0) want = Math.min(want, pace * (1 - past / GLIDE));
        rate += Math.clamp(want - rate, -GENTLY, GENTLY);
        return at += Math.max(0, rate);
    }

    private void start() {
        at = newest - 1 - SPARE;
        rate = pace = 1;
        ticks = silence = 0;
    }

    /** The server's ticks to one of the client's, from the first word to the last of those looked back on. */
    private double pace() {
        int n = Math.min(ticks, PACE), first = -1, last = -1;
        for (int age = 0; age < n; age++) {
            if (!spoke[Math.floorMod(ticks - 1 - age, PACE)]) continue;
            if (last < 0) last = age;
            first = age;
        }
        if (first - last < 20) return pace;
        return Math.clamp((double) (heard[Math.floorMod(ticks - 1 - last, PACE)] - heard[Math.floorMod(ticks - 1 - first, PACE)]) / (first - last), 0.2, 1.5);
    }

    /** How many ticks will have been in hand when it was tightest, had it been as far behind all along as at the end of this tick. */
    private double inHand() {
        double least = Double.MAX_VALUE;
        for (int age = 0; age < Math.min(ticks, LATE); age++) {
            int i = Math.floorMod(ticks - 1 - age, PACE);
            if (!silent[i]) least = Math.min(least, heard[i] - (at - pace * (age - 1)));
        }
        return least == Double.MAX_VALUE ? newest - at : least;
    }

    double at() {
        return at;
    }

    /** How far behind the last word it is, in ticks. */
    double behind() {
        return newest - at;
    }
}
