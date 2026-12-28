package dev.apoc.instance;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Codecs to which a field they do not know is an error: a misspelt one would otherwise go unnoticed. NeoForge's own are let be. */
public final class Strict {
    private Strict() {}

    /** {@code codec}, strict. */
    public static <A> Codec<A> of(MapCodec<A> codec) {
        return Codec.of(codec.encoder(), new Decoder<>() {
            @Override
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                return known(ops, input, codec.keys(ops)).flatMap(fine -> codec.codec().decode(ops, input));
            }
        });
    }

    /**
     * {@code codec}, of what goes by a {@code type}, strict.
     *
     * @param fields what a thing read has for fields, by its type
     * @param more   those there may be besides: {@code type} itself, and whatever else is read from the same object
     */
    public static <A> Codec<A> typed(Codec<A> codec, Function<A, MapCodec<?>> fields, String... more) {
        return Codec.of(codec, new Decoder<>() {
            @Override
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                return codec.decode(ops, input).flatMap(read ->
                        known(ops, input, Stream.concat(fields.apply(read.getFirst()).keys(ops), Stream.of(more).map(ops::createString))).map(fine -> read));
            }
        });
    }

    private static <T> DataResult<T> known(DynamicOps<T> ops, T input, Stream<T> fields) {
        var known = fields.collect(Collectors.toSet());
        String unknown = ops.getMapValues(input).result().orElseGet(Stream::empty).map(Pair::getFirst)
                .filter(key -> !known.contains(key)).map(key -> ops.getStringValue(key).result().orElse("?"))
                .filter(key -> !key.startsWith("neoforge:")).collect(Collectors.joining(", "));
        return unknown.isEmpty() ? DataResult.success(input) : DataResult.error(() -> "no such field: " + unknown);
    }
}
