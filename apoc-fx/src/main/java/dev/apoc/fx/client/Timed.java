package dev.apoc.fx.client;

import dev.apoc.fx.Envelope;

/** An effect and the tick it started on. */
public record Timed<T>(T effect, Envelope timing, long start) {
    public static <T> Timed<T> now(T effect, Envelope timing) {
        return new Timed<>(effect, timing, FxClock.tick());
    }

    /** Ticks since it started, with this frame's fraction. */
    public float age() {
        return (float) (FxClock.now() - start);
    }

    public float weight() {
        return timing.weight(age());
    }

    public boolean finished() {
        return timing.finished(age());
    }

    /** The same effect started {@code ticks} later: it stands still on its timeline for that long. */
    public Timed<T> later(long ticks) {
        return new Timed<>(effect, timing, start + ticks);
    }
}
