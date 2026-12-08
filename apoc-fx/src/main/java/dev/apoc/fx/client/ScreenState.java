package dev.apoc.fx.client;

import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFocus;
import javax.annotation.Nullable;

/** The screen effects showing on this client, one of each kind; a new one of a kind replaces the old. */
public final class ScreenState {
    static @Nullable Timed<ScreenCover> cover;
    static @Nullable Timed<ScreenBlur> blur;
    static @Nullable Timed<ScreenFocus> focus;

    private ScreenState() {}

    public static void cover(ScreenCover c) {
        cover = Timed.now(c, c.timing());
    }

    public static void blur(ScreenBlur b) {
        blur = Timed.now(b, b.timing());
    }

    public static void focus(ScreenFocus f) {
        focus = Timed.now(f, f.timing());
    }

    public static void clear() {
        cover = null;
        blur = null;
        focus = null;
    }

    /** The level changes: depth of field focuses on a point in the old one, so it ends; the cover and blur stay. */
    static void changeLevel() {
        focus = null;
    }

    /**
     * Drops what has run its course; called each client tick, after the clock. While the "loading terrain" screen of a
     * change of dimension is up ({@code loading}), a cover that is already full stays where it is on its timeline: the
     * new world may take longer to load than the cover was to stay full, and its fade-out must show the new world,
     * not the loading screen. It goes on once the screen closes.
     */
    static void tick(boolean loading) {
        if (loading && cover != null && cover.age() >= cover.timing().fullAt()) cover = cover.later(1);
        if (cover != null && cover.finished()) cover = null;
        if (blur != null && blur.finished()) blur = null;
        if (focus != null && focus.finished()) focus = null;
    }

    public static @Nullable Timed<ScreenCover> cover() {
        return cover;
    }

    public static @Nullable Timed<ScreenBlur> blur() {
        return blur;
    }

    public static @Nullable Timed<ScreenFocus> focus() {
        return focus;
    }
}
