package dev.apoc.fx.client;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.ScreenStun;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Client-side timeline state for {@link ScreenStun}. Pure Java so tests can verify flash-blindness priority deferral,
 * monotonic top-up, and camera shock decay without OpenGL.
 */
public final class StunState {
    /**
     * @param rawAmount     0–1 underlying concussion intensity (for camera sway and deferral)
     * @param visibleAmount 0–1 post-process visual intensity (suppressed during blinding flash impact/blackout)
     * @param rollDeg       camera roll offset in degrees (before vanilla screenEffectScale)
     * @param pitchDeg      camera pitch offset in degrees (before vanilla screenEffectScale)
     * @param yawDeg        camera yaw offset in degrees (before vanilla screenEffectScale)
     * @param phase         0–1 phase seed for double-vision drift direction
     */
    public record Sample(float rawAmount, float visibleAmount, float rollDeg, float pitchDeg, float yawDeg, float phase) {
        public static final Sample NONE = new Sample(0f, 0f, 0f, 0f, 0f, 0f);

        public boolean active() {
            return rawAmount > 1.0e-4f || visibleAmount > 1.0e-4f;
        }
    }

    private static final int RAMP_IN_TICKS = 2;
    private static final double SHOCK_TICKS = 12.0;

    private boolean active;
    private double triggerStartTick;
    private double holdStartTick;
    private float startStrength;
    private float peakStrength;
    private int inTicks;
    private int holdTicks;
    private int fadeTicks;
    private double shockStartTick;
    private float shockStrength;
    private float phase;

    public boolean running(double now) {
        if (!active) return false;
        double end = holdStartTick + holdTicks + fadeTicks;
        return now < end;
    }

    /**
     * Starts or monotonically tops up concussion. When a blinding {@link FlashState} is active
     * ({@code flashBlindHoldEnd > now}), {@code holdTicks} does not begin burning down until {@code flashBlindHoldEnd}
     * so concussion is never wasted unseen behind pitch-black blindness.
     */
    public void trigger(ScreenStun incoming, double now, double flashBlindHoldEnd, float nextPhase) {
        if (incoming.strength() <= 0f) return;
        double anchoredHoldStart = Math.max(now, flashBlindHoldEnd);

        if (running(now)) {
            float currentRaw = rawAt(now);
            double currentHoldEnd = holdStartTick + holdTicks;
            double currentTotalEnd = currentHoldEnd + fadeTicks;
            double incomingHoldEnd = anchoredHoldStart + incoming.holdTicks();
            double incomingTotalEnd = incomingHoldEnd + incoming.fadeTicks();

            this.startStrength = currentRaw;
            this.triggerStartTick = now;
            this.peakStrength = Math.max(currentRaw, incoming.strength());
            this.inTicks = currentRaw >= this.peakStrength ? 0 : RAMP_IN_TICKS;
            this.holdStartTick = Math.max(this.holdStartTick, anchoredHoldStart);
            double newHoldEnd = Math.max(currentHoldEnd, incomingHoldEnd);
            this.holdTicks = (int) Math.ceil(Math.max(0.0, newHoldEnd - this.holdStartTick));
            double newTotalEnd = Math.max(currentTotalEnd, incomingTotalEnd);
            this.fadeTicks = Math.max(ScreenStun.MIN_FADE,
                    (int) Math.ceil(Math.max(0.0, newTotalEnd - (this.holdStartTick + this.holdTicks))));
            if (incoming.strength() > currentRaw + 0.15f) {
                this.shockStartTick = now;
                this.shockStrength = incoming.strength();
                this.phase = nextPhase;
            } else {
                this.shockStartTick = now;
                this.shockStrength = Math.max(this.shockStrength * 0.35f, incoming.strength() * 0.35f);
            }
            return;
        }

        this.active = true;
        this.triggerStartTick = now;
        this.holdStartTick = anchoredHoldStart;
        this.startStrength = 0f;
        this.peakStrength = incoming.strength();
        this.inTicks = RAMP_IN_TICKS;
        this.holdTicks = incoming.holdTicks();
        this.fadeTicks = incoming.fadeTicks();
        this.shockStartTick = now;
        this.shockStrength = incoming.strength();
        this.phase = nextPhase;
    }

