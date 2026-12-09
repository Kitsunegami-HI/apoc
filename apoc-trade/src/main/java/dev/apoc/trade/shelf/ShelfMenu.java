package dev.apoc.trade.shelf;

import dev.apoc.lib.data.Cost;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.point.Icons;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A shelf's screen: its offers (those shown to this player) in the top rows, each with its price, in green where the
 * player can pay and red where not, and what is left of its limit; a click buys one. The bottom row has the shelf's
 * emblem, the time to the next restock between the page buttons (past 45 offers), and the balance.
 */
public final class ShelfMenu extends PointMenu {
    private static final int PER_PAGE = 45;

    private final SimpleContainer icons;
    /** Menu slot to the key of the offer it shows; null for none. */
    private final @Nullable String[] keyAt;
    /** The shelf the screen was last drawn from: a click buys only from that very shelf, at the price it showed. */
    private @Nullable Shelf shown;
    private final int controlsStart;
    private int page;

    private ShelfMenu(int containerId, ServerPlayer viewer, GlobalPos at, TradePoints.Point point, int rows) {
        super(containerId, viewer, rows, at, point);
        this.icons = new SimpleContainer(rows * 9);
        this.keyAt = new String[rows * 9];
        this.controlsStart = (rows - 1) * 9;
        for (int i = 0; i < rows * 9; i++) addTop(icons, i, i, true);
        addPlayerInventory(viewer.getInventory());
        refresh();
    }

    public static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        Optional<Shelf> shelf = Shelf.LOADER.get(point.id());
        int visible = shelf.map(s -> (int) s.offers().stream().filter(o -> o.shownTo(player)).count()).orElse(0);
        int rows = Math.min(6, Math.max(2, (visible + 8) / 9 + 1));
        PointMenu.open(player, title(shelf), id -> new ShelfMenu(id, player, at, point, rows));
    }

    private static Component title(Optional<Shelf> shelf) {
        return shelf.flatMap(Shelf::title).orElse(Component.translatable("apoc_trade.shelf.title"));
    }

    private Optional<Shelf> shelf() {
        return Shelf.LOADER.get(point.id());
    }

    private void refresh() {
        Arrays.fill(keyAt, null);
        for (int i = 0; i < icons.getContainerSize(); i++) icons.setItem(i, ItemStack.EMPTY);
        for (int i = controlsStart; i < icons.getContainerSize(); i++) icons.setItem(i, Icons.filler());
        long balance = Accounts.get(viewer.server).total(viewer.getUUID());
        List<Component> balanceLore = TradeWallet.canSpendHere(viewer) ? List.of()
                : List.of(Icons.line(Component.translatable("apoc_trade.shelf.account_elsewhere"), ChatFormatting.RED));
        icons.setItem(controlsStart + 8, Icons.named(TradeIcon.BALANCE, Component.translatable("apoc_trade.balance", Mailbox.money(balance)), balanceLore));

        Optional<Shelf> found = shelf();
        shown = found.orElse(null);
        icons.setItem(controlsStart, Icons.named(TradeIcon.POINT, title(found), List.of()));
        if (found.isEmpty()) {
            icons.setItem(0, Icons.named(TradeIcon.MISSING, Component.translatable("apoc_trade.shelf.missing", point.id().toString()), List.of()));
            return;
        }
        Shelf shelf = found.get();
        long until = TradeClock.untilNextPeriod(shelf.restockMillis());
        long minutes = (until + 59_999) / 60_000;
        icons.setItem(controlsStart + 4, Icons.named(TradeIcon.RESTOCK, Component.translatable("apoc_trade.shelf.restock_in", minutes / 60, minutes % 60), List.of()));

        List<Integer> visible = new ArrayList<>();
        for (int i = 0; i < shelf.offers().size(); i++) {
            if (shelf.offers().get(i).shownTo(viewer)) visible.add(i);
        }
        int perPage = Math.min(PER_PAGE, controlsStart);
        int pages = Math.max(1, (visible.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        for (int slot = 0; slot < perPage; slot++) {
            int n = page * perPage + slot;
            if (n >= visible.size()) break;
            int index = visible.get(n);
            keyAt[slot] = shelf.key(index);
            icons.setItem(slot, offerIcon(shelf, index));
        }
        if (page > 0) {
            icons.setItem(controlsStart + 3, Icons.named(TradeIcon.PREVIOUS, Component.translatable("apoc_trade.shelf.previous", page, pages), List.of()));
        }
        if (page < pages - 1) {
            icons.setItem(controlsStart + 5, Icons.named(TradeIcon.NEXT, Component.translatable("apoc_trade.shelf.next", page + 2, pages), List.of()));
        }
    }

    private ItemStack offerIcon(Shelf shelf, int index) {
        Shelf.Offer offer = shelf.offers().get(index);
        List<Component> lore = new ArrayList<>();
        if (offer.price().isEmpty()) {
            lore.add(Icons.line(Component.translatable("apoc_trade.shelf.free"), ChatFormatting.GREEN));
        } else {
            lore.add(Icons.line(Component.translatable("apoc_trade.shelf.price"), ChatFormatting.GRAY));
            for (Cost cost : offer.price()) {
                ChatFormatting color = !cost.available() ? ChatFormatting.DARK_GRAY : cost.canPay(viewer) ? ChatFormatting.GREEN : ChatFormatting.RED;
                lore.add(Icons.line(Component.literal("  ").append(cost.describe()), color));
            }
        }
        ShelfTrade.left(viewer, point.id(), shelf, index).ifPresent(left -> lore.add(Icons.line(
                Component.translatable("apoc_trade.shelf.left", left, offer.limit().orElse(0)),
                left > 0 ? ChatFormatting.GRAY : ChatFormatting.RED)));
        lore.add(Icons.line(Component.translatable("apoc_trade.shelf.click"), ChatFormatting.DARK_GRAY));
        return Icons.withLore(offer.iconStack(), lore);
    }

    @Override
    protected void onButton(int slot, boolean shift, ServerPlayer player) {
        if (slot == controlsStart + 3 && page > 0) {
            page--;
        } else if (slot == controlsStart + 5) {
            page++;
        } else if (slot < controlsStart && keyAt[slot] != null) {
            buy(player, keyAt[slot]);
        }
        refresh();
    }

    private void buy(ServerPlayer player, String key) {
        Optional<Shelf> now = shelf();
        int index = now.map(s -> s.indexOf(key)).orElse(-1);
        if (now.isEmpty() || now.get() != shown || index < 0) {
            // The shelf was reloaded since the screen was drawn: the slot may now be another offer at another price.
            player.sendSystemMessage(Component.translatable("apoc_trade.shelf.changed").withStyle(ChatFormatting.RED));
            return;
        }
        ShelfTrade.Result r = ShelfTrade.buy(player, point.id(), now.get(), index);
        if (r.outcome() != ShelfTrade.Outcome.BOUGHT) {
            Component why = r.reason().orElse(Component.translatable("apoc_trade.shelf.outcome." + r.outcome().name().toLowerCase(Locale.ROOT)));
            player.sendSystemMessage(why.copy().withStyle(ChatFormatting.RED));
        }
    }

    /** Nothing moves into a shelf; shift-clicks in the inventory do nothing. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    /** The menu slot showing the offer counted under {@code key}, or -1; for GameTests. */
    public int slotOf(String key) {
        for (int i = 0; i < keyAt.length; i++) {
            if (key.equals(keyAt[i])) return i;
        }
        return -1;
    }
}
