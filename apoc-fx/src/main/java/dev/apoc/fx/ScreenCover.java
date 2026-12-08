package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The whole screen fading to a colour and back, over the HUD too: to hide a teleport or a change of scene. While it is
 * full ({@link Envelope#fullAt()} to {@link Envelope#fullUntil()}, in ticks from when it was sent) the server can move
 * the player unseen, to another dimension too: the cover outlasts the change of dimension, covers the "loading terrain"
 * screen and stands still on its timeline while that screen is up, so it fades out on the far side only once the new
 * world shows, however long that takes. It does not outlast a death: respawning ends it.
 *
 * <p>Fading in and out take at least {@link #MIN_FADE} ticks each: a slow change, never a flash.
 *
 * @param rgb the colour, 0xRRGGBB
 */
public record ScreenCover(int rgb, Envelope timing) {
    public static final int MIN_FADE = 6;
    public static final StreamCodec<ByteBuf, ScreenCover> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, ScreenCover::rgb,
            Envelope.STREAM_CODEC, ScreenCover::timing,
            ScreenCover::new);

    public ScreenCover {
        timing = new Envelope(Math.max(MIN_FADE, timing.in()), timing.hold(), Math.max(MIN_FADE, timing.out()));
    }

    public static ScreenCover white(int in, int hold, int out) {
        return new ScreenCover(0xFFFFFF, new Envelope(in, hold, out));
    }

    public static ScreenCover black(int in, int hold, int out) {
        return new ScreenCover(0x000000, new Envelope(in, hold, out));
    }
}
