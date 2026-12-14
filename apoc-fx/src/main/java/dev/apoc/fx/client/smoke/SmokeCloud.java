package dev.apoc.fx.client.smoke;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A localized volumetric smoke or gas cloud rendered in world space through depth-aware ray marching.
 *
 * @param center     world position of the cloud centre
 * @param radius     horizontal radius in blocks
 * @param height     full vertical height in blocks (ellipsoid vertical radius is {@code height / 2})
 * @param color      {@code 0xRRGGBB}
 * @param density    extinction coefficient per block (high e.g. {@code 1.6} = opaque tactical smoke; {@code 0.35} = tear gas mist)
 * @param ageSeconds elapsed seconds for slow upward billowing motion (world-space, never fixed to the screen)
 * @param seed       per-cloud noise offset so adjacent clouds never align on the same eddies
 */
public record SmokeCloud(Vec3 center, float radius, float height, int color, float density, float ageSeconds, float seed) {
    /** Clouds further than {@link #FAR} blocks from the camera are culled; they fade smoothly from {@link #NEAR}. */
    public static final float NEAR = 80, FAR = 112;

    /** Thick opaque M18 / RDG-2B tactical concealment smoke. */
    public static SmokeCloud dense(Vec3 center, float radius, float height, int color, float density, float ageSeconds, float seed) {
        return new SmokeCloud(center, radius, height, color, density, ageSeconds, seed);
    }

    /** Translucent tactical chemical mist (e.g. CS tear gas). */
    public static SmokeCloud haze(Vec3 center, float radius, float height, int color, float ageSeconds, float seed) {
        return new SmokeCloud(center, radius, height, color, 0.35f, ageSeconds, seed);
    }

    /** Distance attenuation factor 0–1. */
    public float seen(double distance) {
        if (!Double.isFinite(distance) || distance >= FAR) return 0f;
        return (float) Mth.clamp((FAR - distance) / (FAR - NEAR), 0.0, 1.0);
    }

    /** Whether all numbers are finite and within sensible bounds for drawing. */
    public boolean sound() {
        return Double.isFinite(center.x) && Double.isFinite(center.y) && Double.isFinite(center.z)
                && Float.isFinite(radius) && Float.isFinite(height) && Float.isFinite(density)
                && Float.isFinite(ageSeconds) && Float.isFinite(seed)
                && radius > 0.1f && radius <= 64f
                && height > 0.1f && height <= 64f
                && density > 0f;
    }
}
