package dev.apoc.fx.client;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.ScreenFlash;
import javax.annotation.Nullable;

/**
 * Client-side timeline state for {@link ScreenFlash}. Pure Java so tests can verify photosensitivity and monotonic
 * blackout recovery invariants without OpenGL.
 */
public final class FlashState {
    /** Stage 0 = pitch black / fading recovery; 1..3 = single monochrome impact sequence (never strobed). */
    public record Sample(int stage, float blackness, float collapse, float seed, @Nullable CameraPoint source) {
        public static final Sample NONE = new Sample(0, 0f, 0f, 0f, null);

        public boolean active() {
            return stage > 0 || blackness > 1.0e-4f;
        }
    }

    private boolean active;
    private @Nullable CameraPoint source;
    private boolean playImpact;
    private double startTick;
    private float startBlackness;
    private float targetBlackness;
    private int inTicks;
    private int holdTicks;
    private int fadeTicks;
    private float seed;

    /** Triggers or smoothly extends an active flash. */
    public void trigger(ScreenFlash incoming, double now, boolean hideLightningFlash, float nextSeed) {
        if (incoming.strength() <= 0f) return;

        // If already mid-impact (age < IMPACT_TICKS), finish this single impact cleanly and extend blackout only.
        if (active && playImpact && now >= startTick && (now - startTick) < ScreenFlash.IMPACT_TICKS) {
            double remFromInEnd = Math.max(0.0, (startTick + inTicks + holdTicks) - (startTick + inTicks));
            double extraHold = Math.max(0.0, (now + incoming.holdTicks()) - (startTick + inTicks));
            this.targetBlackness = Math.max(this.targetBlackness, incoming.strength());
            this.holdTicks = (int) Math.ceil(Math.max(remFromInEnd, extraHold));
            this.fadeTicks = Math.max(this.fadeTicks, incoming.fadeTicks());
            return;
        }

        Sample current = sample(now);
        float curB = current.active() ? current.blackness() : 0f;
        int remHold = 0;
        int remFade = 0;
        if (current.active()) {
            double holdEnd = startTick + inTicks + holdTicks;
            double fadeEnd = holdEnd + fadeTicks;
            if (now < holdEnd) {
                remHold = (int) Math.ceil(holdEnd - Math.max(now, startTick + inTicks));
                remFade = fadeTicks;
            } else if (now < fadeEnd) {
                remFade = (int) Math.ceil(fadeEnd - now);
            }
        }

        // Do not replay the bright impact beats if the player is already substantially darkened (>= 20% blackout),
        // when reduced lightning flashing is enabled, or on a glancing low-strength flash.
        boolean suppressImpact = (current.active() && curB >= 0.2f)
                || hideLightningFlash
                || incoming.strength() < ScreenFlash.IMPACT_THRESHOLD;

        this.active = true;
        this.startTick = now;
        this.seed = nextSeed;

        if (!suppressImpact) {
            this.playImpact = true;
            this.source = incoming.source();
            this.startBlackness = 0f;
            this.targetBlackness = incoming.strength();
            this.inTicks = ScreenFlash.IMPACT_TICKS;
            this.holdTicks = incoming.holdTicks();
            this.fadeTicks = incoming.fadeTicks();
        } else {
            this.playImpact = false;
            this.source = null;
            this.startBlackness = curB;
            this.targetBlackness = Math.max(curB, incoming.strength());
            this.inTicks = curB >= this.targetBlackness ? 0 : ScreenFlash.MIN_FADE;
            this.holdTicks = Math.max(remHold, incoming.holdTicks());
            this.fadeTicks = Math.max(remFade, incoming.fadeTicks());
        }
    }

    /** On dimension change, drop the old world's source point and continue any blackness recovery cleanly. */
    public void changeLevel(double now) {
        if (!active) return;
        Sample current = sample(now);
        if (!current.active()) {
            clear();
            return;
        }
        if (current.stage() > 0) {
            // Convert any mid-impact world reference into a pure blackout recovery in the new dimension.
            this.playImpact = false;
            this.source = null;
            this.startTick = now;
            this.startBlackness = this.targetBlackness;
            this.inTicks = 0;
        } else {
            this.source = null;
        }
    }

    public void clear() {
        this.active = false;
        this.source = null;
        this.playImpact = false;
        this.startTick = 0;
        this.startBlackness = 0f;
        this.targetBlackness = 0f;
        this.inTicks = 0;
        this.holdTicks = 0;
        this.fadeTicks = 0;
    }

    /** Evaluates the flash state at tick {@code now}. */
    public Sample sample(double now) {
        if (!active) return Sample.NONE;
        double age = Math.max(0.0, now - startTick);
        double total = (double) inTicks + holdTicks + fadeTicks;
        if (age >= total) return Sample.NONE;

        if (playImpact && age < inTicks) {
            if (age < 2.0) return new Sample(1, 0f, 0f, seed, source);
            if (age < 4.0) return new Sample(2, 0f, 0f, seed, source);
            float collapse = (float) Math.clamp((age - 4.0) / 2.0, 0.0, 1.0);
            return new Sample(3, targetBlackness, collapse, seed, source);
        }

        if (age < inTicks) {
            float u = inTicks <= 0 ? 1f : smooth((float) (age / inTicks));
            float b = startBlackness + (targetBlackness - startBlackness) * u;
            return new Sample(0, b, 0f, seed, null);
        }
        if (age < (double) inTicks + holdTicks) {
            return new Sample(0, targetBlackness, 0f, seed, null);
        }
        float fadeU = fadeTicks <= 0 ? 1f : (float) ((age - inTicks - holdTicks) / fadeTicks);
        float b = targetBlackness * (1f - smooth(fadeU));
        return new Sample(0, b, 0f, seed, null);
    }

    public void tick(double now) {
        if (active && !sample(now).active()) clear();
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }
}
