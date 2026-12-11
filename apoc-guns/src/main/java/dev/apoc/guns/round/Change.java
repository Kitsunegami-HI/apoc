package dev.apoc.guns.round;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * What a special round makes of one of a gun's values. In data a number, or true or false, which it becomes; or
 * {@code {"multiply": 1.5, "add": 0}}.
 */
public record Change(Optional<Double> set, double multiply, double add) {
    private static final Codec<Change> OF_IT = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("multiply", 1.0).forGetter(Change::multiply),
            Codec.DOUBLE.optionalFieldOf("add", 0.0).forGetter(Change::add)
    ).apply(i, (multiply, add) -> new Change(Optional.empty(), multiply, add)));
    private static final Codec<Change> SET = Codec.either(Codec.DOUBLE, Codec.BOOL).xmap(
            value -> new Change(Optional.of(value.map(n -> n, b -> b ? 1.0 : 0.0)), 1, 0), change -> Either.left(change.set.orElseThrow()));
    public static final Codec<Change> CODEC = Codec.either(SET, OF_IT).xmap(Either::unwrap, change -> change.set.isPresent() ? Either.left(change) : Either.right(change));

    private double number(double was) {
        return set.orElse(was * multiply + add);
    }

    /** What becomes of {@code was}: a number, or true or false, as it was. Whole numbers are rounded down. */
    @SuppressWarnings("unchecked")
    public <T> T of(T was) {
        if (was instanceof Boolean b) return (T) (Boolean) (number(b ? 1 : 0) > 0);
        if (was instanceof Integer n) return (T) (Integer) (int) Math.floor(number(n.doubleValue()));
        if (was instanceof Long n) return (T) (Long) (long) Math.floor(number(n.doubleValue()));
        if (was instanceof Float n) return (T) (Float) (float) number(n.doubleValue());
        if (was instanceof Double n) return (T) (Double) number(n.doubleValue());
        return was;
    }
}
