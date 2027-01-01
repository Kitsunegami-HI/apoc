package dev.apoc.fx.client.title;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/**
 * One card of titles: who did what, a name, a picture, at some spot of the screen for a while. Written in a resource pack
 * ({@link TitleCards}), drawn by {@link Titles}.
 *
 * @param at       where on the screen, in shares of its width and height: the side {@code align} names, and the middle of its height
 * @param vertical written downwards, its columns from right to left
 * @param over     over everything, a black screen too, at once, and whether or not the HUD shows; otherwise part of the HUD,
 *                 one after another, standing still while a screen is open
 * @param seconds  how long it stays once it is there
 */
public record TitleCard(Spot at, Align align, boolean vertical, boolean over, float seconds, List<Line> lines) {
    public static final Codec<TitleCard> CODEC = RecordCodecBuilder.create(i -> i.group(
            Spot.CODEC.fieldOf("at").forGetter(TitleCard::at),
            Align.CODEC.optionalFieldOf("align", Align.LEFT).forGetter(TitleCard::align),
            Codec.BOOL.optionalFieldOf("vertical", false).forGetter(TitleCard::vertical),
            Codec.BOOL.optionalFieldOf("over", false).forGetter(TitleCard::over),
            Codec.floatRange(0.5F, 60).optionalFieldOf("seconds", 4.5F).forGetter(TitleCard::seconds),
            Line.CODEC.listOf(1, 16).fieldOf("lines").forGetter(TitleCard::lines)
    ).apply(i, TitleCard::new));

    public record Spot(float x, float y) {
        static final Codec<Spot> CODEC = Codec.floatRange(0, 1).listOf(2, 2).xmap(l -> new Spot(l.get(0), l.get(1)), s -> List.of(s.x, s.y));
    }

    public enum Align implements StringRepresentable {
        LEFT, CENTER, RIGHT;

        static final Codec<Align> CODEC = StringRepresentable.fromEnum(Align::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * How a line is set: its size in shares of the screen's height, the room between its characters in shares of that, how
     * strong it shows, and the room before it in shares of its size.
     */
    public enum Style {
        /** What they did. */
        ROLE(0.0195F, 0.38F, 0.88F, 1.1F),
        /** The same in Latin letters, small and wide. */
        LATIN(0.0140F, 0.28F, 0.78F, 0.75F),
        /** Who. */
        NAME(0.039F, 0.12F, 1, 0.62F),
        /** A remark under a name. */
        NOTE(0.0170F, 0.12F, 0.80F, 0.6F),
        /** As big as it gets. */
        DISPLAY(0.085F, 0.22F, 1, 0.5F);

        final float size, tracking, strength, before;

        Style(float size, float tracking, float strength, float before) {
            this.size = size;
            this.tracking = tracking;
            this.strength = strength;
            this.before = before;
        }
    }

    /**
     * One line of a card: text in a style, a picture, or a hair's line. In a text {@code {these}} are small, as between the two
     * names of "{@code 琴葉 {饰} 琴葉}".
     *
     * @param size of a text, how many times as big as its style has it; of a picture its height, of a hair's line its length, in
     *             shares of the screen's height
     */
    public record Line(Optional<Style> style, String text, Optional<ResourceLocation> image, float size) {
        private record Raw(Optional<String> role, Optional<String> latin, Optional<String> name, Optional<String> note, Optional<String> display,
                           Optional<ResourceLocation> image, Optional<Float> rule, float scale, float height) {
            Optional<String> of(Style style) {
                return switch (style) {
                    case ROLE -> role;
                    case LATIN -> latin;
                    case NAME -> name;
                    case NOTE -> note;
                    case DISPLAY -> display;
                };
            }
        }

        static final Codec<Line> CODEC = RecordCodecBuilder.<Raw>create(i -> i.group(
                Codec.STRING.optionalFieldOf("role").forGetter(Raw::role),
                Codec.STRING.optionalFieldOf("latin").forGetter(Raw::latin),
                Codec.STRING.optionalFieldOf("name").forGetter(Raw::name),
                Codec.STRING.optionalFieldOf("note").forGetter(Raw::note),
                Codec.STRING.optionalFieldOf("display").forGetter(Raw::display),
                ResourceLocation.CODEC.optionalFieldOf("image").forGetter(Raw::image),
                Codec.floatRange(0.01F, 1).optionalFieldOf("rule").forGetter(Raw::rule),
                Codec.floatRange(0.25F, 4).optionalFieldOf("scale", 1F).forGetter(Raw::scale),
                Codec.floatRange(0.01F, 1).optionalFieldOf("height", 0.1F).forGetter(Raw::height)
        ).apply(i, Raw::new)).comapFlatMap(Line::of, Line::raw);

        /** Whether it is a hair's line. */
        boolean rule() {
            return style.isEmpty() && image.isEmpty();
        }

        private static DataResult<Line> of(Raw raw) {
            List<Line> is = Stream.of(
                    Stream.of(Style.values()).flatMap(s -> raw.of(s).stream().map(t -> new Line(Optional.of(s), t, Optional.empty(), raw.scale))),
                    raw.image.stream().map(p -> new Line(Optional.empty(), "", Optional.of(p), raw.height)),
                    raw.rule.stream().map(l -> new Line(Optional.empty(), "", Optional.empty(), l))).flatMap(s -> s).toList();
            return is.size() == 1 ? DataResult.success(is.getFirst()) : DataResult.error(() -> "a line is one of role, latin, name, note, display, image, rule");
        }

        private static Raw raw(Line line) {
            return new Raw(line.as(Style.ROLE), line.as(Style.LATIN), line.as(Style.NAME), line.as(Style.NOTE), line.as(Style.DISPLAY),
                    line.image, line.rule() ? Optional.of(line.size) : Optional.empty(), line.style.isPresent() ? line.size : 1, line.image.isPresent() ? line.size : 0.1F);
        }

        private Optional<String> as(Style which) {
            return style.filter(which::equals).map(s -> text);
        }
    }
}
