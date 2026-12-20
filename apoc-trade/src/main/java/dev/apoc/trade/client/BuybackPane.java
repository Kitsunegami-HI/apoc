package dev.apoc.trade.client;

import dev.apoc.trade.buyback.BuybackView;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What a merchant buys: the list with today's prices, and the player's slots ({@link PlayerGrids}: the inventory's, the
 * rig's and the backpack's), where clicking picks what to sell (Shift: all of a kind, in all three). With a rig or a
 * backpack in a row beside the inventory, the button and what goes with it are beside the list; with them in a column
 * right of it all (a narrow window), under the list.
 */
final class BuybackPane extends ShelfPane {
    /** The width the button and what goes with it take beside the list when the bottom row has no room for them. */
    private static final int SIDE = 128;
    /** The player's slots picked ({@link dev.apoc.trade.point.PlayerSlots}), in order. */
    private final List<Integer> picked = new ArrayList<>();
    private PlayerGrids player;
    private ScrollList<BuybackView.Line> list;
    private UiButton sell;
    /** The last view's. */
    private BuybackView buyback;
    private BuybackView.Sale sale;

    BuybackPane(ShelfScreen screen) {
        super(screen);
    }

    @Override
    void layout(Rect rest) {
        UiSkin skin = UiSkin.get();
        player = new PlayerGrids(screen.getMenu(), rest.width());
        Rect column = rest.right(player.columnWidth());
        Rect area = player.column() ? rest.withoutRight(player.columnWidth() + skin.gap()) : rest;
        Rect bottom = area.bottom(player.height());
        Rect top = area.withoutBottom(player.height() + skin.gap());
        Rect listBox, side;
        if (player.column()) {
            // The trust line, the notice and the button, under each other.
            side = top.bottom(10 + skin.gap() + 10 + skin.gap() + skin.buttonHeight());
            listBox = top.withoutBottom(side.height() + skin.gap());
        } else if (player.carriers()) {
            side = top.right(SIDE);
            listBox = top.withoutRight(SIDE + skin.gap());
        } else {
            side = bottom.withoutLeft(ItemGrid.width(9) + skin.padding());
            listBox = top;
        }
        list = add(new ScrollList<BuybackView.Line>(listBox.inset(3)))
                .columns(List.of(
                        ScrollList.Column.icon(l -> UiIcon.item(l.icon())),
                        ScrollList.Column.text(Component.translatable("apoc_trade.buyback.column.item"), 1, l -> l.icon().getHoverName()),
                        ScrollList.Column.fixed(Component.empty(), 56, UiDraw.Align.RIGHT, this::stateText),
                        ScrollList.Column.fixed(Component.translatable("apoc_trade.buyback.column.price"), 40, UiDraw.Align.RIGHT, this::priceText)))
                .dimmed(l -> buyback.isFull(l.group()));
        for (ItemGrid grid : player.place(bottom.x(), bottom.y(), column.x(), column.y())) {
            add(grid.onClick(this::toggle)
                    .onQuickMove(this::toggleAll)
                    .dimmed(slot -> !buyback.slots().get(slot).bought())
                    .marked(picked::contains)
                    .extraTooltip(this::slotTooltip));
        }

        sell = add(new UiButton(side.bottom(skin.buttonHeight()), Component.empty(), b ->
                PacketDistributor.sendToServer(new TradePayloads.Recycle(screen.getMenu().containerId, List.copyOf(picked), sale.money()))));
        screen.draw((g, mx, my, pt) -> {
            UiDraw.inset(g, listBox);
            player.drawNames(g);
            drawTrust(g, side.top(10), mx, my);
            screen.drawNotice(g, side.withoutBottom(skin.buttonHeight() + skin.gap()).bottom(10));
        });
    }

    private Component stateText(BuybackView.Line line) {
        if (buyback.isFull(line.group())) return Component.translatable("apoc_trade.buyback.full").withColor(UiSkin.get().colour(UiSkin.NEGATIVE));
        return line.urgent() ? Component.translatable("apoc_trade.buyback.urgent").withColor(UiSkin.get().colour(UiSkin.POSITIVE)) : Component.empty();
    }

    private Component priceText(BuybackView.Line line) {
        return line.price() == 0 ? Component.translatable("apoc_trade.buyback.varies") : Component.literal(Values.text(buyback.now(line.price(), line.group())));
    }

    private void toggle(int slot) {
        if (!picked.remove(Integer.valueOf(slot)) && buyback.slots().get(slot).bought()) picked.add(slot);
        price();
    }

    /** Picks every stack of what {@code slot} holds, or puts them all back if it was picked. */
    private void toggleAll(int slot) {
        boolean pick = !picked.contains(slot);
        ItemStack kind = player.stack(slot);
        for (int other = 0; other < buyback.slots().size(); other++) {
            ItemStack stack = player.stack(other);
            // By name too: all guns are one item.
            if (!ItemStack.isSameItem(kind, stack) || !kind.getHoverName().equals(stack.getHoverName()) || picked.contains(other) == pick) continue;
            if (!pick) picked.remove(Integer.valueOf(other));
            else if (buyback.slots().get(other).bought()) picked.add(other);
        }
        price();
    }

    private List<Component> slotTooltip(int slot) {
        BuybackView.Quote q = buyback.slots().get(slot);
        if (player.stack(slot).isEmpty()) return List.of();
        UiSkin skin = UiSkin.get();
        if (!q.bought()) return List.of(Component.translatable("apoc_trade.buyback.not_bought").withColor(skin.tooltipColour(UiSkin.MUTED)));
        if (buyback.isFull(q.group())) return List.of(Component.translatable("apoc_trade.buyback.full").withColor(skin.tooltipColour(UiSkin.NEGATIVE)));
        return List.of(Component.translatable("apoc_trade.buyback.price_each", Values.text(buyback.now(q.price(), q.group()))).withColor(skin.tooltipColour(UiSkin.PRICE)));
    }

    @Override
    void update(ShelfView view) {
        view.buyback().ifPresent(b -> buyback = b);
        list.rows(buyback.lines());
        price();
    }

    /** A picked stack may grow or shrink, which the view does not tell. */
    @Override
    void tick() {
        price();
    }

    private void price() {
        picked.removeIf(slot -> !buyback.slots().get(slot).bought());
        sale = buyback.sale(picked, slot -> player.stack(slot).getCount());
        int taken = 0;
        for (int n : sale.take()) taken += n;
        sell.setMessage(sale.money() > 0 ? Component.translatable("apoc_trade.buyback.sell_for", taken, Mailbox.money(sale.money()))
                : Component.translatable("apoc_trade.buyback.sell"));
        sell.enabledUnless(sale.money() > 0 ? null : Component.translatable(picked.isEmpty() ? "apoc_trade.buyback.pick" : "apoc_trade.buyback.nothing"));
    }
}
