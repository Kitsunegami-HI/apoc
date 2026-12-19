package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server side: full-screen effects for one player. Each returns false if the player's client does not have apoc-fx.
 * A new effect of a kind replaces the one of that kind already showing.
 */
public final class ScreenFx {
    private ScreenFx() {}

    /** Fades the screen to a colour and back; teleport during {@link Envelope#fullAt()}–{@link Envelope#fullUntil()}. */
    public static boolean cover(ServerPlayer player, ScreenCover cover) {
        return CameraShots.send(player, new FxPayloads.Cover(cover));
    }

    /** Blurs the whole view. */
    public static boolean blur(ServerPlayer player, ScreenBlur blur) {
        return CameraShots.send(player, new FxPayloads.Blur(blur));
    }

    /** Depth of field around a point. */
    public static boolean focus(ServerPlayer player, ScreenFocus focus) {
        return CameraShots.send(player, new FxPayloads.Focus(focus));
    }

    /** A monochrome impact flash followed by a pitch-black screen recovering smoothly to clear. */
    public static boolean flash(ServerPlayer player, ScreenFlash flash) {
        return CameraShots.send(player, new FxPayloads.Flash(flash));
    }

    /** Acoustic concussion post-processing (double-vision, radial blur, camera sway); defers to blinding flashes. */
    public static boolean stun(ServerPlayer player, ScreenStun stun) {
        return CameraShots.send(player, new FxPayloads.Stun(stun));
    }

    /** Ends every screen effect now. */
    public static boolean clear(ServerPlayer player) {
        return CameraShots.send(player, new FxPayloads.ClearScreen());
    }
}
