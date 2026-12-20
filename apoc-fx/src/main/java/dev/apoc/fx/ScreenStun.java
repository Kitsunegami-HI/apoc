package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Acoustic concussion / stun post-processing: orbiting double-vision ghosting, radial peripheral smear blur, dazed
 * desaturated tone, and a damped camera shock kick followed by groggy sway.
 *
 * <p>Priority rule: when triggered alongside a blinding {@link ScreenFlash}, blindness takes strict visual priority
 * (concussion never muddies the monochrome impact frames and defers burning down {@code holdTicks} while the player is
 * held in blackout), taking over cleanly as sight returns.
 *
 * @param strength  0–1 peak concussion intensity
 * @param holdTicks ticks held at peak concussion once visible
 * @param fadeTicks ticks to ease smoothly back to clear vision (at least {@link #MIN_FADE})
 */
public record ScreenStun(float strength, int holdTicks, int fadeTicks) {
    /** Minimum fade-out ticks so recovery always eases smoothly back to clear vision. */
    public static final int MIN_FADE = 10;

    public static final StreamCodec<ByteBuf, ScreenStun> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, ScreenStun::strength,
            ByteBufCodecs.VAR_INT, ScreenStun::holdTicks,
            ByteBufCodecs.VAR_INT, ScreenStun::fadeTicks,
            ScreenStun::new);

    public ScreenStun {
        if (!Float.isFinite(strength)) strength = 0f;
        strength = Math.clamp(strength, 0f, 1f);
        holdTicks = Math.max(0, holdTicks);
        fadeTicks = Math.max(MIN_FADE, fadeTicks);
    }

    public static ScreenStun of(float strength, int holdTicks, int fadeTicks) {
        return new ScreenStun(strength, holdTicks, fadeTicks);
    }
}
