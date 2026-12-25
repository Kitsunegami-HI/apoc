package dev.apoc.trade.shelf;

import dev.apoc.lib.data.Milestones;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.buyback.Buyback;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeMenus;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.Recycling;
import dev.apoc.trade.research.Unlock;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.value.DisasterPrices;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/**
 * A shelf's menu. A purchase names the offer by its key and a count, with the generation of the data the screen was
 * drawn from ({@link TradePayloads.Buy}); after a {@code /reload} that changed the shelf, an old screen's purchase is
 * refused and the screen redrawn, so nobody pays a price they did not see.
 */
public final class ShelfMenu extends PointMenu<ShelfView> {
    /** Server: the shelf's id; null on the client. */
    @Nullable
    private final ResourceLocation shelf;
    /** Server: who sells from it: the faction whose merchant opened it, what it buys and does, when the shelf restocks. */
    private final Seller seller;
    private final Optional<ResourceLocation> faction;
    private final Optional<ResourceLocation> buyback;
    private final List<MerchantService> services;
    /** Server: the shelf data the last view was drawn from, and how many times that has changed. */
    @Nullable
    private Shelf shown;
    private int generation;
    /** The disaster prices ({@link DisasterPrices#epoch}) the shelf shown was priced at. */
    private int pricedAt = Integer.MIN_VALUE;

    private ShelfMenu(int containerId, ServerPlayer viewer, ResourceLocation shelf, Seller seller, Predicate<ServerPlayer> valid) {
        super(TradeMenus.SHELF.get(), containerId, viewer, valid, ShelfView.STREAM_CODEC);
        this.shelf = shelf;
        this.seller = seller;
        this.faction = seller.faction();
        this.buyback = seller.buyback();
        this.services = seller.services();
    }

    /** On the client. */
    public ShelfMenu(int containerId, Inventory inventory, ShelfView view, long serverTime) {
        super(TradeMenus.SHELF.get(), containerId, inventory, ShelfView.STREAM_CODEC, view, serverTime);
        this.shelf = null;
        this.seller = Seller.NONE;
        this.faction = Optional.empty();
        this.buyback = Optional.empty();
        this.services = List.of();
    }

