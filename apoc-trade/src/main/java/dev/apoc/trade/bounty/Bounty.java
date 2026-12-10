package dev.apoc.trade.bounty;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.trade.commission.Commission;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;

/**
 * Money for killing a kind of monster: {@code data/<namespace>/apoc_trade/bounty/<path>.json}.
 *
 * <pre>{@code
 * {"entity": "#apoc:elite", "money": 8}
 * }</pre>
 *
 * {@code entity} is an entity type, or a tag of them with {@code #}. Of several for one, the highest counts.
 */
public record Bounty(ExtraCodecs.TagOrElementLocation entity, int money) {
    public static final Codec<Bounty> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("entity").forGetter(Bounty::entity),
            ExtraCodecs.POSITIVE_INT.fieldOf("money").forGetter(Bounty::money)
    ).apply(i, Bounty::new));

    public static final CodecJsonLoader<Bounty> LOADER = new CodecJsonLoader<>("apoc_trade/bounty", CODEC) {};

    /** What killing a {@code type} pays; 0 if nothing. */
    public static int on(EntityType<?> type) {
        return LOADER.entries().values().stream().filter(b -> Commission.Kill.is(type, b.entity())).mapToInt(Bounty::money).max().orElse(0);
    }
}
