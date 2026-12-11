package dev.apoc.fx.client.view;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * What a lamp in the hand, or goggles or a thermal imager before the eyes, make of the picture. Read from resource packs
 * ({@code assets/<namespace>/apoc_fx/view/<path>.json}, id {@code <namespace>:<path>}), one file for each; whatever it
 * leaves out is as in {@link Dial#standard}. The fields and their ranges are in the design doc, apoc-fx, "视野".
 */
public record View(Kind kind, Shape shape, Picture picture, Grain grain, Glow glow) {
    public static final Dial RADIUS = new Dial("shape", "radius", 0.05f, 1.2f, 0.45f, 3), SPREAD = new Dial("shape", "spread", 0, 1, 0.4f, 3),
            SOFTNESS = new Dial("shape", "softness", 0, 1, 0.06f, 2), OUTSIDE = new Dial("shape", "outside", 0, 1, 1, 2),
            HIGHLIGHTS = new Dial("shape", "highlights", 0, 1, 0, 2), VIGNETTE = new Dial("shape", "vignette", 0, 1, 0.3f, 2),
            BULGE = new Dial("shape", "bulge", 0, 0.6f, 0, 2);
    public static final Dial LIGHT = new Dial("picture", "light", 0, 1, 0.5f, 2), GAIN = new Dial("picture", "gain", 0, 5, 1, 2),
            CONTRAST = new Dial("picture", "contrast", 0.3f, 2.5f, 1, 2), HAZE = new Dial("picture", "haze", 0, 0.4f, 0, 2),
            PHOSPHOR = new Dial("picture", "phosphor", 0, 1, 0, 2), BLUR = new Dial("picture", "blur", 0, 1, 0, 2),
            LINES = new Dial("picture", "lines", 0, 1080, 0, 0), RANGE = new Dial("picture", "range", 0, 128, 0, 0);
    public static final Dial GRAIN = new Dial("grain", "amount", 0, 1, 0, 2), GRAIN_SIZE = new Dial("grain", "size", 1, 10, 2, 1),
            SPECKS = new Dial("grain", "specks", 0, 1, 0, 2);
    public static final Dial GLOW = new Dial("glow", "amount", 0, 3, 0, 2), GLOW_THRESHOLD = new Dial("glow", "threshold", 0, 0.95f, 0.6f, 2),
            GLOW_REACH = new Dial("glow", "reach", 0.005f, 0.1f, 0.03f, 3), DAZZLE = new Dial("glow", "dazzle", 0, 1, 0, 2);

    /** Every number of a view, in the order of the file. */
    public static final List<Dial> DIALS = List.of(RADIUS, SPREAD, SOFTNESS, OUTSIDE, HIGHLIGHTS, VIGNETTE, BULGE, LIGHT, GAIN, CONTRAST, HAZE, PHOSPHOR,
            BLUR, LINES, RANGE, GRAIN, GRAIN_SIZE, SPECKS, GLOW, GLOW_THRESHOLD, GLOW_REACH, DAZZLE);

    public static final Codec<View> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kind.CODEC.fieldOf("kind").forGetter(View::kind),
            Shape.CODEC.optionalFieldOf("shape", Shape.STANDARD).forGetter(View::shape),
            Picture.CODEC.optionalFieldOf("picture", Picture.STANDARD).forGetter(View::picture),
            Grain.CODEC.optionalFieldOf("grain", Grain.NONE).forGetter(View::grain),
            Glow.CODEC.optionalFieldOf("glow", Glow.NONE).forGetter(View::glow)
    ).apply(i, View::new));

    public enum Kind implements StringRepresentable {
        /** Shines ahead: what its circle does not reach is as dark as it is there, so there is nothing of it by day. */
        LAMP,
        /** Before the eyes: round the circles there is the housing, and it is the same by day, or worse ({@link Glow#dazzle()}). */
        GOGGLES,
        /** Before the eyes too: what is warm ({@link Heat}) shows white, and all else dark and grey, whatever light there is. */
        THERMAL;

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The circles in which one sees. A thermal imager has none but one wide picture instead: there {@code radius} is that
     * of its corners, and {@code spread} how far it stays from the edges of the screen.
     *
     * @param circles    1, 2 or 4, side by side
     * @param radius     of each, as a share of the screen's height
     * @param spread     from the middle of one to that of the next, likewise
     * @param softness   the share of the radius over which the edge fades
     * @param outside    how dark it is outside them: 1 is black
     * @param highlights how much of that what is bright is spared (a lamp)
     * @param vignette   how much darker it gets towards the edge of a circle
     * @param bulge      how much the picture bulges, like a barrel
     */
    public record Shape(int circles, float radius, float spread, float softness, float outside, float highlights, float vignette, float bulge) {
        static final Shape STANDARD = new Shape(1, RADIUS.standard(), SPREAD.standard(), SOFTNESS.standard(), OUTSIDE.standard(), HIGHLIGHTS.standard(),
                VIGNETTE.standard(), BULGE.standard());
        public static final Codec<Shape> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.validate(n -> n == 1 || n == 2 || n == 4 ? DataResult.success(n) : DataResult.error(() -> "circles is 1, 2 or 4, not " + n))
                        .optionalFieldOf("circles", 1).forGetter(Shape::circles),
                RADIUS.field().forGetter(Shape::radius),
                SPREAD.field().forGetter(Shape::spread),
                SOFTNESS.field().forGetter(Shape::softness),
                OUTSIDE.field().forGetter(Shape::outside),
                HIGHLIGHTS.field().forGetter(Shape::highlights),
                VIGNETTE.field().forGetter(Shape::vignette),
                BULGE.field().forGetter(Shape::bulge)
        ).apply(i, Shape::new));
    }

    /**
     * The picture in the circles. Of a thermal imager, {@code gain} is for what is warm, and the rest for what is not.
     *
     * @param light    how bright the world itself is drawn, before any of this: 1 is as with vanilla's night vision
     * @param gain     times as bright
     * @param contrast about a dark grey
     * @param haze     how grey black is
     * @param phosphor how much of the colour is gone: 0 none, 1 all of it
     * @param color    times this colour
     * @param blur     how far
     * @param lines    the picture is made of that many lines; 0: of the screen's own
     * @param range    blocks to where it ends; 0: nowhere
     */
    public record Picture(float light, float gain, float contrast, float haze, float phosphor, int color, float blur, float lines, float range) {
        static final Picture STANDARD = new Picture(LIGHT.standard(), GAIN.standard(), CONTRAST.standard(), HAZE.standard(), PHOSPHOR.standard(), 0xFFFFFF,
                BLUR.standard(), LINES.standard(), RANGE.standard());
        public static final Codec<Picture> CODEC = RecordCodecBuilder.create(i -> i.group(
                LIGHT.field().forGetter(Picture::light),
                GAIN.field().forGetter(Picture::gain),
                CONTRAST.field().forGetter(Picture::contrast),
                HAZE.field().forGetter(Picture::haze),
                PHOSPHOR.field().forGetter(Picture::phosphor),
                AtmosphereProfile.COLOR.optionalFieldOf("color", 0xFFFFFF).forGetter(Picture::color),
                BLUR.field().forGetter(Picture::blur),
                LINES.field().forGetter(Picture::lines),
                RANGE.field().forGetter(Picture::range)
        ).apply(i, Picture::new));
    }

    /**
     * Grain, another every fiftieth of a second.
     *
     * @param size   of a grain, in pixels of a screen 1080 high
     * @param specks how many bright specks there are in it
     */
    public record Grain(float amount, float size, float specks) {
        static final Grain NONE = new Grain(GRAIN.standard(), GRAIN_SIZE.standard(), SPECKS.standard());
        public static final Codec<Grain> CODEC = RecordCodecBuilder.create(i -> i.group(
                GRAIN.field().forGetter(Grain::amount),
                GRAIN_SIZE.field().forGetter(Grain::size),
                SPECKS.field().forGetter(Grain::specks)
        ).apply(i, Grain::new));
    }

    /**
     * Bright things dazzle; to a thermal imager, warm ones.
     *
     * @param threshold how bright they have to be
     * @param reach     how far the glow round them goes, as a share of the screen's height
     * @param dazzle    how much of the picture goes when it is bright all round (goggles): 1 is nearly all of it
     */
    public record Glow(float amount, float threshold, float reach, float dazzle) {
        static final Glow NONE = new Glow(GLOW.standard(), GLOW_THRESHOLD.standard(), GLOW_REACH.standard(), DAZZLE.standard());
        public static final Codec<Glow> CODEC = RecordCodecBuilder.create(i -> i.group(
                GLOW.field().forGetter(Glow::amount),
                GLOW_THRESHOLD.field().forGetter(Glow::threshold),
                GLOW_REACH.field().forGetter(Glow::reach),
                DAZZLE.field().forGetter(Glow::dazzle)
        ).apply(i, Glow::new));
    }
}
