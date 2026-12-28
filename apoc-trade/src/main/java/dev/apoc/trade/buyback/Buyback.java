package dev.apoc.trade.buyback;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.recycler.Recycling;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.value.DisasterPrices;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.levelgen.RandomSupport;

/** Selling to a merchant with a {@link BuybackList}: the prices now, and the sale. */
public final class Buyback {
    /** The action posted as a {@link PlayerActionEvent} before a sale, and the reason the money is paid in for. */
    public static final ResourceLocation ACTION = ApocTrade.id("sell");

    private Buyback() {}

    /** What {@code list} pays {@code player} now; empty if no data pack has it. */
    public static Optional<BuybackView> view(ServerPlayer player, ResourceLocation list) {
        return BuybackList.LOADER.get(list).map(data -> {
            Set<String> urgent = urgent();
            List<BuybackView.Group> groups = new ArrayList<>();
            List<BuybackView.Line> lines = new ArrayList<>();
            List<BuybackList.Entry> entries = new ArrayList<>();
            data.groups().forEach((name, group) -> {
                int n = groups.size();
                groups.add(new BuybackView.Group(Market.get(player.server).fill(list, name, group.full()), group.full()));
                for (int i = 0; i < group.items().size(); i++) {
                    BuybackList.Entry e = group.items().get(i);
                    boolean wanted = urgent.contains(key(list, name, i));
                    ItemStack icon = e.icon().orElseGet(() -> icon(e.ingredient()));
                    double price = e.icon().isPresent() && e.price().isEmpty() ? 0 : e.price(icon) * DisasterPrices.factor(icon);
                    lines.add(new BuybackView.Line(icon, price * urgently(wanted), n, wanted));
                    entries.add(e);
                }
            });
            List<BuybackView.Quote> slots = new ArrayList<>();
            for (int slot = 0; slot < PlayerSlots.COUNT; slot++) slots.add(quote(PlayerSlots.get(player, slot), entries, lines));
            return new BuybackView(TradeConfig.rules().market().lowest(), groups, lines, slots);
        });
    }

    /** The first thing it takes, named as one of several if there are others. */
    private static ItemStack icon(Ingredient ingredient) {
        ItemStack[] all = ingredient.getItems();
        if (all.length == 0) return ItemStack.EMPTY;
        ItemStack icon = all[0].copy();
        if (all.length > 1) icon.set(DataComponents.ITEM_NAME, Component.translatable("apoc_trade.buyback.and_others", icon.getHoverName()));
        return icon;
    }

    private static BuybackView.Quote quote(ItemStack stack, List<BuybackList.Entry> entries, List<BuybackView.Line> lines) {
        if (stack.isEmpty() || RecyclerProfile.holdsItems(stack)) return BuybackView.Quote.NONE;
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i).ingredient().test(stack)) continue;
            double price = entries.get(i).price(stack) * DisasterPrices.factor(stack) * urgently(lines.get(i).urgent()) * Values.left(stack);
            return price > 0 ? new BuybackView.Quote(price, lines.get(i).group()) : BuybackView.Quote.NONE;
        }
        return BuybackView.Quote.NONE;
    }

    /** How many times the price a thing fetches. */
    private static double urgently(boolean urgent) {
        return urgent ? TradeConfig.rules().market().urgentPrice() : 1;
    }

    private static String key(ResourceLocation list, String group, int index) {
        return list + "#" + group + "#" + index;
    }

    /** Today's urgently wanted things: a few of all those on lists that no shelf sells, the same for everyone. */
    private static Set<String> urgent() {
        List<String> all = new ArrayList<>();
        BuybackList.LOADER.entries().forEach((id, list) -> list.groups().forEach((name, group) -> {
            for (int i = 0; i < group.items().size(); i++) if (mayBeUrgent(group.items().get(i))) all.add(key(id, name, i));
        }));
        all.sort(Comparator.naturalOrder());
        Util.shuffle(all, RandomSource.create(RandomSupport.mixStafford13(TradeClock.day())));
        return new HashSet<>(all.subList(0, Math.min(TradeConfig.rules().market().urgent(), all.size())));
    }

    /** Whether no shelf sells it: what a shelf sells is never wanted urgently, or it could be bought to sell dearer. */
    static boolean mayBeUrgent(BuybackList.Entry entry) {
        for (Map.Entry<ResourceLocation, Shelf> shelf : Shelf.LOADER.entries().entrySet()) {
            for (Shelf.Offer offer : shelf.getValue().offers()) {
                if (offer.goods().stream().anyMatch(entry.ingredient())) return false;
            }
        }
        return true;
    }

    /**
     * Sells what the player's slots {@code slots} hold ({@link PlayerSlots}: the inventory's, the rig's, the backpack's) to
     * {@code list}, if that fetches {@code expected} (what the screen showed). What a full group does not take stays where
     * it was.
     */
    public static Recycling.Result sell(ServerPlayer player, ResourceLocation list, List<Integer> slots, long expected) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Recycling.Result(Recycling.Outcome.REFUSED, 0, 0, Optional.ofNullable(check.reason()));
        if (!Recycling.validSlots(slots)) return Recycling.Result.of(Recycling.Outcome.BAD_SLOTS);
        BuybackList data = BuybackList.LOADER.get(list).orElse(null);
        if (data == null) return Recycling.Result.of(Recycling.Outcome.CHANGED);
        BuybackView.Sale sale = view(player, list).orElseThrow().sale(slots, slot -> PlayerSlots.get(player, slot).getCount());
        if (sale.money() != expected) return Recycling.Result.of(Recycling.Outcome.CHANGED);
        if (sale.money() == 0) return Recycling.Result.of(Recycling.Outcome.NOTHING);
        if (!TradeWallet.change(player.server, player.getUUID(), sale.money(), ACTION)) return Recycling.Result.of(Recycling.Outcome.FAILED);
        int taken = 0;
        for (int i = 0; i < slots.size(); i++) {
            PlayerSlots.remove(player, slots.get(i), sale.take()[i]);
            taken += sale.take()[i];
        }
        player.getInventory().setChanged();
        int n = 0;
        for (Map.Entry<String, BuybackList.Group> group : data.groups().entrySet()) {
            if (sale.worth()[n] > 0) Market.get(player.server).add(list, group.getKey(), group.getValue().full(), sale.worth()[n]);
            n++;
        }
        return new Recycling.Result(Recycling.Outcome.SOLD, sale.money(), taken, Optional.empty());
    }
}
