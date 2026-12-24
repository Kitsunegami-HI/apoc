package dev.apoc.facility.crossing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;

/**
 * One time that a level crossing rings, all told when it begins: the server says this once, and every client makes the bell,
 * the lamps and what is heard of the rails of it. Nothing comes, whichever it is.
 *
 * @param start the level's game time at which it began; all other times here are ticks from then
 * @param bell  for how long the bell strikes at its own pace
 * @param hum   how long the rails would take to come to their loudest; 0: they are silent
 * @param side  from where: 1 from where the coordinate along the track is greater, -1 from the other end
 */
public record Ringing(long start, Kind kind, int bell, int hum, int side) {
    public enum Kind implements StringRepresentable {
        /** The bell, then the rails, louder and louder, a gust along them, and three more strokes. */
        WHOLE,
        /** The bell alone. */
        BELL,
        /** As if it were whole, and in the middle it breaks off, all of it at once. */
        CUT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Ticks from the first stroke until the rails are heard. */
    public static final int RAILS = 100;
    /** Ticks a lamp is lit before the other is: each some fifty times a minute. */
    public static final int BLINK = 12;
    /** The last strokes, slower and slower, in ticks after {@link #bell}; and when the lamps go out. */
    private static final int[] LAST = {13, 31, 54};
    public static final int OUT = 78;

    private static final int LEAST_HUM = 500, MOST_HUM = 700;

    public static final Codec<Ringing> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("start").forGetter(Ringing::start),
            StringRepresentable.fromEnum(Kind::values).fieldOf("kind").forGetter(Ringing::kind),
            Codec.INT.fieldOf("bell").forGetter(Ringing::bell),
            Codec.INT.fieldOf("hum").forGetter(Ringing::hum),
            Codec.INT.fieldOf("side").forGetter(Ringing::side)
    ).apply(i, Ringing::new));

    /** One of some kind: two in three are whole, one in five is the bell alone. */
    public static Ringing draw(long start, RandomSource random) {
        float of = random.nextFloat();
        return of(start, of < 0.65f ? Kind.WHOLE : of < 0.85f ? Kind.BELL : Kind.CUT, random);
    }

    public static Ringing of(long start, Kind kind, RandomSource random) {
        int side = random.nextBoolean() ? 1 : -1, hum = Mth.nextInt(random, LEAST_HUM, MOST_HUM);
        return switch (kind) {
            case WHOLE -> new Ringing(start, kind, RAILS + hum, hum, side);
            case BELL -> new Ringing(start, kind, Mth.nextInt(random, 240, 480), 0, side);
            case CUT -> new Ringing(start, kind, RAILS + (int) (hum * Mth.nextFloat(random, 0.35f, 0.75f)), hum, side);
        };
    }

    /** After so many ticks it is over, and its lamps are dark. */
    public int length() {
        return kind == Kind.CUT ? bell : bell + OUT;
    }

    /** Which lamp is lit, 0 or 1; -1 for none. */
    public int lamp(double t) {
        if (t < 0 || t >= length()) return -1;
        int lit = Mth.floor(Math.min(t, bell) / BLINK) & 1;
        // At last they change with the strokes.
        return lit + last(t) & 1;
    }

    /** How many of the last strokes there have been. */
    public int last(double t) {
        int n = 0;
        while (kind != Kind.CUT && n < LAST.length && t >= bell + LAST[n]) n++;
        return n;
    }

    /** How near it seems, 0 to 1, by the rails: 0 while they are silent. */
    public double near(double t) {
        return hum == 0 || t >= bell ? 0 : Mth.clamp((t - RAILS) / hum, 0, 1);
    }
}
