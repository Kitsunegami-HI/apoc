package dev.apoc.ark.landing;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Which way something is, and how far.
 *
 * @param way    0 for north, 1 for north-east, and so on round to 7, north-west
 * @param blocks how far, as the crow flies
 */
public record Bearing(int way, int blocks) {
    private static final String[] WAYS = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};

    /** Of what is {@code dx} blocks east and {@code dz} south. */
    public static Bearing of(int dx, int dz) {
        return new Bearing(Mth.positiveModulo((int) Math.round(Math.atan2(dx, -dz) / (Math.PI / 4)), 8), (int) Math.round(Math.hypot(dx, dz)));
    }

    /** Such as "north-east, 180 blocks". */
    public Component text() {
        return Component.translatable("apoc_ark.bearing", direction(), blocks);
    }

    /** Which way alone, such as "north-east". */
    public Component direction() {
        return Component.translatable("apoc_ark.bearing." + WAYS[way]);
    }
}
