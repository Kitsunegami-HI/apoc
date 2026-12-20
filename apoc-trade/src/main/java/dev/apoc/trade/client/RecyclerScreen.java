package dev.apoc.trade.client;

import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.recycler.RecyclerView;
import dev.apoc.trade.recycler.Recycling;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.ui.client.DropCheck;
import dev.apoc.ui.client.DropTarget;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.ProgressBar;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDrag;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A recycler's screen. The player drags items from their slots (below: the inventory's, and the rig's and the
 * backpack's they wear, {@link PlayerGrids}) into the bin, or clicks them; the bin lists each with its price and what
 * it fetches, today's cap shows how much more the recycler pays today, and one button sells the lot. Items the recycler
 * does not take are greyed where they are with the reason, and refused at the bin. Nothing moves until the sale: the
 * bin holds the player's slot numbers ({@link dev.apoc.trade.point.PlayerSlots}). With a rig or a backpack in a row
 * beside the inventory, the screen is wider and the buttons go beside the bin, over the notice; with them in a column
 * right of it all (a narrow window), today's cap, the buttons and the notice go under the bin, and the total is on the
 * button alone.
 */
public final class RecyclerScreen extends TradeScreen<RecyclerMenu, RecyclerView> {
    /** One picked slot and what the sale would do with it. */
    record Entry(int slot, ItemStack stack, double unit, int take, RecyclerProfile.Refusal refusal) {
        double fetches() {
            return unit * take;
        }
    }

    // State kept across layouts: the player's slots picked, in the order picked.
    private final List<Integer> picked = new ArrayList<>();

    private PlayerGrids player;
    private ScrollList<Entry> bin;
    private ProgressBar capBar;
    private UiButton sell;
    private Rect binBox = new Rect(0, 0, 0, 0);
    private Rect capText = new Rect(0, 0, 0, 0);
    private Rect totalText = new Rect(0, 0, 0, 0);
    private Rect noticeBox = new Rect(0, 0, 0, 0);
    private List<Entry> entries = List.of();

