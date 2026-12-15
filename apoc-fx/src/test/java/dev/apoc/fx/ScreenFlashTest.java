package dev.apoc.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.client.FlashState;
import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ScreenFlashTest {
    private static final CameraPoint ORIGIN = CameraPoint.world(new Vec3(1, 64, 2));

    @Test
    void wireRoundTripAndClamping() {
        ScreenFlash clamped = ScreenFlash.of(ORIGIN, 5f, -3, 1);
        assertEquals(1f, clamped.strength());
        assertEquals(0, clamped.holdTicks());
        assertEquals(ScreenFlash.MIN_FADE, clamped.fadeTicks());

        ScreenFlash flash = ScreenFlash.blind(ORIGIN, 50, 80);
        FxPayloads.Flash payload = new FxPayloads.Flash(flash);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.Flash.STREAM_CODEC.encode(buf, payload);
        FxPayloads.Flash decoded = FxPayloads.Flash.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(payload, decoded);
    }

    @Test
    void freshBlindPlaysSingleImpactThenPitchBlackMonotonicRecovery() {
        FlashState state = new FlashState();
        state.trigger(ScreenFlash.blind(ORIGIN, 40, 40), 100.0, false, 0.25f);

        // Single brief monochrome sequence across [0, 6) ticks: stage 1 -> 2 -> 3.
        assertEquals(1, state.sample(100.5).stage());
        assertEquals(2, state.sample(102.5).stage());
        FlashState.Sample s3 = state.sample(105.0);
        assertEquals(3, s3.stage());
        assertEquals(0.5f, s3.collapse(), 1e-4);

        // Sustained total blackout [6, 46), no re-flashing impact stages ever return.
        for (int t = 6; t < 46; t += 4) {
            FlashState.Sample held = state.sample(100.0 + t);
            assertEquals(0, held.stage());
            assertEquals(1f, held.blackness(), 1e-6);
        }

        // Smooth, strictly monotonic recovery back to clear [46, 86].
        float prev = 1f;
        for (int t = 47; t <= 86; t++) {
            FlashState.Sample rec = state.sample(100.0 + t);
            assertEquals(0, rec.stage());
            assertTrue(rec.blackness() <= prev, "blackness must recover monotonically at t=" + t);
            prev = rec.blackness();
        }
        assertFalse(state.sample(186.0).active());
    }

    @Test
    void repeatedFlashesNeverReplayBrightImpactFrames() {
        FlashState state = new FlashState();
        state.trigger(ScreenFlash.blind(ORIGIN, 20, 30), 10.0, false, 0.1f);

        // Second flashbang (or 9-Bang rapid pulse) during beat 1 must NOT reset or replay impact.
        state.trigger(ScreenFlash.blind(ORIGIN, 50, 40), 11.0, false, 0.7f);
        assertEquals(2, state.sample(12.5).stage(), "ongoing impact must keep advancing rather than restarting");
        assertEquals(1f, state.sample(35.0).blackness(), 1e-6, "blackout hold should extend");

        // Another flash while pitch black must NOT re-trigger stage 1..3.
        state.trigger(ScreenFlash.blind(ORIGIN, 30, 30), 40.0, false, 0.9f);
        FlashState.Sample extended = state.sample(40.5);
        assertEquals(0, extended.stage(), "re-flashing while blinded must stay pitch black");
        assertEquals(1f, extended.blackness(), 1e-6);

        // Even late in recovery (below 20% blackout, e.g. ~7% blackness), a second hit must NOT replay impact.
        FlashState late = new FlashState();
        late.trigger(ScreenFlash.of(ORIGIN, 1f, 0, 6), 0.0, false, 0.2f);
        FlashState.Sample tail = late.sample(11.0);
        assertTrue(tail.active() && tail.blackness() > 0f && tail.blackness() < 0.2f,
                "precondition: expected tail blackness in (0, 0.2), got " + tail.blackness());
        late.trigger(ScreenFlash.blind(ORIGIN, 20, 20), 11.0, false, 0.4f);
        assertEquals(0, late.sample(11.5).stage(), "late-recovery re-flash must never replay bright impact");
        assertTrue(late.sample(11.5).blackness() >= tail.blackness(), "must stay monotonic/dark");
    }

    @Test
    void hideLightningFlashAndGlancingHitsSkipBrightImpact() {
        FlashState accessible = new FlashState();
        accessible.trigger(ScreenFlash.blind(ORIGIN, 20, 20), 0.0, true, 0.5f);
        assertEquals(0, accessible.sample(1.0).stage());
        assertTrue(accessible.sample(3.0).blackness() > 0f && accessible.sample(3.0).blackness() < 1f);
        assertEquals(1f, accessible.sample(6.0).blackness(), 1e-6);

        // Mid smooth-darkening (hideLightningFlash) hit by a weaker flash must NEVER weaken the 1.0 target!
        FlashState mid = new FlashState();
        mid.trigger(ScreenFlash.blind(ORIGIN, 20, 20), 0.0, true, 0.5f);
        assertTrue(mid.sample(1.5).blackness() < 0.2f);
        mid.trigger(ScreenFlash.of(ORIGIN, 0.2f, 5, 10), 1.5, true, 0.6f);
        assertEquals(0, mid.sample(2.0).stage());
        assertEquals(1f, mid.sample(6.5).blackness(), 1e-6, "weak follow-up must keep original 1.0 blackout");

        // Same-tick double hit (strong then weak, blackness still 0 at startTick) must still preserve 1.0 target.
        FlashState sameTick = new FlashState();
        sameTick.trigger(ScreenFlash.blind(ORIGIN, 20, 20), 10.0, true, 0.5f);
        sameTick.trigger(ScreenFlash.of(ORIGIN, 0.2f, 5, 10), 10.0, true, 0.6f);
        assertEquals(1f, sameTick.sample(16.0).blackness(), 1e-6, "same-tick weak follow-up must not overwrite 1.0 blackout");

        // Ultra-late tail (< 1e-4 blackness before expiry): tick keeps timeline running and re-hit never replays impact.
        FlashState ultraLate = new FlashState();
        ultraLate.trigger(ScreenFlash.of(ORIGIN, 1f, 0, 100), 0.0, false, 0.1f);
        double nearEnd = 105.9;
        assertFalse(ultraLate.sample(nearEnd).active(), "precondition: draw blackness already below 1e-4");
        assertTrue(ultraLate.running(nearEnd), "timeline must remain running until total ticks elapse");
        ultraLate.tick(nearEnd);
        assertTrue(ultraLate.running(nearEnd), "tick must not clear flash prematurely before timeline end");
        ultraLate.trigger(ScreenFlash.blind(ORIGIN, 20, 20), nearEnd, false, 0.8f);
        assertEquals(0, ultraLate.sample(nearEnd + 0.5).stage(), "ultra-late re-hit must never replay bright impact");

        FlashState glancing = new FlashState();
        glancing.trigger(ScreenFlash.of(ORIGIN, 0.35f, 10, 20), 0.0, false, 0.5f);
        assertEquals(0, glancing.sample(1.0).stage());
        assertEquals(0.35f, glancing.sample(6.0).blackness(), 1e-5);
    }

    @Test
    void levelChangeClearsWorldSourceButKeepsBlackout() {
        FlashState state = new FlashState();
        state.trigger(ScreenFlash.blind(ORIGIN, 30, 20), 0.0, false, 0.5f);
        state.changeLevel(2.0);
        FlashState.Sample afterMove = state.sample(2.5);
        assertEquals(0, afterMove.stage());
        assertEquals(1f, afterMove.blackness(), 1e-6);
        assertEquals(null, afterMove.source());
    }
}
