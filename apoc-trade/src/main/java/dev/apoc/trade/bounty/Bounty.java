package dev.apoc.trade.bounty;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.trade.commission.Goal;
import java.util.Comparator;
import java.util.Optional;
import net.minecraft.advancements.critereon.NbtPredicate;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * Money for killing a kind of monster: {@code data/<namespace>/apoc_trade/bounty/<path>.json}.
 *
 * <pre>{@code
 * {"entity": "#apoc:elite", "money": 8}
 * }</pre>
 *
 * {@code entity} is an entity type, or a tag of them with {@code #}. Of several for one, the highest counts. Where one type
 * is many, as all of apoc-mobs' bosses are, {@code "kind": "tier"} names the string in the entity's data (as its spawn egg
 * or {@code /summon} has it) that says which it is: a player's first of each pays twice, not only the first of them all.
 */
public record Bounty(ExtraCodecs.TagOrElementLocation entity, int money, Optional<String> kind) {
    public static final Codec<Bounty> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("entity").forGetter(Bounty::entity),
            ExtraCodecs.POSITIVE_INT.fieldOf("money").forGetter(Bounty::money),
            Codec.STRING.optionalFieldOf("kind").forGetter(Bounty::kind)
    ).apply(i, Bounty::new));

    public static final CodecJsonLoader<Bounty> LOADER = new CodecJsonLoader<>("apoc_trade/bounty", CODEC) {};

    /** What killing a {@code type} pays, if anything. */
    public static Optional<Bounty> on(EntityType<?> type) {
        return LOADER.entries().values().stream().filter(b -> Goal.Kill.is(type, b.entity())).max(Comparator.comparingInt(Bounty::money));
    }

    /** What {@code killed}, which this is for, counts as: its type, and which of that type it is if this asks and it says. */
    public String kindOf(Entity killed) {
        String type = EntityType.getKey(killed.getType()).toString();
        if (kind.isEmpty()) return type;
        String which = NbtPredicate.getEntityTagToCompare(killed).getString(kind.get());
        return which.isEmpty() ? type : type + "#" + which;
    }
}
