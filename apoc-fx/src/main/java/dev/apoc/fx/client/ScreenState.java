package dev.apoc.fx.client;

import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.ScreenStun;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;

/** The screen effects showing on this client, one of each kind; a new one of a kind replaces the old. */
public final class ScreenState {
    static @Nullable Timed<ScreenCover> cover;
    static @Nullable Timed<ScreenBlur> blur;
    static @Nullable Timed<ScreenFocus> focus;
    static final FlashState FLASH = new FlashState();
    static final StunState STUN = new StunState();
    private static int flashCount;
    private static int stunCount;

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

    public static void flash(ScreenFlash f) {
        Minecraft mc = Minecraft.getInstance();
        boolean steady = mc.options != null && mc.options.hideLightningFlash().get();
        FLASH.trigger(f, FxClock.now(), steady, ((++flashCount) * 0.61803399f) % 1.0f);
    }

    public static void stun(ScreenStun s) {
        double now = FxClock.now();
        STUN.trigger(s, now, FLASH.blindHoldEndTick(now), ((++stunCount) * 0.61803399f) % 1.0f);
    }

    public static void clear() {
        cover = null;
        blur = null;
        focus = null;
        FLASH.clear();
        STUN.clear();
    }

    /** The level changes: depth of field focuses on a point in the old one, so it ends; the cover, blur, flash and stun stay. */
    static void changeLevel() {
        focus = null;
        FLASH.changeLevel(FxClock.now());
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
        double now = FxClock.now();
        FLASH.tick(now);
        STUN.tick(now);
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

    public static FlashState.Sample flashSample() {
        return FLASH.sample(FxClock.now());
    }

    public static boolean flashActive() {
        return FLASH.running(FxClock.now());
    }

    public static StunState.Sample stunSample() {
        double now = FxClock.now();
        return STUN.sample(now, FLASH.sample(now), FLASH.blindHoldEndTick(now));
    }

    public static StunState.Sample stunSample(FlashState.Sample flashSample) {
        double now = FxClock.now();
        return STUN.sample(now, flashSample, FLASH.blindHoldEndTick(now));
    }

    public static boolean stunActive() {
        return STUN.running(FxClock.now());
    }
}
