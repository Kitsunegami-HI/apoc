package dev.apoc.fx.client;

import net.minecraft.client.Minecraft;

/**
 * The clock every client effect runs on: game ticks counted while a world is open and the game is not paused, plus the
 * frame's partial tick. Effects that follow gameplay stop with a pause and stay in step with what the server scheduled.
 * A double: a float would keep only an eighth of a tick after some fourteen hours of play.
 */
public final class FxClock {
    private static long ticks;
    /** When set, the clock reads this instead (development scenes stop effects on a chosen frame to photograph it). */
    private static @javax.annotation.Nullable Double held;

    private FxClock() {}

    /** Stops the clock at {@code at} ticks (null lets it run again). For development scenes only. */
    public static void hold(@javax.annotation.Nullable Double at) {
        held = at;
    }

    /** Called at the end of each client tick. */
    static void tick(Minecraft mc) {
        if (mc.level != null && !mc.isPaused()) ticks++;
    }

    /** Now, in ticks, with the fraction of this frame. */
    public static double now() {
        if (held != null) return held;
        Minecraft mc = Minecraft.getInstance();
        return ticks + mc.getTimer().getGameTimeDeltaPartialTick(false);
    }

    /** Now, in whole ticks: when an effect that arrives this tick starts. */
    public static long tick() {
        return ticks;
    }
}
