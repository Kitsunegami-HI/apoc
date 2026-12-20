package dev.apoc.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.client.FlashState;
import dev.apoc.fx.client.StunState;
import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ScreenStunTest {
    private static final CameraPoint ORIGIN = CameraPoint.world(new Vec3(1, 64, 2));

    @Test
    void wireRoundTripAndClamping() {
        ScreenStun clamped = ScreenStun.of(3.5f, -4, 2);
        assertEquals(1f, clamped.strength());
        assertEquals(0, clamped.holdTicks());
        assertEquals(ScreenStun.MIN_FADE, clamped.fadeTicks());

        ScreenStun nonFinite = ScreenStun.of(Float.NaN, 10, 20);
        assertEquals(0f, nonFinite.strength());

        ScreenStun stun = ScreenStun.of(0.9f, 36, 60);
        FxPayloads.Stun payload = new FxPayloads.Stun(stun);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.Stun.STREAM_CODEC.encode(buf, payload);
        FxPayloads.Stun decoded = FxPayloads.Stun.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(payload, decoded);
    }

    @Test
    void standaloneConcussionRampsHoldsAndRecoversSmoothly() {
        StunState stun = new StunState();
        stun.trigger(ScreenStun.of(0.9f, 30, 40), 10.0, 0.0, 0.25f);

        StunState.Sample midRamp = stun.sample(11.0, FlashState.Sample.NONE, 0.0);
        assertTrue(midRamp.rawAmount() > 0.3f && midRamp.rawAmount() < 0.85f);
        assertEquals(midRamp.rawAmount(), midRamp.visibleAmount(), 1e-5f);
        assertTrue(Math.abs(midRamp.rollDeg()) > 1.0f, "initial acoustic shock should kick camera roll");

        StunState.Sample peak = stun.sample(20.0, FlashState.Sample.NONE, 0.0);
        assertEquals(0.9f, peak.rawAmount(), 1e-5f);
        assertEquals(0.9f, peak.visibleAmount(), 1e-5f);

        StunState.Sample midFade = stun.sample(60.0, FlashState.Sample.NONE, 0.0);
        assertEquals(0.45f, midFade.rawAmount(), 1e-4f);

        assertFalse(stun.sample(85.0, FlashState.Sample.NONE, 0.0).active());
        assertFalse(stun.running(85.0));
    }

    @Test
    void blindingFlashTakesStrictPriorityThenHandsOffToConcussion() {
        FlashState flash = new FlashState();
        StunState stun = new StunState();

        // Simultaneous hit at t = 100: M84 blind (6t impact + 60t black hold + 50t fade) + stun (30t hold + 40t fade).
        flash.trigger(ScreenFlash.blind(ORIGIN, 60, 50), 100.0, false, 0.2f);
        stun.trigger(ScreenStun.of(0.9f, 30, 40), 100.0, flash.blindHoldEndTick(100.0), 0.3f);

        // 1. During monochrome impact frames (t=101, stage 1): stun visual output MUST be 0 so impact frames stay sharp.
        FlashState.Sample fsImpact = flash.sample(101.0);
        StunState.Sample ssImpact = stun.sample(101.0, fsImpact, flash.blindHoldEndTick(101.0));
        assertEquals(1, fsImpact.stage());
        assertEquals(0f, ssImpact.visibleAmount(), 1e-5f, "concussion must not distort monochrome impact frames");

        // 2. During full pitch-black hold (t=140, blackness=1.0): stun stays hidden behind blackness and does not burn down.
        FlashState.Sample fsBlack = flash.sample(140.0);
        StunState.Sample ssBlack = stun.sample(140.0, fsBlack, flash.blindHoldEndTick(140.0));
        assertEquals(1.0f, fsBlack.blackness(), 1e-5f);
        assertEquals(0f, ssBlack.visibleAmount(), 1e-5f, "concussion stays occluded while pitch-black");

        // 3. Flash blackout ends at t=166 and fades to clear by t=216: stun must emerge at full peak and linger past flash!
        FlashState.Sample fsRecovering = flash.sample(190.0);
        StunState.Sample ssRecovering = stun.sample(190.0, fsRecovering, flash.blindHoldEndTick(190.0));
        assertTrue(fsRecovering.blackness() < 0.6f);
        assertEquals(0.9f, ssRecovering.rawAmount(), 1e-5f, "stun hold must still be at full peak as vision returns");
        assertEquals(0.9f, ssRecovering.visibleAmount(), 1e-5f);

        // 4. After flash has completely cleared (t=220), stun recovery is still visibly tapering down.
        assertFalse(flash.running(220.0));
        StunState.Sample ssAfterFlash = stun.sample(220.0, flash.sample(220.0), flash.blindHoldEndTick(220.0));
        assertTrue(ssAfterFlash.visibleAmount() > 0.1f, "concussion should visibly linger after flash recovery finishes");
    }

    @Test
    void weakTurnedAwayFlashDoesNotDeferConcussion() {
        FlashState flash = new FlashState();
        StunState stun = new StunState();

        // Turned away close-range indirect flash (strength 0.35 < IMPACT_THRESHOLD): player is NOT blinded.
        flash.trigger(ScreenFlash.of(ORIGIN, 0.35f, 12, 18), 50.0, false, 0.2f);
        assertEquals(0.0, flash.blindHoldEndTick(50.0), 1e-6);

        stun.trigger(ScreenStun.of(0.9f, 30, 40), 50.0, flash.blindHoldEndTick(50.0), 0.7f);
        StunState.Sample immediate = stun.sample(55.0, flash.sample(55.0), flash.blindHoldEndTick(55.0));
        assertEquals(0.9f, immediate.visibleAmount(), 1e-5f,
                "turned-away player should feel full concussion immediately without deferral");
    }

    @Test
    void rapidNineBangSubPopsTopUpMonotonically() {
        StunState stun = new StunState();
        stun.trigger(ScreenStun.of(0.52f, 14, 34), 0.0, 0.0, 0.1f);
        stun.trigger(ScreenStun.of(0.52f, 14, 34), 6.0, 0.0, 0.4f);
        stun.trigger(ScreenStun.of(0.52f, 14, 34), 12.0, 0.0, 0.7f);

        // Still at full 0.52 peak at t=24 (12 + 12 < 12 + 14) and smoothly fading later.
        assertEquals(0.52f, stun.sample(24.0, FlashState.Sample.NONE, 0.0).visibleAmount(), 1e-5f);
        assertTrue(stun.sample(45.0, FlashState.Sample.NONE, 0.0).visibleAmount() > 0.1f);
        assertFalse(stun.running(70.0));
    }
}
