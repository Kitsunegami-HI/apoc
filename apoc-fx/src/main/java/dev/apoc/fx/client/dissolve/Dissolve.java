package dev.apoc.fx.client.dissolve;

import dev.apoc.fx.DissolveShape;
import net.minecraft.util.Mth;

/**
 * One thing dissolving. As in a dissolve material: every cell of the target has a value from 0 to 1, a threshold rises
 * over time, cells below it are gone, and the narrow band just above it ({@link #WIDTH}) glows and throws sparks.
 *
 * <p>Values are worked out in the target's own space (pattern space): for an entity, world axes with the origin at its
 * feet; for blocks, the space of the whole group. Its extent turns the shape's front into 0 to 1, and grows to take in
 * whatever is drawn.
 */
public final class Dissolve {
    /** The share of 0 to 1 that glows. */
    public static final float WIDTH = 0.05f;
    /** Glowing cells kept per frame for the sparks to start from. */
    static final int MAX_SAMPLES = 1024;

    final DissolveShape shape;
    /** In ticks of {@link dev.apoc.fx.client.FxClock}. */
    final double start;
    final int ticks, color;
    /** How big the target is next to a mob (1): small things throw fewer, smaller sparks. */
    float scale = 1;
    /** The server takes the target away at the end: keep it hidden until then, not just a little while. */
    boolean awaitRemoval;
    /** It runs backwards: out of nothing the target comes together, and is whole at the end. */
    boolean forms;
    private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
    private float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
    private float originX, originY, originZ, reach = 1, from, span = 1;
    private boolean dirty = true;

    /** The glowing cells drawn in the last frame, in world coordinates: position and normal. */
    final float[] samples = new float[MAX_SAMPLES * 6];
    int sampled;
    private long sampleFrame = -1;
    private long seen = Long.MIN_VALUE;

    public Dissolve(DissolveShape shape, double start, int ticks, int color) {
        this.shape = shape;
        this.start = start;
        this.ticks = Math.max(1, ticks);
        this.color = color & 0xFFFFFF;
    }

    public float progress(double now) {
        return (float) ((now - start) / ticks);
    }

    /** Nothing is left. */
    public boolean gone(double now) {
        return !forms && progress(now) >= 1;
    }

    /** It has run backwards to the end: there is nothing to dissolve any more. */
    boolean whole(double now) {
        return forms && progress(now) >= 1;
    }

    /** The threshold: from just under every value (no glowing band yet) to over all of them. */
    public float threshold(double now) {
        float done = Mth.clamp(progress(now), 0, 1);
        return Mth.lerp(forms ? 1 - done : done, -WIDTH, 1);
    }

    /** Makes the pattern's extent take in this point. */
    public void include(float x, float y, float z) {
        if (x < minX || y < minY || z < minZ || x > maxX || y > maxY || z > maxZ) {
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
            dirty = true;
        }
    }

    private void settle() {
        dirty = false;
        float dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
        switch (shape.kind()) {
            case SPHERE, POINT -> {
                boolean inside = shape.kind() == DissolveShape.Kind.SPHERE;
                originX = inside ? minX + shape.x() * dx : shape.x();
                originY = inside ? minY + shape.y() * dy : shape.y();
                originZ = inside ? minZ + shape.z() * dz : shape.z();
                float rx = Math.max(Math.abs(minX - originX), Math.abs(maxX - originX));
                float ry = Math.max(Math.abs(minY - originY), Math.abs(maxY - originY));
                float rz = Math.max(Math.abs(minZ - originZ), Math.abs(maxZ - originZ));
                reach = Math.max(1e-3f, Mth.sqrt(rx * rx + ry * ry + rz * rz));
            }
            case SWEEP -> {
                float len = Math.max(1e-4f, Mth.sqrt(shape.x() * shape.x() + shape.y() * shape.y() + shape.z() * shape.z()));
                originX = shape.x() / len;
                originY = shape.y() / len;
                originZ = shape.z() / len;
                from = Math.min(minX * originX, maxX * originX) + Math.min(minY * originY, maxY * originY) + Math.min(minZ * originZ, maxZ * originZ);
                span = Math.max(1e-3f, Math.abs(dx * originX) + Math.abs(dy * originY) + Math.abs(dz * originZ));
            }
            case NOISE -> {}
        }
    }

    /** When the cell at this point of pattern space goes, from 0 to 1, given the noise there. */
    public float value(float x, float y, float z, float noise) {
        if (shape.kind() == DissolveShape.Kind.NOISE) return shape.inward() ? 1 - noise : noise;
        if (dirty) settle();
        float along;
        if (shape.kind() == DissolveShape.Kind.SWEEP) {
            along = (x * originX + y * originY + z * originZ - from) / span;
        } else {
            float dx = x - originX, dy = y - originY, dz = z - originZ;
            along = Mth.sqrt(dx * dx + dy * dy + dz * dz) / reach;
        }
        along = Mth.clamp(along, 0, 1);
        if (shape.inward()) along = 1 - along;
        return along * (1 - shape.rough()) + noise * shape.rough();
    }

    /** How hot a cell of value {@code v} glows under {@code threshold}: 0 outside the band, 1 at its edge. */
    public static float heat(float v, float threshold) {
        if (v <= threshold || v >= threshold + WIDTH) return 0;
        return 1 - (v - threshold) / WIDTH;
    }

    /** Notes a glowing cell for the sparks: world coordinates, and its normal. */
    void sample(double x, double y, double z, float nx, float ny, float nz, long frame, long tick) {
        if (sampleFrame != frame) {
            sampleFrame = frame;
            sampled = 0;
        }
        seen = tick;
        // Once full, new ones overwrite old ones: the sparks only need to know roughly where the band is.
        int at = sampled < MAX_SAMPLES ? sampled++ : (int) (Math.abs(Double.doubleToLongBits(x * 7919 + y * 104729 + z * 1299709)) % MAX_SAMPLES);
        samples[at * 6] = (float) x;
        samples[at * 6 + 1] = (float) y;
        samples[at * 6 + 2] = (float) z;
        samples[at * 6 + 3] = nx;
        samples[at * 6 + 4] = ny;
        samples[at * 6 + 5] = nz;
    }

    /** Whether its glowing band was drawn lately (a target out of sight throws no sparks). */
    boolean visible(long tick) {
        return sampled > 0 && tick - seen <= 2;
    }
}