    public RecyclerScreen(RecyclerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected long balanceOf(RecyclerView view) {
        return view.balance();
    }

    @Override
    protected Component titleOf(RecyclerView view) {
        return view.title();
    }

    @Override
    protected Rect panelRect() {
        UiSkin skin = UiSkin.get();
        int w = ItemGrid.width(9) + 150 + 2 * skin.padding();
        // With a rig or a backpack, as wide as the window lets them lie in a row with the inventory.
        PlayerGrids wide = new PlayerGrids(menu, Integer.MAX_VALUE / 2);
        if (wide.carriers()) w = Math.max(w, wide.width() + 2 * skin.padding());
        return Rect.centred(width, height, Math.min(width - 16, Math.max(w, 340)), Math.min(height - 16, 260));
    }

    @Override
    protected void layout(Rect content) {
        UiSkin skin = UiSkin.get();
        int invWidth = ItemGrid.width(9), barHeight = skin.metric(UiSkin.PROGRESS_HEIGHT);
        player = new PlayerGrids(menu, content.width());
        Rect column = content.right(player.columnWidth());
        Rect area = player.column() ? content.withoutRight(player.columnWidth() + skin.gap()) : content;
        Rect bottom = area.bottom(player.height());
        Rect top = area.withoutBottom(player.height() + skin.gap());
        Rect side, buttons;
        if (player.column()) {
            // Under the bin: today's cap and its bar, the buttons side by side, the notice.
            side = top.bottom(12 + barHeight + skin.gap() + skin.buttonHeight() + skin.gap() + 10);
            binBox = top.withoutBottom(side.height() + skin.gap());
            buttons = side.withoutTop(12 + barHeight + skin.gap()).top(skin.buttonHeight());
            totalText = new Rect(side.x(), side.y(), side.width(), 0);
        } else {
            binBox = top.left(invWidth);
            side = top.withoutLeft(invWidth + skin.gap());
            // Two buttons under each other beside the inventory; with the bottom row full, side by side at the side's bottom.
            buttons = player.carriers() ? side.bottom(skin.buttonHeight()) : bottom.withoutLeft(invWidth + skin.gap());
            if (player.carriers()) side = side.withoutBottom(skin.buttonHeight() + skin.gap());
            totalText = side.withoutTop(12 + barHeight + skin.gap()).top(22);
        }
        capText = side.top(10);
        capBar = addRenderableWidget(new ProgressBar(side.withoutTop(12).top(barHeight)));
        noticeBox = side.bottom(10);
        addDrawn((g, mx, my, pt) -> {
            UiDraw.inset(g, binBox);
            player.drawNames(g);
            drawSide(g, mx, my);
            drawNotice(g, noticeBox);
        });

        bin = addRenderableWidget(new ScrollList<Entry>(binBox.inset(3)))
                .columns(List.of(
                        ScrollList.Column.icon(e -> UiIcon.item(e.stack())),
                        ScrollList.Column.text(Component.translatable("apoc_trade.recycler.column.item"), 1, e -> e.stack().getHoverName()),
                        ScrollList.Column.custom(Component.translatable("apoc_trade.recycler.column.fetches"), 44, 0,
                                (g, e, cell, state) -> UiDraw.textIn(g, fetchText(e), cell.inset(2, 0), fetchColour(e), UiDraw.Align.RIGHT))))
                .dimmed(e -> e.refusal() != RecyclerProfile.Refusal.NONE || e.take() == 0)
                .tooltip(this::entryTooltip)
                .emptyText(Component.translatable("apoc_trade.recycler.bin_empty"))
                .onSelect(e -> {
                    picked.remove(Integer.valueOf(e.slot()));
                    update(menu.view());
                });
        addDropTarget(DropTarget.region(() -> binBox, this::checkDrop, (drag, rect) -> pick(drag.slot())));

        Rect row = buttons.top(skin.buttonHeight()), clear = row.moved(0, skin.buttonHeight() + skin.gap());
        if (player.carriers()) {
            int clearWidth = Math.min(70, row.width() / 3);
            clear = row.right(clearWidth);
            row = row.withoutRight(clearWidth + skin.gap());
        }
        sell = addRenderableWidget(new UiButton(row, Component.translatable("apoc_trade.recycler.recycle"), b -> sell()));
        addRenderableWidget(new UiButton(clear, Component.translatable("apoc_trade.recycler.clear"), b -> {
            picked.clear();
            update(menu.view());
        }));

        for (ItemGrid grid : player.place(bottom.x(), bottom.y(), column.x(), column.y())) {
            addRenderableWidget(grid)
                    .draggable(true)
                    .onClick(this::pick)
                    .onQuickMove(this::pick)
                    .dimmed(slot -> picked.contains(slot) || menu.view().slot(slot).refusal() != RecyclerProfile.Refusal.NONE)
                    .extraTooltip(this::slotTooltip);
        }
    }

    @Override
    protected void viewChanged(RecyclerView view) {
        update(view);
    }

    /** Works out the bin again from the latest prices; slots that were emptied leave it. */
    private void update(RecyclerView view) {
        picked.removeIf(slot -> player.stack(slot).isEmpty());
        double[] units = new double[picked.size()];
        int[] counts = new int[picked.size()];
        for (int i = 0; i < picked.size(); i++) {
            units[i] = view.slot(picked.get(i)).unit();
            counts[i] = player.stack(picked.get(i)).getCount();
        }
        int[] take = Recycling.allocate(units, counts, view.capLeft());
        List<Entry> out = new ArrayList<>(picked.size());
        for (int i = 0; i < picked.size(); i++) {
            int slot = picked.get(i);
            out.add(new Entry(slot, player.stack(slot).copy(), units[i], take[i], view.slot(slot).refusal()));
        }
        entries = out;
        bin.rows(out);
        bin.select(null);
        capBar.value(view.cap() <= 0 ? 0 : (double) view.capLeft() / view.cap());
        long total = total();
        if (view.missing()) sell.disable(view.title());
        else if (picked.isEmpty()) sell.disable(Component.translatable("apoc_trade.recycler.nothing_picked"));
        else if (total == 0) sell.disable(Component.translatable(view.capLeft() == 0 ? "apoc_trade.recycler.cap_reached" : "apoc_trade.recycler.nothing"));
        else sell.enable();
        sell.setMessage(total > 0 ? Component.translatable("apoc_trade.recycler.recycle_for", Mailbox.money(total))
                : Component.translatable("apoc_trade.recycler.recycle"));
    }

    private long total() {
        return Recycling.total(entries.stream().mapToDouble(Entry::unit).toArray(), entries.stream().mapToInt(Entry::take).toArray());
    }

    @Override
    public void tick() {
        super.tick();
        // The player's slots may have changed (a stack used up) before a new view arrives.
        boolean stale = false;
        for (Entry e : entries) {
            ItemStack now = player.stack(e.slot());
            if (now.getCount() != e.stack().getCount() || !ItemStack.isSameItemSameComponents(now, e.stack())) stale = true;
        }
        if (stale) update(menu.view());
    }

    private void pick(int slot) {
        if (picked.contains(slot) || player.stack(slot).isEmpty()) return;
        if (menu.view().slot(slot).refusal() != RecyclerProfile.Refusal.NONE) return;
        picked.add(slot);
        update(menu.view());
    }

    private DropCheck checkDrop(UiDrag drag) {
        if (drag.slot() < 0) return DropCheck.IGNORE;
        if (picked.contains(drag.slot())) return DropCheck.deny(Component.translatable("apoc_trade.recycler.already"));
        RecyclerProfile.Refusal refusal = menu.view().slot(drag.slot()).refusal();
        if (refusal != RecyclerProfile.Refusal.NONE) return DropCheck.deny(refusalText(refusal));
        return DropCheck.OK;
    }

    private void sell() {
        if (picked.isEmpty()) return;
        PacketDistributor.sendToServer(new TradePayloads.Recycle(menu.containerId, List.copyOf(picked), total()));
    }

    @Override
    void notice(boolean ok, Component text) {
        super.notice(ok, text);
        if (ok) {
            picked.clear();
            update(menu.view());
        }
    }

    private void drawSide(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        RecyclerView view = menu.view();
        Component cap = Component.translatable("apoc_trade.recycler.cap", view.capLeft(), view.cap());
        boolean cut = UiDraw.textIn(g, cap, capText, skin.colour(view.capLeft() == 0 ? UiSkin.LIMIT_OUT : UiSkin.MUTED));
        if (cut && capText.contains(mouseX, mouseY)) ui.tooltip(cap);
        // Without room for it (a narrow window) the total is on the button alone.
        if (totalText.height() == 0) return;
        long total = total();
        Component sum = Component.translatable("apoc_trade.recycler.total", Mailbox.money(total));
        UiDraw.textIn(g, sum, totalText.top(11), skin.colour(total > 0 ? UiSkin.PRICE : UiSkin.MUTED));
        int partial = 0, all = 0;
        for (Entry e : entries) {
            if (e.unit() <= 0) continue;
            all += e.stack().getCount();
            partial += e.take();
        }
        if (partial < all) {
            Component note = Component.translatable("apoc_trade.recycler.partial", partial);
            boolean noteCut = UiDraw.textIn(g, note, totalText.withoutTop(11), skin.colour(UiSkin.WARNING));
            if (noteCut && totalText.withoutTop(11).contains(mouseX, mouseY)) ui.tooltip(note);
        }
    }

    private List<Component> slotTooltip(int slot) {
        ItemStack stack = player.stack(slot);
        if (stack.isEmpty()) return List.of();
        RecyclerView.SlotQuote q = menu.view().slot(slot);
        UiSkin skin = UiSkin.get();
        if (q.refusal() != RecyclerProfile.Refusal.NONE) return List.of(refusalText(q.refusal()).copy().withColor(skin.tooltipColour(UiSkin.NEGATIVE)));
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("apoc_trade.recycler.price_each", Mailbox.money(q.unit())).withColor(skin.tooltipColour(UiSkin.PRICE)));
        if (stack.getCount() > 1) {
            lines.add(Component.translatable("apoc_trade.recycler.price_stack", stack.getCount(), Mailbox.money(q.unit() * stack.getCount()))
                    .withColor(skin.tooltipColour(UiSkin.PRICE)));
        }
        lines.add(Component.translatable(picked.contains(slot) ? "apoc_trade.recycler.already" : "apoc_trade.recycler.click_add")
                .withColor(skin.tooltipColour(UiSkin.MUTED)));
        return lines;
    }

