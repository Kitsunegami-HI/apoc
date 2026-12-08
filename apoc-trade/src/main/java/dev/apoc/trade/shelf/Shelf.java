package dev.apoc.trade.shelf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A shelf: what a trade point placed with {@code /apoc_trade shelf place} sells. Data,
 * {@code data/<namespace>/apoc_trade/shelf/<path>.json}:
 *
 * <pre>{@code
 * {
 *   "title": "Rations",
 *   "restock_minutes": 1440,
 *   "offers": [
 *     {
 *       "id": "bread",
 *       "icon": {"id": "minecraft:bread", "count": 3},
 *       "price": [{"type": "apoc:money", "amount": 20}],
 *       "reward": {"type": "apoc:item", "item": {"id": "minecraft:bread", "count": 3}},
 *       "limit": 4,
 *       "condition": {"type": "apoc:advancement", "advancement": "minecraft:story/smelt_iron"}
 *     }
 *   ]
 * }
 * }</pre>
 *
 * Only {@code offers}, and in each offer {@code reward}, are required. {@code price} is a list of the lib's {@link Cost}s,
 * all of them paid (none: free); {@code limit} is how many times one player may buy the offer per restock (none: no
 * limit); a shelf restocks every {@code restock_minutes} (default a day), counted in the server's time zone. An offer
 * whose {@code condition} fails is not shown to that player. {@code id} keeps a player's count when offers are added or
 * reordered (default: the offer's place in the list). {@code icon} defaults to the first item the reward gives.
 */
public record Shelf(Optional<Component> title, int restockMinutes, List<Offer> offers) {
    public static final int DAY_MINUTES = 24 * 60;

    public record Offer(Optional<String> id, Optional<ItemStack> icon, List<Cost> price, Reward reward,
                        Optional<Integer> limit, Optional<Condition> condition) {
        public static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("id").forGetter(Offer::id),
                ItemStack.CODEC.optionalFieldOf("icon").forGetter(Offer::icon),
                Cost.CODEC.listOf().optionalFieldOf("price", List.of()).forGetter(Offer::price),
                Reward.CODEC.fieldOf("reward").forGetter(Offer::reward),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("limit").forGetter(Offer::limit),
                Condition.CODEC.optionalFieldOf("condition").forGetter(Offer::condition)
        ).apply(i, Offer::new));

        /** Whether {@code player} is offered this at all. */
        public boolean shownTo(ServerPlayer player) {
            return condition.isEmpty() || condition.get().test(player);
        }

        /** What the screen shows: the icon given, else the first item the reward gives, else paper. */
        public ItemStack iconStack() {
            return icon.map(ItemStack::copy).or(() -> firstItem(reward)).orElseGet(() -> new ItemStack(Items.PAPER));
        }

        private static Optional<ItemStack> firstItem(Reward reward) {
            if (reward instanceof Rewards.Give give) return Optional.of(give.item().copy());
            if (reward instanceof Rewards.All all) {
                for (Reward r : all.rewards()) {
                    Optional<ItemStack> found = firstItem(r);
                    if (found.isPresent()) return found;
                }
            }
            return Optional.empty();
        }
    }

    public static final Codec<Shelf> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.optionalFieldOf("title").forGetter(Shelf::title),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("restock_minutes", DAY_MINUTES).forGetter(Shelf::restockMinutes),
            Offer.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("offers").forGetter(Shelf::offers)
    ).apply(i, Shelf::new));

    /** Every shelf in the loaded data packs. */
    public static final CodecJsonLoader<Shelf> LOADER = new CodecJsonLoader<>("apoc_trade/shelf", CODEC) {};

    /** The key a player's purchases of offer {@code index} are counted under. */
    public String key(int index) {
        return offers.get(index).id().orElse("#" + index);
    }

    public long restockMillis() {
        return restockMinutes * 60_000L;
    }
}
