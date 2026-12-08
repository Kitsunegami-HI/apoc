package dev.apoc.fx.client;

import dev.apoc.fx.CameraShot;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFocus;

/**
 * Where the server's payloads land on the client (on the main thread). Also the client-side way in: a client feature
 * can play the same effects for its own player without the server.
 */
public final class FxClient {
    private FxClient() {}

    public static void play(CameraShot shot) {
        CameraDirector.play(shot);
    }

    public static void stopShot() {
        CameraDirector.stop();
    }

    public static void cover(ScreenCover cover) {
        ScreenState.cover(cover);
    }

    public static void blur(ScreenBlur blur) {
        ScreenState.blur(blur);
    }

    public static void focus(ScreenFocus focus) {
        ScreenState.focus(focus);
    }

    public static void clearScreen() {
        ScreenState.clear();
    }

    /** Ends everything at once: leaving the world. */
    public static void reset() {
        ScreenState.clear();
        CameraDirector.reset();
    }

    /**
     * A new level or a new player object: changing dimension, or respawning. What points into the old world ends (the
     * camera shot, depth of field); what only lies over the screen (the cover, the blur) runs on to its end, so a
     * cover can hide a move to another dimension and fade out on the far side.
     */
    public static void changeLevel() {
        ScreenState.changeLevel();
        CameraDirector.reset();
    }
}
