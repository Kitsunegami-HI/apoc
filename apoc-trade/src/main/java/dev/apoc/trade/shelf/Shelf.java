package dev.apoc.trade.shelf;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.trust.TrustCondition;
import dev.apoc.trade.value.DisasterPrices;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.trade.wallet.TradeRewards;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import org.slf4j.Logger;

/**
 * A shelf: what a trade point placed with {@code /apoc_trade shelf place} sells. Data,
 * {@code data/<namespace>/apoc_trade/shelf/<path>.json}:
 *
 * <pre>{@code
 * {
 *   "title": "Rations",
 *   "restock_minutes": 1440,
 *   "style": "apoc_ui:arcane",
 *   "offers": [
 *     {
 *       "id": "bread",
 *       "icon": {"id": "minecraft:bread", "count": 3},
 *       "price": [{"type": "apoc:money", "amount": 20}],
 *       "reward": {"type": "apoc:item", "item": {"id": "minecraft:bread", "count": 3}},
 *       "limit": 4,
 *       "multiplier": 2.2,
 *       "chance": 0.1,
 *       "category": "food",
 *       "condition": {"type": "apoc:advancement", "advancement": "minecraft:story/smelt_iron"},
 *       "locked_text": "Smelt iron first"
 *     }
 *   ]
 * }
 * }</pre>
 *
 * Only {@code offers}, and in each offer {@code reward}, are required. {@code style} is the apoc-ui skin the screen draws
 * the shelf in (such as {@code apoc_ui:arcane} for a magic-side merchant; none: the default skin, and so is an id no
 * resource pack has). {@code price} is a list of the lib's {@link Cost}s,
 * all of them paid ({@code []}: free); without it, the price is what the goods are worth ({@link Values}) and more
 * (config {@code [value] shelf}, or the offer's own {@code multiplier}), and what nobody knows the worth of cannot be had; {@code limit} is how many times one player may buy the offer per restock (none: no
 * limit); a shelf restocks every {@code restock_minutes} (default a day), counted in the server's time zone, or, at a
 * stall that moves, when it moves ({@link Restock}). An offer with a {@code chance} (0 to 1) is stocked only at some
 * restocks, that share of them, picked by lot for each restock and the same for everyone; at the others it is not there. An offer
 * whose {@code condition} fails is shown greyed out with {@code locked_text} (a text component) as the reason, or, with no
 * {@code locked_text}, not shown to that player at all ({@code apoc_trade:trust} conditions have a reason of their own). {@code category} (a word such as {@code food}) puts the offer
 * under a tab of that name ({@code apoc_trade.category.<category>} in the language files, else the word itself); offers
 * without one appear only under "All". {@code id} keeps a player's count when offers are added or reordered (default:
 * the offer's place in the list). {@code icon} defaults to the first item the reward gives; an offer
 * that gives no item but pays money (a buy-back) shows the scrip, named for the money it pays; anything else, paper.
 *
 * <p>An offer whose reward pays money ({@code apoc_trade:money}, also inside {@code apoc:all}) must have a {@code limit}:
 * one without is left out when the data loads, with a warning, so no shelf is an unlimited source of money (design doc,
 * income and sinks). An offer may have {@code neoforge:conditions} of its own ({@code neoforge:mod_loaded}, for another
 * mod's items) and is left out when they fail. A shelf left with no offers is left out too.
 */
public record Shelf(Optional<Component> title, int restockMinutes, List<Offer> offers, Optional<ResourceLocation> style) {
    private static final Logger LOG = LogUtils.getLogger();
    public static final int DAY_MINUTES = 24 * 60;

    /** A shelf in the default skin (tests and scenes). */
    public Shelf(Optional<Component> title, int restockMinutes, List<Offer> offers) {
        this(title, restockMinutes, offers, Optional.empty());
    }

