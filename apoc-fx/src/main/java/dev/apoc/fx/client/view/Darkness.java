package dev.apoc.fx.client.view;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;

/**
 * The dark, to an eye with nothing to help it: what is dark in the picture is pressed, the harder the darker it is, and
 * what is bright stays as it was. {@code assets/apoc_fx/apoc_fx/darkness.json}.
 *
 * @param strength  how hard
 * @param threshold below what brightness
 * @param floor     how much is left of what is darkest
 */
public record Darkness(float strength, float threshold, float floor) {
    public static final Dial STRENGTH = new Dial("night", "strength", 0, 6, 1.6f, 2), THRESHOLD = new Dial("night", "threshold", 0.05f, 1, 0.38f, 2),
            FLOOR = new Dial("night", "floor", 0, 0.5f, 0.02f, 3);
    public static final List<Dial> DIALS = List.of(STRENGTH, THRESHOLD, FLOOR);
    public static final Darkness STANDARD = new Darkness(STRENGTH.standard(), THRESHOLD.standard(), FLOOR.standard());

    public static final Codec<Darkness> CODEC = RecordCodecBuilder.create(i -> i.group(
            STRENGTH.field().forGetter(Darkness::strength),
            THRESHOLD.field().forGetter(Darkness::threshold),
            FLOOR.field().forGetter(Darkness::floor)
    ).apply(i, Darkness::new));

    /** How dark it is for an eye with {@code sky} of the sky's light (0–15): 0 outdoors by day, 1 at night and underground. */
    static float nightness(int sky, float daylight) {
        return Math.clamp(1 - sky / 15f * daylight, 0f, 1f);
    }

    /** How dark it is to stand there, {@code block} of lamps' light (0–15) counted too: what there is for a lamp to do. */
    static float gloom(int sky, int block, float daylight) {
        return Math.clamp(1 - Math.max(sky / 15f * daylight, block / 15f), 0f, 1f);
    }

    /** 0–1, from what vanilla takes off the sky (1 at noon to 0.2 at night). */
    static float daylight(float skyDarken) {
        return Math.clamp((skyDarken - 0.2f) / 0.8f, 0f, 1f);
    }
}