    /** Evaluates concussion intensity and camera angles at {@code now}, deferring visually and temporally to flash blindness. */
    public Sample sample(double now, FlashState.Sample flashSample, double flashBlindHoldEnd) {
        if (!active) return Sample.NONE;
        if (flashBlindHoldEnd > holdStartTick && now < holdStartTick + holdTicks + fadeTicks) {
            // A fresh blinding flash arrived after concussion started: preserve remaining concussion until blindness lifts.
            double remHold = Math.max(0.0, (holdStartTick + holdTicks) - Math.max(now, holdStartTick));
            double remTotal = Math.max(0.0, (holdStartTick + holdTicks + fadeTicks) - now);
            holdStartTick = flashBlindHoldEnd;
            holdTicks = (int) Math.ceil(remHold);
            fadeTicks = Math.max(ScreenStun.MIN_FADE, (int) Math.ceil(Math.max(0.0, remTotal - remHold)));
        }

        float raw = rawAt(now);
        if (raw <= 1.0e-4f) return Sample.NONE;

        float visible;
        if (flashSample.stage() > 0) {
            // Monochrome flash impact frames have strict priority: never muddy DiffuseSampler before impact_flash.fsh.
            visible = 0f;
        } else {
            float flashMask = 1f - smooth((flashSample.blackness() - 0.72f) / 0.26f);
            visible = raw * flashMask;
        }

        double shockAge = now - shockStartTick;
        float dir = phase >= 0.5f ? 1f : -1f;
        float shock = shockAge >= 0.0 && shockAge < SHOCK_TICKS
                ? (float) (Math.exp(-shockAge * 0.28) * Math.sin(shockAge * 0.95)) * shockStrength
                : 0f;
        double sec = now / 20.0;
        double pRad = phase * Math.TAU;
        float roll = shock * 5.5f * dir + raw * (float) (3.8 * Math.sin(sec * 2.1 + pRad) + 1.4 * Math.sin(sec * 3.7 - pRad));
        float yaw = shock * 1.6f * dir + raw * (float) (1.5 * Math.sin(sec * 1.7 + pRad * 0.7));
        float pitch = shock * -2.0f + raw * (float) (1.1 * Math.sin(sec * 2.5 + pRad * 1.3));
        return new Sample(raw, visible, roll, pitch, yaw, phase);
    }

    public void tick(double now) {
        if (active && !running(now)) clear();
    }

    public void clear() {
        this.active = false;
        this.triggerStartTick = 0;
        this.holdStartTick = 0;
        this.startStrength = 0f;
        this.peakStrength = 0f;
        this.inTicks = 0;
        this.holdTicks = 0;
        this.fadeTicks = 0;
        this.shockStartTick = 0;
        this.shockStrength = 0f;
        this.phase = 0f;
    }

    private float rawAt(double now) {
        if (!active) return 0f;
        double holdEnd = holdStartTick + holdTicks;
        double totalEnd = holdEnd + fadeTicks;
        if (now >= totalEnd) return 0f;

        double rampAge = Math.max(0.0, now - triggerStartTick);
        if (inTicks > 0 && rampAge < inTicks && now < holdEnd) {
            float u = smooth((float) (rampAge / inTicks));
            return startStrength + (peakStrength - startStrength) * u;
        }
        if (now < holdEnd) {
            return peakStrength;
        }
        float fadeU = fadeTicks <= 0 ? 1f : (float) ((now - holdEnd) / fadeTicks);
        return peakStrength * (1f - smooth(fadeU));
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Applies the damped concussion camera shock and groggy sway, respecting vanilla's distortion accessibility scale. */
    @EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
    static final class Sway {
        private Sway() {}

        @SubscribeEvent
        static void sway(ViewportEvent.ComputeCameraAngles event) {
            if (CameraView.away()) return;
            float scale = Malaise.distortion();
            if (scale <= 0f) return;
            Sample s = ScreenState.stunSample();
            if (!s.active()) return;
            event.setYaw(event.getYaw() + scale * s.yawDeg());
            event.setPitch(event.getPitch() + scale * s.pitchDeg());
            event.setRoll(event.getRoll() + scale * s.rollDeg());
        }
    }
}