    public static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        open(player, point.id(), Seller.NONE, near(at, point));
    }

    /**
     * Opens {@code shelf} for {@code player}, until {@code valid} says no; trading there earns {@code faction}'s trust,
     * players can sell what is on the list {@code buyback}, and have {@code services} done.
     */
    public static void open(ServerPlayer player, ResourceLocation shelf, Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback,
                            List<MerchantService> services, Predicate<ServerPlayer> valid) {
        open(player, shelf, Seller.of(faction, buyback, services), valid);
    }

    /** Opens {@code shelf} for {@code player} as {@code seller} sells from it, until {@code valid} says no. */
    public static void open(ServerPlayer player, ResourceLocation shelf, Seller seller, Predicate<ServerPlayer> valid) {
        Component title = seller.title().or(() -> Shelf.LOADER.get(shelf).flatMap(Shelf::title)).orElse(Component.translatable("apoc_trade.shelf.title"));
        PointMenu.open(player, title, id -> new ShelfMenu(id, player, shelf, seller, valid));
    }

    @Override
    protected ShelfView build() {
        Shelf current = Shelf.LOADER.get(shelf).orElse(null);
        int epoch = DisasterPrices.epoch();
        if (current != shown || epoch != pricedAt) {
            shown = current;
            pricedAt = epoch;
            generation++;
        }
        return ShelfView.build(viewer, shelf, current, generation, seller);
    }

    /**
     * Buys {@code count} of the offer under {@code key}, if the screen was drawn from the shelf as it is now (and at the
     * prices a disaster makes now), and tells the player how it went.
     */
    public ShelfTrade.Result buy(int drawnFrom, String key, int count) {
        markDirty();
        Shelf current = Shelf.LOADER.get(shelf).orElse(null);
        if (current == null || current != shown || drawnFrom != generation || DisasterPrices.epoch() != pricedAt) {
            TradePayloads.notice(viewer, this, false, Component.translatable("apoc_trade.shelf.changed"));
            return new ShelfTrade.Result(ShelfTrade.Outcome.NO_SUCH_OFFER, 0, Optional.empty());
        }
        int index = current.indexOf(key);
        long balance = Accounts.get(viewer.server).net(viewer.getUUID());
        ShelfTrade.Result r = ShelfTrade.buy(viewer, shelf, current, index, count, seller.restock());
        Component text = switch (r.outcome()) {
            case BOUGHT -> Component.translatable("apoc_trade.shelf.bought", r.count(), GunMods.name(current.offers().get(index).iconStack()));
            case REFUSED -> r.reason().orElse(Component.translatable("apoc_trade.refused"));
            case LOCKED -> r.reason().orElse(Component.translatable("apoc_trade.shelf.outcome.hidden"));
            case HIDDEN -> Component.translatable("apoc_trade.shelf.outcome.hidden");
            case SOLD_OUT -> Component.translatable("apoc_trade.shelf.outcome.sold_out");
            case UNAVAILABLE -> Component.translatable("apoc_trade.shelf.outcome.unavailable");
            case CANT_AFFORD -> Component.translatable("apoc_trade.shelf.outcome.cant_afford");
            case FAILED -> Component.translatable("apoc_trade.shelf.outcome.failed");
            case NO_SUCH_OFFER -> Component.translatable("apoc_trade.shelf.outcome.no_such_offer");
            case ONE_AT_A_TIME -> Component.translatable("apoc_trade.shelf.outcome.one_at_a_time");
        };
        boolean bought = r.outcome() == ShelfTrade.Outcome.BOUGHT;
        TradePayloads.notice(viewer, this, bought, bought ? traded(balance, text) : text);
        return r;
    }

    /**
     * Counts the money that changed hands since the balance was {@code balance} towards trust (only what the player paid,
     * for a faction whose trust comes of spending alone); {@code text}, and if that rose.
     */
    private Component traded(long balance, Component text) {
        Milestones.grant(viewer, TradeMilestones.TRADE);
        if (faction.isEmpty()) return text;
        int before = Trust.level(viewer, faction.get());
        long moved = Accounts.get(viewer.server).net(viewer.getUUID()) - balance;
        Trust.get(viewer.server).add(viewer.getUUID(), faction.get(), Faction.earnedBy(faction.get(), moved));
        return Trust.risen(viewer, faction.get(), before, text);
    }

    /** Sells the player's slots {@code slots} to the merchant if that fetches {@code expected}, and tells the player how it went. */
    public Recycling.Result sell(List<Integer> slots, long expected) {
        markDirty();
        if (buyback.isEmpty()) return Recycling.Result.of(Recycling.Outcome.NOTHING);
        long balance = Accounts.get(viewer.server).net(viewer.getUUID());
        Recycling.Result r = Buyback.sell(viewer, buyback.get(), slots, expected);
        Component text = switch (r.outcome()) {
            case SOLD -> traded(balance, Component.translatable("apoc_trade.recycler.sold", r.taken(), Mailbox.money(r.paid())));
            case REFUSED -> r.reason().orElse(Component.translatable("apoc_trade.refused"));
            case NOTHING, CAP_REACHED -> Component.translatable("apoc_trade.buyback.nothing");
            case FAILED -> Component.translatable("apoc_trade.recycler.failed");
            case BAD_SLOTS, CHANGED -> Component.translatable("apoc_trade.recycler.changed");
        };
        TradePayloads.notice(viewer, this, r.outcome() == Recycling.Outcome.SOLD, text);
        return r;
    }

    /** Takes on the commission {@code id}, hands in what there is for it or gives it up, and tells the player how it went; not at a merchant who takes none. */
    public void commission(ResourceLocation id, boolean giveUp) {
        if (faction.isEmpty() || !Commissions.hasOwn(faction.get())) return;
        markDirty();
        Commissions.Result r = giveUp ? Commissions.giveUp(viewer, id) : Commissions.act(viewer, faction.get(), id);
        TradePayloads.notice(viewer, this, r.success(), r.text());
    }

    /** Has the merchant's faction begin to research the unlock {@code id}, and tells the player how it went. */
    public void research(ResourceLocation id) {
        if (faction.isEmpty()) return;
        markDirty();
        long balance = Accounts.get(viewer.server).net(viewer.getUUID());
        Optional<Component> refused = Unlocks.research(viewer, faction.get(), id);
        TradePayloads.notice(viewer, this, refused.isEmpty(),
                refused.orElseGet(() -> traded(balance, Component.translatable("apoc_trade.research.begun", Unlock.title(id)))));
    }

    /**
     * Has the service {@code id} done to what a row named ({@code slot}: what inventory slot {@code slot} holds, or whom) if
     * it costs {@code expected}, and tells the player how it went.
     */
    public void serve(String id, int slot, long expected) {
        MerchantService service = services.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
        if (service == null) return;
        markDirty();
        long balance = Accounts.get(viewer.server).net(viewer.getUUID());
        Optional<Component> refused = service.serve(viewer, seller, slot, expected);
        TradePayloads.notice(viewer, this, refused.isEmpty(), refused.orElseGet(() -> traded(balance,
                Component.translatable("apoc_trade.service.done", MerchantService.title(id), service.doneTo(viewer, slot)))));
    }

    /** Server: which load of the shelf data the current view shows. */
    public int generation() {
        return generation;
    }
}
