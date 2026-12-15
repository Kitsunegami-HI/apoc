package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A blinding tactical or spell flash: plays a single brief black-and-white impact frame sequence
 * ({@link #IMPACT_TICKS} ticks, derived from the world depth and scene luminance around {@code source}), collapses into
 * a pitch-black screen scaled by {@code strength} for {@code holdTicks}, and recovers smoothly back to clear over
 * {@code fadeTicks}.
 *
 * <p>Photosensitivity rules: repeated flashes while already blinded never replay the bright impact frames (they only
 * extend and top up the blackout cleanly), and vanilla's {@code hideLightningFlash} option suppresses the impact frames
 * in favour of a smooth fade into darkness.
 *
 * @param source    light origin used to project the radial impact burst and backlit silhouettes
 * @param strength  0–1 peak blinding intensity ({@code 1} = total blackout; below {@link #IMPACT_THRESHOLD} skips the bright impact)
 * @param holdTicks ticks held at peak darkness after the impact
 * @param fadeTicks ticks to ease back to clear vision (at least {@link #MIN_FADE})
 */
public record ScreenFlash(CameraPoint source, float strength, int holdTicks, int fadeTicks) {
    /** Total length of the 3-beat monochrome impact sequence (2 ticks each beat). */
    public static final int IMPACT_TICKS = 6;
    /** Minimum fade duration for transitions without the impact beat or when recovering. */
    public static final int MIN_FADE = 6;
    /** Minimum strength required to trigger the bright monochrome impact beats on a fresh hit. */
    public static final float IMPACT_THRESHOLD = 0.5f;

    public static final StreamCodec<ByteBuf, ScreenFlash> STREAM_CODEC = StreamCodec.composite(
            CameraPoint.STREAM_CODEC, ScreenFlash::source,
            ByteBufCodecs.FLOAT, ScreenFlash::strength,
            ByteBufCodecs.VAR_INT, ScreenFlash::holdTicks,
            ByteBufCodecs.VAR_INT, ScreenFlash::fadeTicks,
            ScreenFlash::new);

    public ScreenFlash {
        if (!Float.isFinite(strength)) strength = 0f;
        strength = Math.clamp(strength, 0f, 1f);
        holdTicks = Math.max(0, holdTicks);
        fadeTicks = Math.max(MIN_FADE, fadeTicks);
    }

    /** Full-strength flashbang blind: impact burst -> pitch-black hold -> smooth recovery. */
    public static ScreenFlash blind(CameraPoint source, int holdTicks, int fadeTicks) {
        return new ScreenFlash(source, 1f, holdTicks, fadeTicks);
    }

    public static ScreenFlash of(CameraPoint source, float strength, int holdTicks, int fadeTicks) {
        return new ScreenFlash(source, strength, holdTicks, fadeTicks);
    }
}
