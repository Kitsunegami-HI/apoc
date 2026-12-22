package dev.apoc.anomaly.relic;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.Mth;

/**
 * Points at the nearest anomaly within the working's radius, and turns the faster the nearer it is. All of it on the
 * client that draws it ({@code client.SeekerLook}), from the anomalies it knows of; the server has nothing to do with it.
 */
public record Seek() implements RelicEffect {
    public static final MapCodec<Seek> TYPE = MapCodec.unit(new Seek());
    /** Turns a second: with nothing to point at, where it first feels one, and right at its edge. */
    private static final float IDLE = 0.12f, FAR = 0.35f, NEAR = 5;

    @Override
    public MapCodec<Seek> codec() {
        return TYPE;
    }

    /** How fast it turns, in turns a second, {@code away} blocks from an anomaly's edge; less than 0 for none. */
    public static float speed(double away, float reach) {
        if (away < 0 || away > reach || reach <= 0) return IDLE;
        float near = 1 - (float) away / reach;
        return Mth.lerp(near * near * near, FAR, NEAR);
    }
}
