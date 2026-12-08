package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The three parts of an effect's life, in game ticks: fading in, holding, fading out. Effects that follow gameplay run
 * on game ticks plus the frame's partial tick, so they stop when the game pauses and line up with what the server
 * schedules (damage, sounds). A part of 0 ticks is a hard cut.
 */
public record Envelope(int in, int hold, int out) {
    public static final StreamCodec<ByteBuf, Envelope> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Envelope::in,
            ByteBufCodecs.VAR_INT, Envelope::hold,
            ByteBufCodecs.VAR_INT, Envelope::out,
            Envelope::new);

    public Envelope {
        if (in < 0 || hold < 0 || out < 0) throw new IllegalArgumentException("negative duration: " + in + "/" + hold + "/" + out);
    }

    public int duration() {
        return in + hold + out;
    }

    /** When the effect is fully on (the end of the fade-in). */
    public int fullAt() {
        return in;
    }

    /** When it starts to fade out. */
    public int fullUntil() {
        return in + hold;
    }

    /**
     * How much of the effect shows {@code t} ticks after it started: 0 before and after, 1 while held, eased in between
     * (smoothstep, so it leaves and arrives with no jump in speed).
     */
    public float weight(float t) {
        if (t < 0 || t >= duration()) return 0;
        if (t < in) return smooth(t / in);
        if (t < in + hold) return 1;
        return out == 0 ? 0 : smooth(1 - (t - in - hold) / out);
    }

    public boolean finished(float t) {
        return t >= duration();
    }

    static float smooth(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
