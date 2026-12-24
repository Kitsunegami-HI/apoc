package dev.apoc.fx.tone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.util.Mth;

/**
 * How a colour is changed: drawn toward the grey of its own brightness ({@code saturation} 1 leaves it, 0 is grey), then each
 * channel multiplied. Light and dark stay where they are, so the drawing on a block survives. {@code opacity}: how much is
 * left of what a texture covers.
 */
public record Tone(float saturation, float red, float green, float blue, float opacity) {
    public static final Tone NONE = new Tone(1, 1, 1, 1);

    public Tone(float saturation, float red, float green, float blue) {
        this(saturation, red, green, blue, 1);
    }

    private static final Codec<List<Float>> CHANNELS = Codec.floatRange(0, 4).listOf()
            .validate(l -> l.size() == 3 ? DataResult.success(l) : DataResult.error(() -> "multiply takes red, green and blue, not " + l.size() + " numbers"));

    public static final Codec<Tone> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 2).optionalFieldOf("saturation", 1f).forGetter(Tone::saturation),
            CHANNELS.optionalFieldOf("multiply", List.of(1f, 1f, 1f)).forGetter(t -> List.of(t.red, t.green, t.blue)),
            Codec.floatRange(0, 1).optionalFieldOf("opacity", 1f).forGetter(Tone::opacity))
            .apply(i, (saturation, m, opacity) -> new Tone(saturation, m.get(0), m.get(1), m.get(2), opacity)));

    /** Whether it changes nothing. */
    public boolean isNone() {
        return equals(NONE);
    }

    /** {@code 0x??RRGGBB} toned; the top byte stays as it is. */
    public int rgb(int color) {
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        float grey = grey(r, g, b);
        return color & 0xFF000000 | channel(r, grey, red) << 16 | channel(g, grey, green) << 8 | channel(b, grey, blue);
    }

    /** The same for {@code 0xAABBGGRR}, the order a texture's pixels have in memory, and the opacity as well. */
    public int abgr(int color) {
        int r = color & 255, g = color >> 8 & 255, b = color >> 16 & 255;
        float grey = grey(r, g, b);
        return Math.round((color >>> 24) * opacity) << 24 | channel(b, grey, blue) << 16 | channel(g, grey, green) << 8 | channel(r, grey, red);
    }

    private static float grey(int r, int g, int b) {
        return 0.299f * r + 0.587f * g + 0.114f * b;
    }

    private int channel(int value, float grey, float by) {
        return Mth.clamp(Math.round((grey + (value - grey) * saturation) * by), 0, 255);
    }
}
