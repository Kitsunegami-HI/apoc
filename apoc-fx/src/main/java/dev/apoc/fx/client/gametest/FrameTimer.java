package dev.apoc.fx.client.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;

/**
 * Development only: frame times before and during an effect, with vsync and the frame cap off while it measures, and
 * how many cells were cut per frame meanwhile.
 */
final class FrameTimer {
    /** Ticks counted as the start: the server's message arriving and the client setting up for it. */
    static final int STARTING = 4;
    private final List<Long> before = new ArrayList<>(), starting = new ArrayList<>(), during = new ArrayList<>();
    private final IntSupplier cells;
    private long lastFrame, cellSum, cellFrames;
    private int peakCells;
    private boolean vsync;
    private int frameCap;

    /** {@code cells}: the cells cut in the last frame. */
    FrameTimer(IntSupplier cells) {
        this.cells = cells;
    }

    /** Vsync and the frame cap off, counts cleared. */
    void begin() {
        Minecraft mc = Minecraft.getInstance();
        vsync = mc.options.enableVsync().get();
        frameCap = mc.options.framerateLimit().get();
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        before.clear();
        starting.clear();
        during.clear();
        cellSum = cellFrames = peakCells = 0;
        lastFrame = 0;
    }

    /**
     * Each frame, by the scene tick {@code t}: before the effect from {@code from}, while it starts (the message
     * arriving, everything set up for it) for {@link #STARTING} ticks from {@code start}, during it after that until {@code end}.
     */
    void frame(int t, int from, int start, int end) {
        boolean isBefore = t >= from && t < start, isStarting = t >= start && t < start + STARTING, isDuring = t >= start + STARTING && t < end;
        long now = System.nanoTime();
        if (lastFrame != 0) {
            if (isBefore) before.add(now - lastFrame);
            else if (isStarting) starting.add(now - lastFrame);
            else if (isDuring) {
                during.add(now - lastFrame);
                int c = cells.getAsInt();
                cellSum += c;
                cellFrames++;
                peakCells = Math.max(peakCells, c);
            }
        }
        lastFrame = now;
    }

    /** The settings back as they were; the result. */
    String end() {
        Minecraft mc = Minecraft.getInstance();
        mc.options.enableVsync().set(vsync);
        mc.options.framerateLimit().set(frameCap);
        return String.format("without it %s; starting (the first %d ticks) %s; with it %s; cells per frame %d on average, %d at most",
                stats(before), STARTING, stats(starting), stats(during),
                cellFrames == 0 ? 0 : cellSum / cellFrames, peakCells);
    }

    private static String stats(List<Long> frames) {
        if (frames.isEmpty()) return "no frames";
        long[] f = frames.stream().mapToLong(Long::longValue).sorted().toArray();
        double avg = Arrays.stream(f).average().orElse(0) / 1e6;
        double p99 = f[Math.min(f.length - 1, (int) (f.length * 0.99))] / 1e6, max = f[f.length - 1] / 1e6;
        return String.format("%d frames, %.2f ms average, %.2f ms 99th percentile, %.2f ms slowest", f.length, avg, p99, max);
    }
}
