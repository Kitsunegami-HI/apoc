package dev.apoc.trade.commission;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Reward;
import dev.apoc.trade.place.Place;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * Something a faction's merchants want done: {@code data/<namespace>/apoc_trade/commission/<path>.json}. How to write one,
 * from beginning to end: {@code docs/quest-content.md}.
 *
 * <pre>{@code
 * {
 *   "faction": "apoc_trade:military",
 *   "title": "Somebody was still on watch",
 *   "text": "Find out when the bunker went quiet.",
 *   "requires": [{"type": "apoc_trade:trust", "faction": "apoc_trade:military", "level": 2}],
 *   "offer": "always",
 *   "place": "apoc_trade:bunker",
 *   "goals": [
 *     {"type": "inspect", "at": "guard_booth"},
 *     {"type": "kill", "entity": "#apoc_trade:the_dead", "count": 5, "at": "inside"}
 *   ],
 *   "reward": {"type": "apoc_trade:money", "amount": 120},
 *   "trust": 100
 * }
 * }</pre>
 *
 * It is open to a player who meets all of {@code requires} (lib {@link Condition}s; nobody is shown one that is not), and
 * comes up as {@code offer} says ({@link Offer}: always by default, or by turns in a {@link Pool}). With a {@code place}
 * only while there is one in the ark's landing area; taken on, it is for the very one that was there. They do its
 * {@link Goal}s, in any order or with {@code "in_order": true} one after another, and come back to a merchant of the
 * {@code faction} for the {@code reward} (one of the lib's, optional) and {@code trust} (added to what they traded with the
 * faction). With {@code "promotes": 2} it is the way to trust level 2: offered when enough was traded for that level, which
 * comes only with it.
 */
public record Commission(ResourceLocation faction, Component title, Optional<Component> text, List<Condition> requires, Offer offer,
                         Optional<ResourceLocation> place, List<Goal> goals, boolean inOrder, Optional<Reward> reward, long trust, int promotes) {
    public static final Codec<Commission> CODEC = RecordCodecBuilder.<Commission>create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("faction").forGetter(Commission::faction),
            ComponentSerialization.CODEC.fieldOf("title").forGetter(Commission::title),
            ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Commission::text),
            Condition.CODEC.listOf().optionalFieldOf("requires", List.of()).forGetter(Commission::requires),
            Offer.CODEC.optionalFieldOf("offer", Offer.ALWAYS).forGetter(Commission::offer),
            ResourceLocation.CODEC.optionalFieldOf("place").forGetter(Commission::place),
            Goal.CODEC.listOf().fieldOf("goals").forGetter(Commission::goals),
            Codec.BOOL.optionalFieldOf("in_order", false).forGetter(Commission::inOrder),
            Reward.CODEC.optionalFieldOf("reward").forGetter(Commission::reward),
            Codec.LONG.optionalFieldOf("trust", 0L).forGetter(Commission::trust),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("promotes", 0).forGetter(Commission::promotes)
    ).apply(i, Commission::new)).validate(Commission::check);

    public static final CodecJsonLoader<Commission> LOADER = new CodecJsonLoader<>("apoc_trade/commission", CODEC) {};

    private static DataResult<Commission> check(Commission c) {
        // Not said of the list itself: a list with bounds says it is too short, when what is wrong is in the only goal there is.
        if (c.goals.isEmpty() || c.goals.size() > 16) return DataResult.error(() -> "a commission has 1 to 16 goals, not " + c.goals.size());
        if (c.offer.pool().isPresent() && c.offer.repeat() && c.goals.stream().allMatch(g -> g instanceof Goal.Advance)) {
            return DataResult.error(() -> "an advancement stays, and would pay again with each draw: in a pool, say \"repeat\": false");
        }
        if (c.place.isEmpty() && c.goals.stream().anyMatch(g -> g.common().at().isPresent())) {
            return DataResult.error(() -> "a goal says where (\"at\"), but the commission has no \"place\"");
        }
        return DataResult.success(c);
    }

    /** The place it is bound to, as the data packs have it. */
    public Optional<Place> where() {
        return place.flatMap(Place.LOADER::get);
    }

    /** Whether any merchant takes it, rather than its faction's alone: one of a pool that says so. */
    public boolean anywhere() {
        return offer.pool().flatMap(Pool.LOADER::get).map(Pool::anywhere).orElse(false);
    }
}
