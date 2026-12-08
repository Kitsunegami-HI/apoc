package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Depth of field: the view stays sharp at the distance of {@code focus} and blurs nearer and further away, as a lens
 * does. Read from the depth of the world as it was drawn, so it needs nothing from the scene and works over shader packs.
 * The sky counts as far away.
 *
 * @param focus    what to keep sharp; its distance from the camera is taken each frame
 * @param depth    how many blocks before and behind the focus stay sharp
 * @param strength 0–1: the most blur, reached well away from the sharp band (1 reaches 2% of the screen height)
 */
public record ScreenFocus(CameraPoint focus, float depth, float strength, Envelope timing) {
    public static final StreamCodec<ByteBuf, ScreenFocus> STREAM_CODEC = StreamCodec.composite(
            CameraPoint.STREAM_CODEC, ScreenFocus::focus,
            ByteBufCodecs.FLOAT, ScreenFocus::depth,
            ByteBufCodecs.FLOAT, ScreenFocus::strength,
            Envelope.STREAM_CODEC, ScreenFocus::timing,
            ScreenFocus::new);

    public ScreenFocus {
        depth = Math.max(0, depth);
        strength = Math.clamp(strength, 0, 1);
    }

    public static ScreenFocus on(CameraPoint focus, float depth, float strength, int in, int hold, int out) {
        return new ScreenFocus(focus, depth, strength, new Envelope(in, hold, out));
    }
}
