package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One camera shot: the view leaves the player for a while, looks from {@code from} at {@code lookAt}, and comes back
 * smoothly. No black screen and no camera entity: the player's own entity, physics and position syncing carry on; only
 * this player's view moves. Built with {@link #of} and the methods below, played with {@link CameraShots#play}.
 *
 * <p>Defaults: 24 ticks in, 60 held, 24 out; controls locked and the HUD hidden; no letterbox, no grade.
 */
public record CameraShot(CameraPoint from, CameraPoint lookAt, Envelope timing, int flags) {
    public static final int KEEP_CONTROL = 1, KEEP_HUD = 2, LETTERBOX = 4, CINEMA = 8;

    public static final StreamCodec<ByteBuf, CameraShot> STREAM_CODEC = StreamCodec.composite(
            CameraPoint.STREAM_CODEC, CameraShot::from,
            CameraPoint.STREAM_CODEC, CameraShot::lookAt,
            Envelope.STREAM_CODEC, CameraShot::timing,
            ByteBufCodecs.VAR_INT, CameraShot::flags,
            CameraShot::new);

    public static CameraShot of(CameraPoint from, CameraPoint lookAt) {
        return new CameraShot(from, lookAt, new Envelope(24, 60, 24), 0);
    }

    /** The three parts, in ticks; an in or out of 0 is a hard cut. */
    public CameraShot timing(int in, int hold, int out) {
        return new CameraShot(from, lookAt, new Envelope(in, hold, out), flags);
    }

    /** Leaves the controls with the player, who can move while watching; the way back follows them. */
    public CameraShot keepControl() {
        return with(KEEP_CONTROL);
    }

    /** Keeps the HUD while the camera is away. */
    public CameraShot keepHud() {
        return with(KEEP_HUD);
    }

    /** Black bars top and bottom, sliding in and out with the shot. */
    public CameraShot letterbox() {
        return with(LETTERBOX);
    }

    /** A film grade (less saturation, more contrast, cool shadows, a vignette) fading with the shot. */
    public CameraShot cinema() {
        return with(CINEMA);
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    private CameraShot with(int flag) {
        return new CameraShot(from, lookAt, timing, flags | flag);
    }
}