    /** The price of what has none, which nobody can pay. */
    private static final Cost NO_PRICE = new Cost() {
        @Override
        public MapCodec<? extends Cost> codec() {
            throw new UnsupportedOperationException("not data");
        }

        @Override
        public boolean available() {
            return false;
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return false;
        }

        @Override
        public boolean pay(ServerPlayer player) {
            return false;
        }

        @Override
        public Component describe() {
            return Component.literal("?");
        }
    };

    /**
     * @param multiplier what an offer without a price asks, as times what its goods are worth: the config's
     *                   {@code [value] shelf} (1.5) if empty. A black market asks more of some things than of others.
     *                   With a {@code price}, it is not used.
     * @param chance     how likely the offer is to be stocked at a restock ({@link Shelf#stocked}); empty: always
     */
    public record Offer(Optional<String> id, Optional<ItemStack> icon, Optional<List<Cost>> asked, Reward reward,
                        Optional<Integer> limit, Optional<Condition> condition, Optional<String> category,
                        Optional<Component> lockedText, Optional<Double> multiplier, Optional<Double> chance) {
        /** A multiplier is more than nothing, and not past all reason. */
        private static final Codec<Double> MULTIPLIER = Codec.doubleRange(0, 1000).validate(m -> m > 0 ? DataResult.success(m)
                : DataResult.error(() -> "a multiplier is more than 0: " + m));
        /** A category is a word: lower-case letters, digits and underscores. */
        private static final Codec<String> CATEGORY = Codec.STRING.validate(c -> c.matches("[a-z0-9_]{1,32}") ? DataResult.success(c)
                : DataResult.error(() -> "a category is 1 to 32 of a-z, 0-9 and _: " + c));

        public static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("id").forGetter(Offer::id),
                ItemStack.CODEC.optionalFieldOf("icon").forGetter(Offer::icon),
                Cost.CODEC.listOf().optionalFieldOf("price").forGetter(Offer::asked),
                Reward.CODEC.fieldOf("reward").forGetter(Offer::reward),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("limit").forGetter(Offer::limit),
                Condition.CODEC.optionalFieldOf("condition").forGetter(Offer::condition),
                CATEGORY.optionalFieldOf("category").forGetter(Offer::category),
                ComponentSerialization.CODEC.optionalFieldOf("locked_text").forGetter(Offer::lockedText),
                MULTIPLIER.optionalFieldOf("multiplier").forGetter(Offer::multiplier),
                Codec.doubleRange(0, 1).optionalFieldOf("chance").forGetter(Offer::chance)
        ).apply(i, Offer::new));

        /** An offer with no category or locked text (tests and scenes). */
        public Offer(Optional<String> id, Optional<ItemStack> icon, List<Cost> price, Reward reward, Optional<Integer> limit,
                     Optional<Condition> condition) {
            this(id, icon, price, reward, limit, condition, Optional.empty(), Optional.empty());
        }

        /** An offer at a price. */
        public Offer(Optional<String> id, Optional<ItemStack> icon, List<Cost> price, Reward reward, Optional<Integer> limit,
                     Optional<Condition> condition, Optional<String> category, Optional<Component> lockedText) {
            this(id, icon, Optional.of(price), reward, limit, condition, category, lockedText, Optional.empty(), Optional.empty());
        }

        /**
         * What it costs: as the data asks, or by what the goods are worth (more of some while a disaster is on,
         * {@link DisasterPrices}) times its {@link #multiplier}, rounded up.
         */
        public List<Cost> price() {
            return asked.orElseGet(() -> {
                double worth = 0;
                for (ItemStack stack : goods()) {
                    double value = ItemValues.of(stack);
                    if (value <= 0) return List.of(NO_PRICE);
                    worth += value * DisasterPrices.factor(stack);
                }
                if (worth == 0) return List.of(NO_PRICE);
                double times = multiplier.orElseGet(() -> TradeConfig.rules().values().shelf());
                return List.of(new Costs.Money((long) Math.ceil(worth * times - 1e-6)));
            });
        }

        public Offer withId(String id) {
            return new Offer(Optional.of(id), icon, asked, reward, limit, condition, category, lockedText, multiplier, chance);
        }

        /** Whether the reward pays money into the account. */
        public boolean paysMoney() {
            return paysMoney(reward);
        }

        private static boolean paysMoney(Reward reward) {
            if (reward instanceof TradeRewards.Money) return true;
            if (reward instanceof TradeRewards.Chance maybe) return paysMoney(maybe.reward());
            return reward instanceof Rewards.All all && all.rewards().stream().anyMatch(Offer::paysMoney);
        }

        /**
         * Whether the offer is bought one at a time: its price or goods include a type a {@link Transaction} cannot
         * undo ({@code apoc:function}, another mod's type), so several at once could not be put back if one failed.
         */
        public boolean oneAtATime() {
            return !price().stream().allMatch(Transaction::undoes) || !Transaction.undoes(reward);
        }

        /** Whether {@code player} meets the offer's condition, so may buy it. */
        public boolean unlockedFor(ServerPlayer player) {
            return condition.isEmpty() || condition.get().test(player);
        }

        /** Whether {@code player} sees the offer: they meet its condition, or it says why they do not. */
        public boolean shownTo(ServerPlayer player) {
            return lockedReason().isPresent() || unlockedFor(player);
        }

        /** Why a player who does not meet the condition may not buy it: the locked text, or the trust it takes. */
        public Optional<Component> lockedReason() {
            return lockedText.or(() -> TrustCondition.wanting(condition));
        }

        /**
         * What the screen shows: the icon given, else the first item the reward gives, else the money icon for an offer
         * that pays money, else paper.
         */
        public ItemStack iconStack() {
            return icon.map(ItemStack::copy).or(() -> firstItem(reward)).orElseGet(() -> {
                if (!paysMoney()) return new ItemStack(Items.PAPER);
                // Without a name it would read as the balance, as if the player bought their own money.
                ItemStack scrip = new ItemStack(TradeIcon.BALANCE);
                scrip.set(DataComponents.ITEM_NAME, Component.translatable("apoc_trade.shelf.pays", Mailbox.money(moneyPaid(reward))));
                return scrip;
            });
        }

        /** The money the reward pays, {@code apoc_trade:money} and inside {@code apoc:all}. */
        private static long moneyPaid(Reward reward) {
            if (reward instanceof TradeRewards.Money money) return money.amount();
            long sum = 0;
            if (reward instanceof Rewards.All all) {
                for (Reward r : all.rewards()) {
                    long more = moneyPaid(r);
                    sum = sum + more < sum ? Long.MAX_VALUE : sum + more;
                }
            }
            return sum;
        }

        /** The items the reward gives. */
        public List<ItemStack> goods() {
            List<ItemStack> out = new ArrayList<>();
            goods(reward, out);
            return out;
        }

        private static void goods(Reward reward, List<ItemStack> out) {
            if (reward instanceof Rewards.Give give) out.add(give.item());
            if (reward instanceof Rewards.All all) for (Reward r : all.rewards()) goods(r, out);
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
            ConditionalOps.decodeListWithElementConditions(Offer.CODEC).fieldOf("offers").forGetter(Shelf::offers),
            ResourceLocation.CODEC.optionalFieldOf("style").forGetter(Shelf::style)
    ).apply(i, Shelf::new));

    /** Every shelf in the loaded data packs, as {@link #checked} leaves it. */
    public static final Loader LOADER = new Loader();

    /** The key a player's purchases of offer {@code index} are counted under. */
    public String key(int index) {
        return offers.get(index).id().orElse("#" + index);
    }

    /** Draws a lot in [0, 1) for an offer of a shelf at a restock: the same each time it is asked. */
    @FunctionalInterface
    public interface Lot {
        double draw(ResourceLocation shelf, String key, long period);
    }

    /** By the shelf, the offer and the restock: as random as can be, and the same every time and for everyone. */
    private static final Lot DRAWN = (shelf, key, period) -> RandomSource.create(
            RandomSupport.mixStafford13(RandomSupport.mixStafford13(shelf.toString().hashCode() * 31L + key.hashCode()) ^ period)).nextDouble();
    private static volatile Lot lot = DRAWN;

    /** For GameTests: draw lots with {@code drawn} instead, until called again with null. */
    public static void drawLots(@Nullable Lot drawn) {
        lot = drawn == null ? DRAWN : drawn;
    }

    /**
     * Whether offer {@code index} of this shelf ({@code id}) is stocked in the restock {@code period} ({@link Restock#period}):
     * always, but for one with a {@code chance}, which is stocked if its lot for that restock falls under the chance.
     */
    public boolean stocked(ResourceLocation id, int index, long period) {
        Optional<Double> chance = offers.get(index).chance();
        return chance.isEmpty() || lot.draw(id, key(index), period) < chance.get();
    }

    /** The index of the offer counted under {@code key}, or -1. */
    public int indexOf(String key) {
        for (int i = 0; i < offers.size(); i++) {
            if (key(i).equals(key)) return i;
        }
        return -1;
    }

    /**
     * The shelf as it is sold: each offer keyed (by its place in the file, when it has no {@code id}), offers that pay
     * money without a limit left out with a warning, and so is an offer whose key an earlier one already has (the same
     * {@code id}, or an {@code id} such as {@code "#3"} that is another offer's place); empty, with a warning, if no
     * offer is left.
     */
    public static Optional<Shelf> checked(ResourceLocation id, Shelf shelf) {
        List<Offer> kept = new ArrayList<>(shelf.offers().size());
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < shelf.offers().size(); i++) {
            Offer offer = shelf.offers().get(i);
            Offer keyed = offer.id().isPresent() ? offer : offer.withId("#" + i);
            if (offer.limit().isEmpty() && offer.paysMoney()) {
                LOG.warn("Shelf {}: offer {} pays money but has no limit; it is left out (give it a \"limit\")", id, keyed.id().get());
                continue;
            }
            if (!keys.add(keyed.id().get())) {
                LOG.warn("Shelf {}: offer {} (#{} in the file) has the key of an earlier offer; it is left out (give it an \"id\" of its own)",
                        id, keyed.id().get(), i);
                continue;
            }
            kept.add(keyed);
        }
        if (kept.isEmpty()) {
            LOG.warn("Shelf {} has no offers left; it is left out", id);
            return Optional.empty();
        }
        return Optional.of(new Shelf(shelf.title(), shelf.restockMinutes(), List.copyOf(kept), shelf.style()));
    }

    /** Reads {@code data/<namespace>/apoc_trade/shelf/}, then {@link #checked checks} each shelf. */
    public static final class Loader extends CodecJsonLoader<Shelf> {
        private Map<ResourceLocation, Shelf> shelves = Map.of();
        private final Map<ResourceLocation, Shelf> replaced = new HashMap<>();

        private Loader() {
            super("apoc_trade/shelf", CODEC);
        }

        @Override
        protected void onLoaded(Map<ResourceLocation, Shelf> entries) {
            Map<ResourceLocation, Shelf> ok = new LinkedHashMap<>();
            entries.forEach((id, shelf) -> checked(id, shelf).ifPresent(s -> ok.put(id, s)));
            shelves = Map.copyOf(ok);
        }

        @Override
        public Map<ResourceLocation, Shelf> entries() {
            return shelves;
        }

        @Override
        public Optional<Shelf> get(ResourceLocation id) {
            Shelf r = replaced.get(id);
            return r != null ? Optional.of(r) : Optional.ofNullable(shelves.get(id));
        }

        /** For GameTests: serve {@code shelf} as {@code id}, as a /reload would, until called again with null. */
        public void replace(ResourceLocation id, @Nullable Shelf shelf) {
            if (shelf == null) replaced.remove(id);
            else replaced.put(id, shelf);
        }
    }

    public long restockMillis() {
        return restockMinutes * 60_000L;
    }
}
