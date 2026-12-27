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
    private long clock;

    public PachinkoRound(long seed, int balls, long now) {
        sim = new PachinkoSim(seed);
        sim.trayBalls = balls;
        clock = now;
    }

    void refill(int balls) {
        sim.trayBalls += balls;
    }

    public int score() {
        return sim.bestScore;
    }

    /** Advance to the requested frame, then optionally launch. Zero power is a sync without a launch.
     * Returns true only for a newly simulated win, never for a replay of an earlier frame. */
    public boolean advance(int next, float power, long now) {
        if (next < frame || next - frame > MAX_BURST || !Float.isFinite(power)
                || power != 0 && (power < 0.25f || power > 1f)) return false;
        // Keep at most three seconds of credit, even if no inputs arrived for a long time.
        long due = Math.max(clock, now - MAX_BURST * FRAME_MS) + (next - frame) * FRAME_MS;
        if (due > now + SYNC_FRAMES * FRAME_MS) return false;
        clock = due;
        boolean won = false;
        while (frame < next) {
            won |= sim.tick() == PachinkoSim.Event.JACKPOT;
            frame++;
        }
        if (power != 0) sim.launch(power); // enforces fire cooldown, tray count and active ball limit
        return won;
    }
}
