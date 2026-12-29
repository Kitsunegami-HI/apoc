package dev.apoc.raid.arcade;

/**
 * Replays launch inputs against the same deterministic simulation as the screen. The client clock only
 * locates a launch within the stream. It cannot award balls, decide a win, or run ahead of real time.
 */
public final class PachinkoRound {
    public static final int SYNC_FRAMES = 40;
    private static final int MAX_BURST = 3 * SYNC_FRAMES;
    private static final int FRAME_MS = 25; // two simulation steps per client tick

    private final PachinkoSim sim;
    private int frame;
    private final long start;
    private boolean lost;

    public PachinkoRound(long seed, int balls, long now) {
        sim = new PachinkoSim(seed);
        sim.trayBalls = balls;
        start = now;
    }

    void refill(int balls) {
        sim.trayBalls += balls;
    }

    /** Whether the screen is ahead of what can have been played: nothing it says from then on is followed. */
    boolean lost() {
        return lost;
    }

    public int score() {
        return sim.bestScore;
    }

    /** Advance to the requested frame, then optionally launch. Zero power is a sync without a launch.
     * Returns true only for a newly simulated win, never for a replay of an earlier frame. */
    public boolean advance(int next, float power, long now) {
        if (next < frame || !Float.isFinite(power) || power != 0 && (power < 0.25f || power > 1f)) return false;
        // By the time since the round began: what a slow connection held back and delivers all at once still counts.
        if (next - frame > MAX_BURST || (long) next * FRAME_MS > now - start + SYNC_FRAMES * FRAME_MS) {
            lost = true;
            return false;
        }
        boolean won = false;
        while (frame < next) {
            won |= sim.tick() == PachinkoSim.Event.JACKPOT;
            frame++;
        }
        if (power != 0) sim.launch(power); // enforces fire cooldown, tray count and active ball limit
        return won;
    }
}
