package dev.apoc.fx.client.beam;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A beam of light in the air: a cone, from a lamp to what it shines on.
 *
 * @param from        the lamp's lens
 * @param to          where the beam ends; something solid before that cuts it short on the screen anyway
 * @param startRadius its radius at the lens, in blocks
 * @param endRadius   and at its end
 * @param color       {@code 0xRRGGBB}
 * @param strength    how bright, 0–1, by night: by day it is far fainter, and far off it fades out, whatever this says
 */
public record LightBeam(Vec3 from, Vec3 to, float startRadius, float endRadius, int color, float strength) {
    /** Beams whose lamps are further than this, in blocks, are not seen; they fade out from {@link #NEAR}. */
    public static final float NEAR = 80, FAR = 128;
    /** How much of a beam's strength is left at noon. */
    private static final float BY_DAY = 0.25f;

    /** How bright it is, its lamp {@code distance} blocks off, at {@code day} (0 midnight, 1 noon). */
    float seen(double distance, float day) {
        float near = (float) Mth.clamp((FAR - distance) / (FAR - NEAR), 0, 1);
        return Mth.clamp(strength, 0, 1) * near * Mth.lerp(day, 1, BY_DAY);
    }

    /** Whether it can be drawn at all: numbers, somewhere to go, some width, some light. */
    boolean sound() {
        double length = to.distanceToSqr(from);
        return Double.isFinite(length) && length > 1e-4 && startRadius > 0 && endRadius > 0 && startRadius < 64 && endRadius < 64 && strength > 0;
    }
}