    private List<Component> entryTooltip(Entry e) {
        UiSkin skin = UiSkin.get();
        List<Component> lines = new ArrayList<>();
        if (e.refusal() != RecyclerProfile.Refusal.NONE) {
            lines.add(refusalText(e.refusal()).copy().withColor(skin.tooltipColour(UiSkin.NEGATIVE)));
        } else {
            lines.add(Component.translatable("apoc_trade.recycler.price_each", Mailbox.money(e.unit())).withColor(skin.tooltipColour(UiSkin.PRICE)));
            if (e.take() < e.stack().getCount()) {
                lines.add(Component.translatable("apoc_trade.recycler.partial_row", e.take(), e.stack().getCount()).withColor(skin.tooltipColour(UiSkin.WARNING)));
            }
        }
        lines.add(Component.translatable("apoc_trade.recycler.click_remove").withColor(skin.tooltipColour(UiSkin.MUTED)));
        return lines;
    }

    private static Component fetchText(Entry e) {
        if (e.refusal() != RecyclerProfile.Refusal.NONE) return Component.literal("-");
        return Component.literal(Values.text(e.fetches()));
    }

    private static int fetchColour(Entry e) {
        UiSkin skin = UiSkin.get();
        if (e.refusal() != RecyclerProfile.Refusal.NONE || e.take() == 0) return skin.colour(UiSkin.MUTED);
        return skin.colour(e.take() < e.stack().getCount() ? UiSkin.WARNING : UiSkin.PRICE);
    }

    static Component refusalText(RecyclerProfile.Refusal refusal) {
        return switch (refusal) {
            case HOLDS_ITEMS -> Component.translatable("apoc_trade.recycler.refusal.holds_items");
            case WORN_OUT -> Component.translatable("apoc_trade.recycler.refusal.worn_out");
            case LISTED -> Component.translatable("apoc_trade.recycler.refusal.listed");
            case NOT_TAKEN, EMPTY, NONE -> Component.translatable("apoc_trade.recycler.refusal.not_taken");
        };
    }
}
