package dev.apoc.fx.client.smoke;

import javax.annotation.Nullable;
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

    /** Steps along a line through a cloud in {@link #depth}. */
    private static final int STEPS = 12;
    /** The shader's billowing ({@code 0.45 + 0.95 * noise}) at its mean. */
    private static final double MEAN_BILLOW = 0.925;

    /** How far a synced cloud has grown and how thick it still is, each 0–1, {@code ageTicks} into {@code durationTicks}. */
    public record Growth(float radiusScale, float densityScale) {
        public static final Growth NONE = new Growth(0f, 0f);
    }

    /** Smooth grow-and-fade curve for synced smoke timelines without sudden pop-in/out; the same on client and server. */
    public static Growth growth(double ageTicks, int durationTicks) {
        if (durationTicks <= 0 || ageTicks < 0.0 || ageTicks >= durationTicks) return Growth.NONE;
        double growTicks = Math.max(1.0, Math.min(16.0, durationTicks * 0.2));
        double fadeTicks = Math.max(1.0, Math.min(50.0, durationTicks * 0.3));
        float grow = smoothstep(ageTicks / growTicks);
        float fade = smoothstep((durationTicks - ageTicks) / fadeTicks);
        return new Growth(0.35f + 0.65f * grow, grow * fade);
    }

    /** A synced cloud as it is {@code ageTicks} into its time: grown, and thinned as it fades. Null while there is none of it. */
    public static @Nullable SmokeCloud grown(
            Vec3 center, float radius, float height, int color, float density, float seed, double ageTicks, int durationTicks) {
        Growth g = growth(ageTicks, durationTicks);
        if (g.densityScale() <= 1.0e-4f) return null;
        return new SmokeCloud(center, radius * g.radiusScale(), height * (0.5f + 0.5f * g.radiusScale()),
                color, density * g.densityScale(), (float) (ageTicks / 20.0), seed);
    }

    /**
     * The optical depth of this cloud along the line {@code from} to {@code to}: what the shader adds up along a view ray,
     * its billowing taken at the mean. Light through is {@code exp(-depth)}; 0 where the line misses it.
     */
    public double depth(Vec3 from, Vec3 to) {
        double rx = Math.max(radius, 0.1), ry = Math.max(height * 0.5, 0.1);
        double ox = (from.x - center.x) / rx, oy = (from.y - center.y) / ry, oz = (from.z - center.z) / rx;
        double dx = (to.x - from.x) / rx, dy = (to.y - from.y) / ry, dz = (to.z - from.z) / rx;
        double a = dx * dx + dy * dy + dz * dz;
        if (a < 1.0e-12) return 0;
        double b = ox * dx + oy * dy + oz * dz, c = ox * ox + oy * oy + oz * oz - 1;
        double disc = b * b - a * c;
        if (disc <= 0) return 0;
        double root = Math.sqrt(disc);
        double t0 = Math.max(0, (-b - root) / a), t1 = Math.min(1, (-b + root) / a);
        if (t1 <= t0) return 0;
        double stride = (t1 - t0) / STEPS, sum = 0;
        for (int i = 0; i < STEPS; i++) {
            double t = t0 + (i + 0.5) * stride;
            double ux = ox + dx * t, uy = oy + dy * t, uz = oz + dz * t;
            sum += 1 - smoothstep((ux * ux + uy * uy + uz * uz - 0.14) / (0.92 - 0.14));
        }
        return sum * stride * from.distanceTo(to) * MEAN_BILLOW * density;
    }

    private static float smoothstep(double x) {
        float c = (float) Mth.clamp(x, 0.0, 1.0);
        return c * c * (3f - 2f * c);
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
