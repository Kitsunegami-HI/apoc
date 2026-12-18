package dev.apoc.trade.shelf;

import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.buyback.Buyback;
import dev.apoc.trade.buyback.BuybackView;
import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.research.ResearchView;
import dev.apoc.trade.research.UnlockTypes;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.service.ServiceView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.trade.wallet.TradeRewards;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a shelf's screen shows one player, worked out on the server and sent whole: each offer the player sees with
 * what it gives, what it costs and what the player has of that, how many are left this restock, how many they could
 * buy now, and if they cannot, why. The screen only draws it; a purchase names an offer and a count, and the server
 * checks everything again.
 *
 * @param style      the apoc-ui skin to draw it in (the shelf's {@code style}); empty for the default
 * @param generation which load of the shelf's data this was drawn from: a purchase from an older one is refused
 * @param restockAt  when the shelf restocks, on the server's clock ({@link TradeClock#millis()}); {@link Restock#NOT_TIMED} for a
 *                   stall's, which restocks when the stall moves
 * @param missing    the trade point names a shelf the data packs do not have
 * @param trust      at a faction's merchant: how far the faction trusts the player, in words
 * @param takesCommissions whether that merchant takes on commissions: its faction has some of its own
 * @param commissions what that merchant has for the player to do
 * @param research   what that merchant's faction researches
 * @param buyback    what that merchant buys
 * @param services   what that merchant could do to the player's things now; empty if it does no such thing at all
 */
public record ShelfView(Component title, Optional<ResourceLocation> style, long balance, boolean accountUsable, long restockAt, int generation, boolean missing,
                        Optional<Component> trust, boolean takesCommissions, List<CommissionView> commissions, List<ResearchView> research,
                        Optional<BuybackView> buyback, Optional<List<ServiceView>> services, List<OfferView> offers) {
    /** The most offers sent; a shelf with more shows the first ones. */
    public static final int MAX_OFFERS = 512;
    static final int MAX_LINES = 16;
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;
    private static final StreamCodec<RegistryFriendlyByteBuf, ItemStack> STACK = ItemStack.OPTIONAL_STREAM_CODEC;

    /** Whether an offer can be bought now, and if not, what stands in the way. */
    public enum Status {
        OK,
        /** The player cannot pay the price (once). */
        SHORT,
        /** Bought up to its limit until the shelf restocks. */
        SOLD_OUT,
        /** Its condition fails; the reason is its locked text. */
        LOCKED,
        /** A cost cannot be paid here (the account is not usable where the player stands). */
        UNAVAILABLE
    }

    public enum CostKind { MONEY, ITEMS, LEVELS, OTHER }

    /**
     * One part of the price, per item bought.
     *
     * @param have what the player has of it now (the balance usable here, matching items, levels; for other costs 1 if
     *             payable, else 0)
     */
    public record CostLine(CostKind kind, ItemStack icon, Component text, long amount, long have) {
        public static final StreamCodec<RegistryFriendlyByteBuf, CostLine> STREAM_CODEC = StreamCodec.of(
                (buf, c) -> {
                    buf.writeEnum(c.kind);
                    STACK.encode(buf, c.icon);
                    TEXT.encode(buf, c.text);
                    buf.writeVarLong(c.amount);
                    buf.writeVarLong(c.have);
                },
                buf -> new CostLine(buf.readEnum(CostKind.class), STACK.decode(buf), TEXT.decode(buf), buf.readVarLong(), buf.readVarLong()));

        public boolean payable() {
            return have >= amount;
        }
    }

    /** One thing the offer gives, per item bought. */
    public record RewardLine(ItemStack icon, Component text) {
        public static final StreamCodec<RegistryFriendlyByteBuf, RewardLine> STREAM_CODEC = StreamCodec.composite(
                STACK, RewardLine::icon, TEXT, RewardLine::text, RewardLine::new);
    }

    /** What something costs a player, whether they can pay it here and now ({@code OK}), and if not, why. */
    public record Price(List<CostLine> lines, Status status, Optional<Component> reason) {}

    /**
     * @param left     how many more the player may buy before the restock, -1 for no limit
     * @param maxCount how many the player could buy at once now (0 when the status is not OK)
     */
    public record OfferView(String key, ItemStack icon, Component name, Optional<String> category, List<RewardLine> rewards,
                            List<CostLine> costs, int left, int limit, int maxCount, Status status, Optional<Component> reason) {
        /** The money part of the price, per item. */
        public long moneyPrice() {
            long sum = 0;
            for (CostLine c : costs) if (c.kind() == CostKind.MONEY) sum += c.amount();
            return sum;
        }

        /** Shown grey: cannot be bought for a reason more money would not fix. */
        public boolean dimmed() {
            return status == Status.SOLD_OUT || status == Status.LOCKED || status == Status.UNAVAILABLE;
        }
    }

    // --- building it

    public static ShelfView build(ServerPlayer player, ResourceLocation shelfId, @Nullable Shelf shelf, int generation) {
        return build(player, shelfId, shelf, generation, Seller.NONE);
    }

    /**
     * @param faction whose merchant the shelf is
     * @param buyback the list that merchant buys by
     * @param services what that merchant does for money
     */
    public static ShelfView build(ServerPlayer player, ResourceLocation shelfId, @Nullable Shelf shelf, int generation,
                                  Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services) {
        return build(player, shelfId, shelf, generation, Seller.of(faction, buyback, services));
    }

    /** What {@code player} sees of {@code shelf} as {@code seller} sells from it. */
    public static ShelfView build(ServerPlayer player, ResourceLocation shelfId, @Nullable Shelf shelf, int generation, Seller seller) {
        long balance = Accounts.get(player.server).total(player.getUUID());
        boolean usable = TradeWallet.canSpendHere(player);
        if (shelf == null) {
            return new ShelfView(Component.translatable("apoc_trade.shelf.missing", shelfId.toString()), Optional.empty(), balance, usable, 0,
                    generation, true, Optional.empty(), false, List.of(), List.of(), Optional.empty(), Optional.empty(), List.of());
        }
        List<OfferView> offers = new ArrayList<>();
        long period = seller.restock().period(shelf);
        for (int i = 0; i < shelf.offers().size() && offers.size() < MAX_OFFERS; i++) {
            Shelf.Offer offer = shelf.offers().get(i);
            if (!offer.shownTo(player) || !shelf.stocked(shelfId, i, period)) continue;
            offers.add(offer(player, shelfId, shelf, i, seller.restock()));
        }
        Optional<ResourceLocation> faction = seller.faction();
        Optional<ResourceLocation> desk = faction.filter(Commissions::hasOwn);
        return new ShelfView(seller.title().or(shelf::title).orElse(Component.translatable("apoc_trade.shelf.title")), shelf.style(), balance, usable,
                seller.restock().restockAt(shelf), generation, false, faction.flatMap(f -> Trust.line(player, f)), desk.isPresent(),
                desk.map(f -> CommissionView.build(player, f)).orElse(List.of()), faction.map(f -> ResearchView.build(player, f)).orElse(List.of()),
                seller.buyback().flatMap(b -> Buyback.view(player, b)),
                seller.services().isEmpty() ? Optional.empty() : Optional.of(ServiceView.build(player, seller.services())), offers);
    }

    private static OfferView offer(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index, Restock restock) {
        Shelf.Offer offer = shelf.offers().get(index);
        ItemStack icon = offer.iconStack();
        List<RewardLine> rewards = new ArrayList<>();
        rewardLines(offer.reward(), rewards);
        Price price = price(player, offer.price());
        List<CostLine> costs = price.lines();
        int limit = offer.limit().orElse(-1);
        int left = ShelfTrade.left(player, shelfId, shelf, index, restock).orElse(-1);

        Status status = price.status();
        Optional<Component> reason = price.reason();
        if (!offer.unlockedFor(player)) {
            status = Status.LOCKED;
            reason = offer.lockedReason();
        } else if (left == 0) {
            status = Status.SOLD_OUT;
            reason = Optional.of(Component.translatable("apoc_trade.shelf.sold_out"));
        }
        int max = status != Status.OK ? 0 : offer.oneAtATime() ? Math.min(1, maxCount(costs, left)) : maxCount(costs, left);
        return new OfferView(shelf.key(index), icon, GunMods.name(icon), offer.category(), cap(rewards), cap(costs), left, limit, max,
                status, reason);
    }

    /** What {@code price} is for {@code player} here and now. */
    public static Price price(ServerPlayer player, List<Cost> price) {
        boolean usable = TradeWallet.canSpendHere(player);
        long spendable = usable ? Accounts.get(player.server).total(player.getUUID()) : 0;
        List<CostLine> lines = new ArrayList<>();
        boolean available = true;
        for (Cost cost : price) {
            available &= cost.available();
            costLines(cost, player, spendable, lines);
        }
        if (!available) return new Price(lines, Status.UNAVAILABLE, Optional.of(Component.translatable("apoc_trade.shelf.unavailable")));
        if (!usable && lines.stream().anyMatch(c -> c.kind() == CostKind.MONEY)) {
            return new Price(lines, Status.UNAVAILABLE, Optional.of(Component.translatable("apoc_trade.shelf.account_elsewhere")));
        }
        if (!price.stream().allMatch(c -> c.canPay(player))) return new Price(lines, Status.SHORT, Optional.of(shortReason(lines)));
        return new Price(lines, Status.OK, Optional.empty());
    }

    private static <T> List<T> cap(List<T> lines) {
        return lines.size() > MAX_LINES ? List.copyOf(lines.subList(0, MAX_LINES)) : List.copyOf(lines);
    }

    /** What the player lacks first: money they are short of, or items, or levels. */
    private static Component shortReason(List<CostLine> costs) {
        for (CostLine c : costs) {
            if (c.payable()) continue;
            return switch (c.kind()) {
                case MONEY -> Component.translatable("apoc_trade.shelf.short.money", Mailbox.money(c.amount() - c.have()));
                case ITEMS -> Component.translatable("apoc_trade.shelf.short.items", c.amount() - c.have(), c.icon().getHoverName());
                case LEVELS -> Component.translatable("apoc_trade.shelf.short.levels", c.amount() - c.have());
                case OTHER -> Component.translatable("apoc_trade.shelf.short.other", c.text());
            };
        }
        return Component.translatable("apoc_trade.shelf.outcome.cant_afford");
    }

    /**
     * How many could be bought at once: as many as are left, and as the money, items and levels the player has cover
     * (each part on its own; a price of another kind allows one at a time), at most {@link ShelfTrade#MAX_COUNT}. A
     * guide for the screen: the purchase itself is checked in full.
     */
    static int maxCount(List<CostLine> costs, int left) {
        long max = left < 0 ? ShelfTrade.MAX_COUNT : Math.min(left, ShelfTrade.MAX_COUNT);
        long money = 0;
        long have = 0;
        for (CostLine c : costs) {
            if (c.kind() == CostKind.MONEY) {
                money += c.amount();
                have = c.have();
            } else if (c.kind() == CostKind.OTHER) {
                max = Math.min(max, c.payable() ? 1 : 0);
            } else if (c.amount() > 0) {
                max = Math.min(max, c.have() / c.amount());
            }
        }
        if (money > 0) max = Math.min(max, have / money);
        return (int) Math.max(0, max);
    }

    private static void costLines(Cost cost, ServerPlayer player, long spendable, List<CostLine> out) {
        if (cost instanceof Costs.Fallback fallback) {
            costLines(fallback.chosen(), player, spendable, out);
        } else if (cost instanceof Costs.AllOf all) {
            for (Cost c : all.costs()) costLines(c, player, spendable, out);
        } else if (cost instanceof Costs.Money money) {
            out.add(new CostLine(CostKind.MONEY, new ItemStack(TradeIcon.BALANCE), Mailbox.money(money.amount()), money.amount(), spendable));
        } else if (cost instanceof Costs.Items items) {
            ItemStack[] options = items.ingredient().getItems();
            ItemStack icon = options.length == 0 ? new ItemStack(Items.BARRIER) : options[0].copyWithCount(1);
            out.add(new CostLine(CostKind.ITEMS, icon, cost.describe(), items.count(), count(player, items)));
        } else if (cost instanceof UnlockTypes.NotesCost notes) {
            out.add(new CostLine(CostKind.ITEMS, new ItemStack(UnlockTypes.RESEARCH_NOTES.get()), cost.describe(), notes.count(), Unlocks.notes(player)));
        } else if (cost instanceof Costs.ExperienceLevels levels) {
            out.add(new CostLine(CostKind.LEVELS, new ItemStack(Items.EXPERIENCE_BOTTLE), cost.describe(), levels.levels(), player.experienceLevel));
        } else {
            out.add(new CostLine(CostKind.OTHER, new ItemStack(Items.PAPER), cost.describe(), 1, cost.available() && cost.canPay(player) ? 1 : 0));
        }
    }

    /** Items matching the price, where {@link Costs.Items} takes them from: the main inventory and the off hand. */
    private static long count(ServerPlayer player, Costs.Items items) {
        long have = 0;
        Inventory inv = player.getInventory();
        for (NonNullList<ItemStack> list : List.of(inv.items, inv.offhand)) {
            for (ItemStack s : list) if (items.ingredient().test(s)) have += s.getCount();
        }
        return have;
    }

    /** Adds what {@code reward} gives to {@code out}. */
    public static void rewardLines(Reward reward, List<RewardLine> out) {
        if (reward instanceof Rewards.All all) {
            for (Reward r : all.rewards()) rewardLines(r, out);
        } else if (reward instanceof TradeRewards.Chance maybe) {
            List<RewardLine> lines = new ArrayList<>();
            rewardLines(maybe.reward(), lines);
            for (RewardLine line : lines) {
                out.add(new RewardLine(line.icon(), Component.translatable("apoc_trade.shelf.gives.chance", Values.text(maybe.chance() * 100), line.text())));
            }
        } else if (reward instanceof Rewards.Give give) {
            ItemStack stack = give.item();
            out.add(new RewardLine(stack.copy(), Component.translatable("apoc_trade.shelf.gives.item", stack.getCount(), GunMods.name(stack))));
        } else if (reward instanceof TradeRewards.Money money) {
            out.add(new RewardLine(new ItemStack(TradeIcon.BALANCE), Mailbox.money(money.amount())));
        } else if (reward instanceof Rewards.Experience xp) {
            out.add(new RewardLine(new ItemStack(Items.EXPERIENCE_BOTTLE), Component.translatable("apoc_trade.shelf.gives.experience", xp.points())));
        } else if (reward instanceof UnlockTypes.Notes notes) {
            out.add(new RewardLine(new ItemStack(UnlockTypes.RESEARCH_NOTES.get()),
                    Component.translatable("apoc_trade.shelf.gives.item", notes.count(), UnlockTypes.RESEARCH_NOTES.get().getDescription())));
        } else if (reward instanceof UnlockTypes.Give unlock) {
            out.add(new RewardLine(new ItemStack(UnlockTypes.BLUEPRINT_FRAGMENT.get()), unlock.describe()));
        } else {
            out.add(new RewardLine(new ItemStack(Items.PAPER), Component.translatable("apoc_trade.shelf.gives.other")));
        }
    }

    // --- on the wire

    private static void writeOffer(RegistryFriendlyByteBuf buf, OfferView o) {
        buf.writeUtf(o.key(), 256);
        STACK.encode(buf, o.icon());
        TEXT.encode(buf, o.name());
        buf.writeOptional(o.category(), (b, c) -> b.writeUtf(c, 32));
        buf.writeVarInt(o.rewards().size());
        for (RewardLine r : o.rewards()) RewardLine.STREAM_CODEC.encode(buf, r);
        buf.writeVarInt(o.costs().size());
        for (CostLine c : o.costs()) CostLine.STREAM_CODEC.encode(buf, c);
        buf.writeVarInt(o.left() + 1);
        buf.writeVarInt(o.limit() + 1);
        buf.writeVarInt(o.maxCount());
        buf.writeEnum(o.status());
        buf.writeBoolean(o.reason().isPresent());
        o.reason().ifPresent(r -> TEXT.encode(buf, r));
    }

    private static OfferView readOffer(RegistryFriendlyByteBuf buf) {
        String key = buf.readUtf(256);
        ItemStack icon = STACK.decode(buf);
        Component name = TEXT.decode(buf);
        Optional<String> category = buf.readOptional(b -> b.readUtf(32));
        int rewardCount = lines(buf);
        List<RewardLine> rewards = new ArrayList<>(rewardCount);
        for (int i = 0; i < rewardCount; i++) rewards.add(RewardLine.STREAM_CODEC.decode(buf));
        int costCount = lines(buf);
        List<CostLine> costs = new ArrayList<>(costCount);
        for (int i = 0; i < costCount; i++) costs.add(CostLine.STREAM_CODEC.decode(buf));
        int left = buf.readVarInt() - 1;
        int limit = buf.readVarInt() - 1;
        int max = buf.readVarInt();
        Status status = buf.readEnum(Status.class);
        Optional<Component> reason = buf.readBoolean() ? Optional.of(TEXT.decode(buf)) : Optional.empty();
        return new OfferView(key, icon, name, category, rewards, costs, left, limit, max, status, reason);
    }

    private static int lines(RegistryFriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_LINES) throw new IllegalArgumentException("too many lines: " + n);
        return n;
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<List<ServiceView>>> SERVICES =
            ByteBufCodecs.optional(ServiceView.STREAM_CODEC.apply(ByteBufCodecs.list()));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShelfView> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                TEXT.encode(buf, v.title());
                buf.writeOptional(v.style(), (b, id) -> b.writeResourceLocation(id));
                buf.writeVarLong(v.balance());
                buf.writeBoolean(v.accountUsable());
                buf.writeLong(v.restockAt());
                buf.writeVarInt(v.generation());
                buf.writeBoolean(v.missing());
                buf.writeBoolean(v.trust().isPresent());
                v.trust().ifPresent(t -> TEXT.encode(buf, t));
                buf.writeBoolean(v.takesCommissions());
                buf.writeVarInt(v.commissions().size());
                for (CommissionView c : v.commissions()) CommissionView.STREAM_CODEC.encode(buf, c);
                buf.writeVarInt(v.research().size());
                for (ResearchView r : v.research()) ResearchView.STREAM_CODEC.encode(buf, r);
                buf.writeBoolean(v.buyback().isPresent());
                v.buyback().ifPresent(b -> BuybackView.STREAM_CODEC.encode(buf, b));
                SERVICES.encode(buf, v.services());
                buf.writeVarInt(v.offers().size());
                for (OfferView o : v.offers()) writeOffer(buf, o);
            },
            buf -> {
                Component title = TEXT.decode(buf);
                Optional<ResourceLocation> style = buf.readOptional(b -> b.readResourceLocation());
                long balance = buf.readVarLong();
                boolean usable = buf.readBoolean();
                long restockAt = buf.readLong();
                int generation = buf.readVarInt();
                boolean missing = buf.readBoolean();
                Optional<Component> trust = buf.readBoolean() ? Optional.of(TEXT.decode(buf)) : Optional.empty();
                boolean takesCommissions = buf.readBoolean();
                List<CommissionView> commissions = new ArrayList<>();
                for (int left = buf.readVarInt(); left > 0; left--) commissions.add(CommissionView.STREAM_CODEC.decode(buf));
                List<ResearchView> research = new ArrayList<>();
                for (int left = buf.readVarInt(); left > 0; left--) research.add(ResearchView.STREAM_CODEC.decode(buf));
                Optional<BuybackView> buyback = buf.readBoolean() ? Optional.of(BuybackView.STREAM_CODEC.decode(buf)) : Optional.empty();
                Optional<List<ServiceView>> services = SERVICES.decode(buf);
                int n = buf.readVarInt();
                if (n < 0 || n > MAX_OFFERS) throw new IllegalArgumentException("too many offers: " + n);
                List<OfferView> offers = new ArrayList<>(n);
                for (int i = 0; i < n; i++) offers.add(readOffer(buf));
                return new ShelfView(title, style, balance, usable, restockAt, generation, missing, trust, takesCommissions, commissions, research, buyback,
                        services, offers);
            });
}
