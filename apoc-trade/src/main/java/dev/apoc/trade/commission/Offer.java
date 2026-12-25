package dev.apoc.trade.commission;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * How a commission comes up once it is open to a player: {@code "always"}, there until it is done, once each; or in a
 * {@link Pool}, {@code {"pool": "apoc_trade:daily", "weight": 10, "repeat": true}}: drawn as often as its {@code weight} (1
 * by default) is to the others', and with {@code repeat} (the default) again after it was done.
 */
public record Offer(Optional<ResourceLocation> pool, int weight, boolean repeat) {
    public static final Offer ALWAYS = new Offer(Optional.empty(), 1, false);

    private static final Codec<Offer> DRAWN = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("pool").forGetter(o -> o.pool.orElseThrow()),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Offer::weight),
            Codec.BOOL.optionalFieldOf("repeat", true).forGetter(Offer::repeat)
    ).apply(i, (pool, weight, repeat) -> new Offer(Optional.of(pool), weight, repeat)));
    private static final Codec<Offer> STANDING = Codec.STRING.comapFlatMap(
            s -> s.equals("always") ? DataResult.success(ALWAYS) : DataResult.error(() -> "an offer is \"always\" or {\"pool\": ...}, not " + s), o -> "always");

    public static final Codec<Offer> CODEC = Codec.either(STANDING, DRAWN).xmap(Either::unwrap, o -> o.pool.isEmpty() ? Either.left(o) : Either.right(o));
}
