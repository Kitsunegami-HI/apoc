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

    /** Whether the current flash timeline has not yet expired at {@code now}, independent of draw threshold. */
    public boolean running(double now) {
        if (!active) return false;
        double total = (double) inTicks + holdTicks + fadeTicks;
        return Math.max(0.0, now - startTick) < total;
    }

    /**
     * Tick when the blinding hold ends for a flash strong enough to blind ({@code targetBlackness >= IMPACT_THRESHOLD}),
     * or {@code 0.0} if no blinding flash is running at {@code now}. Used by {@link StunState} so flash blindness
     * takes priority before concussion recovery begins burning down.
     */
    public double blindHoldEndTick(double now) {
        if (!running(now) || targetBlackness < ScreenFlash.IMPACT_THRESHOLD) return 0.0;
        return startTick + inTicks + holdTicks;
    }

    /** Triggers or smoothly extends an active flash without ever replaying bright impact beats mid-blindness. */
    public void trigger(ScreenFlash incoming, double now, boolean hideLightningFlash, float nextSeed) {
        if (incoming.strength() <= 0f) return;

        if (running(now)) {
            Sample current = sample(now);
            double inEnd = startTick + inTicks;
            if (playImpact && now >= startTick && now < inEnd) {
                // Mid-impact: let the single monochrome sequence finish cleanly and extend blackout only.
                this.targetBlackness = Math.max(this.targetBlackness, incoming.strength());
                this.holdTicks = Math.max(this.holdTicks, incoming.holdTicks());
                this.fadeTicks = Math.max(this.fadeTicks, incoming.fadeTicks());
                return;
            }

            if (!playImpact && now >= startTick && now < inEnd) {
                // Mid smooth darkening (e.g. hideLightningFlash or glancing hit): never downgrade target darkness.
                if (incoming.strength() <= this.targetBlackness) {
                    this.holdTicks = Math.max(this.holdTicks, incoming.holdTicks());
                    this.fadeTicks = Math.max(this.fadeTicks, incoming.fadeTicks());
                    return;
                }
                float curB = current.blackness();
                this.source = null;
                this.startTick = now;
                this.startBlackness = curB;
                this.targetBlackness = incoming.strength();
                this.inTicks = curB >= this.targetBlackness ? 0 : ScreenFlash.MIN_FADE;
                this.holdTicks = Math.max(this.holdTicks, incoming.holdTicks());
                this.fadeTicks = Math.max(this.fadeTicks, incoming.fadeTicks());
                return;
            }

            // Hold or any stage of recovery (even down near clear): extend darkness cleanly, never replay impact.
            float curB = current.blackness();
            int remHold = 0;
            int remFade = 0;
            double holdEnd = inEnd + holdTicks;
            double fadeEnd = holdEnd + fadeTicks;
            if (now < holdEnd) {
                remHold = (int) Math.ceil(holdEnd - Math.max(now, inEnd));
                remFade = fadeTicks;
            } else if (now < fadeEnd) {
                remFade = (int) Math.ceil(fadeEnd - now);
            }

            this.playImpact = false;
            this.source = null;
            this.startTick = now;
            this.startBlackness = curB;
            this.targetBlackness = Math.max(curB, incoming.strength());
            this.inTicks = curB >= this.targetBlackness ? 0 : ScreenFlash.MIN_FADE;
            this.holdTicks = Math.max(remHold, incoming.holdTicks());
            this.fadeTicks = Math.max(remFade, incoming.fadeTicks());
            return;
        }

        boolean suppressImpact = hideLightningFlash || incoming.strength() < ScreenFlash.IMPACT_THRESHOLD;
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
            this.startBlackness = 0f;
            this.targetBlackness = incoming.strength();
            this.inTicks = ScreenFlash.MIN_FADE;
            this.holdTicks = incoming.holdTicks();
            this.fadeTicks = incoming.fadeTicks();
        }
    }

    /** On dimension change, drop the old world's source point and continue any blackness recovery cleanly. */
    public void changeLevel(double now) {
        if (!running(now)) {
            clear();
            return;
        }
        Sample current = sample(now);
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
        if (active && !running(now)) clear();
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }
}
