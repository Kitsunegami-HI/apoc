package dev.apoc.fx.client.light;

/**
 * What {@link LocalLights} makes of the light of a block that shines, which vanilla knows only to be so bright.
 *
 * @param color   {@code 0xRRGGBB}
 * @param tint    how much of that colour what it lights takes on, from 0 to 1
 * @param reach   how far it shines: the block's own light level
 * @param flicker how bright it is
 * @param glow    how strong a haze of its colour there is round it, from 0 to 1
 */
public record LocalLight(int color, float tint, int reach, Flicker flicker, float glow) {
    public LocalLight {
        if (reach < 1 || reach > 15) throw new IllegalArgumentException("no such light level: " + reach);
    }

    /** A lamp like any other: nothing is made of it but next to one that is not. */
    public static LocalLight plain(int reach) {
        return new LocalLight(0xFFFFFF, 0, reach, Flicker.STEADY, 0);
    }

    boolean isPlain() {
        return tint == 0 && glow == 0 && flicker == Flicker.STEADY;
    }
}
