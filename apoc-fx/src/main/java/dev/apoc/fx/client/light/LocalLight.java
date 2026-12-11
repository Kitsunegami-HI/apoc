package dev.apoc.fx.client.light;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A dynamic coloured point or spot light drawn in screen space over the finished picture.
 *
 * @param position      light centre in world coordinates
 * @param color         {@code 0xRRGGBB}
 * @param radius        maximum reach in blocks
 * @param strength      intensity multiplier (typically 0–2)
 * @param tintDominance how strongly the light overrides underlying warm vanilla/shader hues (0–1)
 * @param scatter       soft volumetric air halo around the lamp (0–1)
 * @param direction     unit direction for spotlights, or {@link Vec3#ZERO} for omnidirectional point lights
 * @param innerCos      cosine of the inner spotlight half-angle, or {@code -2} for omnidirectional point lights
 * @param outerCos      cosine of the outer spotlight half-angle, or {@code -2} for omnidirectional point lights
 */
public record LocalLight(
        Vec3 position,
        int color,
        float radius,
        float strength,
        float tintDominance,
        float scatter,
        Vec3 direction,
        float innerCos,
        float outerCos
) {
    /** Lights begin fading at {@link #NEAR} blocks from the camera and vanish at {@link #FAR}. */
    public static final float NEAR = 40f, FAR = 64f, MAX_RADIUS = 32f;

    /** Omnidirectional point light. */
    public static LocalLight point(Vec3 position, int color, float radius, float strength, float tintDominance, float scatter) {
        return new LocalLight(position, color, radius, strength, tintDominance, scatter, Vec3.ZERO, -2f, -2f);
    }

    /** Directional cone spotlight. */
    public static LocalLight spot(Vec3 position, Vec3 direction, float innerDegrees, float outerDegrees,
                                  int color, float radius, float strength, float tintDominance, float scatter) {
        double lenSq = direction.lengthSqr();
        Vec3 dir = Double.isFinite(lenSq) && lenSq > 1e-8 ? direction.scale(1.0 / Math.sqrt(lenSq)) : new Vec3(0, -1, 0);
        float inner = (float) Math.cos(Math.toRadians(Mth.clamp(innerDegrees, 0f, 179f)));
        float outer = (float) Math.cos(Math.toRadians(Mth.clamp(outerDegrees, 0f, 179f)));
        if (inner < outer) inner = outer;
        return new LocalLight(position, color, radius, strength, tintDominance, scatter, dir, inner, outer);
    }

    /** Effective strength at {@code distance} blocks from the camera. */
    float seen(double distance) {
        float fade = (float) Mth.clamp((FAR - distance) / (FAR - NEAR), 0.0, 1.0);
        return Mth.clamp(strength, 0f, 2f) * fade;
    }

    /** Whether all parameters are finite and in valid drawable ranges. */
    boolean sound() {
        return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z)
                && Float.isFinite(radius) && Float.isFinite(strength)
                && radius > 0.1f && radius <= MAX_RADIUS && strength > 0f;
    }
}
