package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The whole view blurred: a blow to the head, a faint, waking up. Only a neighbourhood average of the picture, so
 * nothing stays fixed on the screen while the world turns.
 *
 * @param strength 0–1: how far each pixel is averaged with its neighbours (1 reaches 2% of the screen height)
 */
public record ScreenBlur(float strength, Envelope timing) {
    public static final StreamCodec<ByteBuf, ScreenBlur> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, ScreenBlur::strength,
            Envelope.STREAM_CODEC, ScreenBlur::timing,
            ScreenBlur::new);

    public ScreenBlur {
        strength = Math.clamp(strength, 0, 1);
    }

    public static ScreenBlur of(float strength, int in, int hold, int out) {
        return new ScreenBlur(strength, new Envelope(in, hold, out));
    }
}
