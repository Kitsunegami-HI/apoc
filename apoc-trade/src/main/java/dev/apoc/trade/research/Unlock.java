package dev.apoc.trade.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Reward;
import dev.apoc.trade.trust.TrustCondition;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

/**
 * Something a player unlocks for good: {@code data/<namespace>/apoc_trade/unlock/<path>.json}.
 *
 * <pre>{@code
 * {
 *   "title": "Chain armour",
 *   "text": "Links, riveted one at a time.",
 *   "recipes": ["apoc_trade:chainmail_helmet"],
 *   "pieces": 3,
 *   "research": {
 *     "faction": "apoc_trade:military",
 *     "price": [{"type": "apoc_trade:notes", "count": 3}, {"type": "apoc:money", "amount": 200}],
 *     "minutes": 180,
 *     "condition": {"type": "apoc_trade:trust", "faction": "apoc_trade:military", "level": 2}
 *   }
 * }
 * }</pre>
 *
 * Only {@code title} is required. Nobody crafts {@code recipes} before they have it ({@link CraftingGate}). It is had by
 * an {@code apoc_trade:unlock} reward, whole or by the piece ({@code pieces} of them make it whole; default 1), or by
 * {@code research}: handed to a merchant of {@code faction} with the {@code price}, it is done {@code minutes} of real
 * time later, whether the player is on or not. A research whose {@code condition} the player does not meet is shown with
 * {@code locked_text} as the reason, or without one not shown (like a shelf's offer). {@code reward} is given along with
 * it.
 */
public record Unlock(Component title, Optional<Component> text, List<ResourceLocation> recipes, int pieces, Optional<Reward> reward,
                     Optional<Research> research) {
    public record Research(ResourceLocation faction, List<Cost> price, int minutes, Optional<Condition> condition, Optional<Component> lockedText) {
        static final Codec<Research> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("faction").forGetter(Research::faction),
                Cost.CODEC.listOf().optionalFieldOf("price", List.of()).forGetter(Research::price),
                ExtraCodecs.POSITIVE_INT.fieldOf("minutes").forGetter(Research::minutes),
                Condition.CODEC.optionalFieldOf("condition").forGetter(Research::condition),
                ComponentSerialization.CODEC.optionalFieldOf("locked_text").forGetter(Research::lockedText)
        ).apply(i, Research::new));

        public boolean openTo(ServerPlayer player) {
            return condition.isEmpty() || condition.get().test(player);
        }

        /** Why it is not open to a player who does not meet the condition; empty if they are not to know of it. */
        public Optional<Component> lockedReason() {
            return lockedText.or(() -> TrustCondition.wanting(condition));
        }
    }

    public static final Codec<Unlock> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("title").forGetter(Unlock::title),
            ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Unlock::text),
            ResourceLocation.CODEC.listOf().optionalFieldOf("recipes", List.of()).forGetter(Unlock::recipes),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("pieces", 1).forGetter(Unlock::pieces),
            Reward.CODEC.optionalFieldOf("reward").forGetter(Unlock::reward),
            Research.CODEC.optionalFieldOf("research").forGetter(Unlock::research)
    ).apply(i, Unlock::new));

    public static final CodecJsonLoader<Unlock> LOADER = new CodecJsonLoader<>("apoc_trade/unlock", CODEC) {};

    /** The title of {@code id}, or the id. */
    public static Component title(ResourceLocation id) {
        return LOADER.get(id).map(Unlock::title).orElse(Component.literal(id.toString()));
    }
}
