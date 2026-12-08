package dev.apoc.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class EffectsTest {
    @Test
    void envelopeEasesInHoldsAndEasesOut() {
        Envelope e = new Envelope(10, 20, 10);
        assertEquals(40, e.duration());
        assertEquals(0, e.weight(-1));
        assertEquals(0, e.weight(0));
        assertEquals(0.5f, e.weight(5), 1e-6);
        assertEquals(1, e.weight(10));
        assertEquals(1, e.weight(29.9f));
        assertEquals(0.5f, e.weight(35), 1e-6);
        assertEquals(0, e.weight(40));
        // Eased: slow at both ends of a fade, so the first step is much smaller than a linear one.
        assertTrue(e.weight(1) < 0.1f / 2, "the fade should start slowly");
    }

    @Test
    void envelopeCutsWhenAPartIsZero() {
        Envelope cut = new Envelope(0, 5, 0);
        assertEquals(1, cut.weight(0));
        assertEquals(1, cut.weight(4.99f));
        assertEquals(0, cut.weight(5));
    }

    /** Photosensitivity: a cover never fades faster than MIN_FADE ticks, so it is a slow change rather than a flash. */
    @Test
    void coversNeverSnap() {
        ScreenCover c = ScreenCover.white(0, 10, 1);
        assertEquals(ScreenCover.MIN_FADE, c.timing().in());
        assertEquals(ScreenCover.MIN_FADE, c.timing().out());
        assertEquals(10, c.timing().hold());
        assertEquals(ScreenCover.MIN_FADE, c.timing().fullAt());
        assertEquals(ScreenCover.MIN_FADE + 10, c.timing().fullUntil());
    }

    @Test
    void effectsSurviveTheWire() {
        CameraShot shot = CameraShot.of(CameraPoint.world(new Vec3(1.5, 70, -3.25)), new CameraPoint(CameraPoint.Kind.EYES, new Vec3(0, 1, -2), 42))
                .timing(5, 40, 0).letterbox().cinema();
        assertEquals(shot, roundTrip(CameraShot.STREAM_CODEC, shot));
        ScreenFocus focus = ScreenFocus.on(CameraPoint.world(Vec3.ZERO), 3, 0.7f, 4, 20, 4);
        assertEquals(focus, roundTrip(ScreenFocus.STREAM_CODEC, focus));
        ScreenBlur blur = ScreenBlur.of(2, 1, 2, 3);
        assertEquals(1, blur.strength(), "strength is clamped to 0–1");
        assertEquals(blur, roundTrip(ScreenBlur.STREAM_CODEC, blur));
        ScreenCover cover = ScreenCover.black(8, 2, 8);
        assertEquals(cover, roundTrip(ScreenCover.STREAM_CODEC, cover));
    }

    @Test
    void shotFlagsAddUp() {
        CameraShot s = CameraShot.of(CameraPoint.world(Vec3.ZERO), CameraPoint.world(new Vec3(0, 0, 1))).keepControl().keepHud();
        assertTrue(s.has(CameraShot.KEEP_CONTROL) && s.has(CameraShot.KEEP_HUD));
        assertTrue(!s.has(CameraShot.LETTERBOX) && !s.has(CameraShot.CINEMA));
    }

    private static <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buf = Unpooled.buffer();
        codec.encode(buf, value);
        T back = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "bytes left over");
        return back;
    }
}
