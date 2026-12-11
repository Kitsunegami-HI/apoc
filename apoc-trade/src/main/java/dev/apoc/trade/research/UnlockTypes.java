package dev.apoc.trade.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Reward;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What data packs give, ask for and look at unlocks with: the rewards {@code apoc_trade:unlock} and {@code
 * apoc_trade:notes}, the cost {@code apoc_trade:notes}, the condition {@code apoc_trade:unlocked}. And the two items
 * that are worth nothing until extracted with (both {@code #apoc:intel}; apoc-raid settles them into the rewards).
 */
public final class UnlockTypes {
    private static final DeferredRegister<MapCodec<? extends Reward>> REWARDS = DeferredRegister.create(ApocRegistries.REWARD_TYPE, ApocTrade.MODID);
    private static final DeferredRegister<MapCodec<? extends Cost>> COSTS = DeferredRegister.create(ApocRegistries.COST_TYPE, ApocTrade.MODID);
    private static final DeferredRegister<MapCodec<? extends Condition>> CONDITIONS = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocTrade.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocTrade.MODID);

    public static final DeferredItem<Item> RESEARCH_NOTES = ITEMS.registerSimpleItem("research_notes", new Item.Properties().rarity(Rarity.RARE));
    public static final DeferredItem<Item> BLUEPRINT_FRAGMENT = ITEMS.registerSimpleItem("blueprint_fragment", new Item.Properties().rarity(Rarity.RARE));

    static {
        REWARDS.register("unlock", () -> Give.CODEC);
        REWARDS.register("notes", () -> Notes.CODEC);
        COSTS.register("notes", () -> NotesCost.CODEC);
        CONDITIONS.register("unlocked", () -> Unlocked.CODEC);
    }

    private UnlockTypes() {}

    public static void register(IEventBus modBus) {
        REWARDS.register(modBus);
        COSTS.register(modBus);
        CONDITIONS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.INGREDIENTS) return;
            event.accept(RESEARCH_NOTES);
            event.accept(BLUEPRINT_FRAGMENT);
        });
    }

    /**
     * {@code apoc_trade:unlock}: an {@link Unlock}. {@code {"type": "apoc_trade:unlock", "unlock": "apoc_trade:chainmail"}}
     * the whole of it, with {@code "pieces": 1} so many pieces. {@code unlock} may be a list: one of those the data packs
     * have and the player has not got, at random; nothing if they have them all. Without {@code unlock}: one of all that
     * come in pieces.
     */
    public record Give(List<ResourceLocation> unlock, Optional<Integer> pieces) implements Reward {
        private static final Codec<List<ResourceLocation>> ONE_OR_MORE =
                Codec.withAlternative(ResourceLocation.CODEC.listOf(1, Integer.MAX_VALUE), ResourceLocation.CODEC, List::of);
        public static final MapCodec<Give> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ONE_OR_MORE.optionalFieldOf("unlock", List.of()).forGetter(Give::unlock),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("pieces").forGetter(Give::pieces)
        ).apply(i, Give::new));

        @Override
        public MapCodec<Give> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Util.getRandomSafe(among().stream().filter(id -> !Unlocks.has(player, id)).toList(), player.getRandom()).ifPresent(id -> {
                if (pieces.isPresent()) Unlocks.givePieces(player, id, pieces.get());
                else Unlocks.give(player, id);
            });
        }

        private List<ResourceLocation> among() {
            if (unlock.size() == 1) return unlock;
            return Unlock.LOADER.entries().entrySet().stream().filter(e -> unlock.isEmpty() ? e.getValue().pieces() > 1 : unlock.contains(e.getKey()))
                    .map(Map.Entry::getKey).toList();
        }

        public Component describe() {
            if (unlock.size() != 1 && pieces.isPresent()) return Component.translatable("apoc_trade.shelf.gives.some_pieces", pieces.get());
            if (unlock.size() != 1) return Component.translatable("apoc_trade.shelf.gives.some_unlock");
            return Component.translatable(pieces.isPresent() ? "apoc_trade.shelf.gives.pieces" : "apoc_trade.shelf.gives.unlock", Unlock.title(unlock.get(0)), pieces.orElse(1));
        }
    }

    /** {@code apoc_trade:notes}: research notes, kept for the player. {@code {"type": "apoc_trade:notes", "count": 2}}. */
    public record Notes(int count) implements Reward {
        public static final MapCodec<Notes> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Notes::count)
        ).apply(i, Notes::new));

        @Override
        public MapCodec<Notes> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Unlocks.setNotes(player, (int) Math.min(Integer.MAX_VALUE, (long) Unlocks.notes(player) + count));
            player.sendSystemMessage(Component.translatable("apoc_trade.notes.got", count, Unlocks.notes(player)));
        }
    }

    /** {@code apoc_trade:notes}: research notes the player had settled, as the reward gives. */
    public record NotesCost(int count) implements Cost {
        public static final MapCodec<NotesCost> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(NotesCost::count)
        ).apply(i, NotesCost::new));

        @Override
        public MapCodec<NotesCost> codec() {
            return CODEC;
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return Unlocks.notes(player) >= count;
        }

        @Override
        public boolean pay(ServerPlayer player) {
            if (!canPay(player)) return false;
            Unlocks.setNotes(player, Unlocks.notes(player) - count);
            return true;
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc_trade.shelf.gives.item", count, RESEARCH_NOTES.get().getDescription());
        }
    }

    /** {@code apoc_trade:unlocked}: the player has an unlock. {@code {"type": "apoc_trade:unlocked", "unlock": "apoc_trade:chainmail"}}. */
    public record Unlocked(ResourceLocation unlock) implements Condition {
        public static final MapCodec<Unlocked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("unlock").forGetter(Unlocked::unlock)
        ).apply(i, Unlocked::new));

        @Override
        public MapCodec<Unlocked> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Unlocks.has(player, unlock);
        }
    }
}
