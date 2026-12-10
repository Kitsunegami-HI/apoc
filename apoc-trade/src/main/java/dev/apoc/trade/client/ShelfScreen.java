package dev.apoc.trade.client;

import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.ui.client.NumberInput;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A shelf's screen: tabs by category, the offers on the left (icon, name, price, what is left this restock; greyed with
 * the reason when they cannot be had), the selected offer's details on the right (what it gives, what it costs and what
 * the player has of that, the restock), a quantity and the buy button. The balance counts at the top. At a faction's
 * merchant the last tab is its commissions instead: the list, the selected one's details, and a button that takes it on
 * or hands it in.
 */
public final class ShelfScreen extends TradeScreen<ShelfMenu, ShelfView> {
    // State kept across layouts.
    @Nullable
    private String selectedKey;
    @Nullable
    private String tab;
    private long quantity = 1;
    /** Whether the commissions' tab is up, rather than offers. */
    private boolean commissions;
    @Nullable
    private ResourceLocation selectedCommission;
    private List<String> laidOutCategories = List.of();

    // The current layout's widgets.
    @Nullable
    private ScrollList<ShelfView.OfferView> list;
    @Nullable
    private ScrollList<CommissionView> commissionList;
    private UiButton act;
    private TextBlock details;
    private NumberInput amount;
    private UiButton buy;
    private Rect detailHead = new Rect(0, 0, 0, 0);
    private Rect noticeBox = new Rect(0, 0, 0, 0);

    public ShelfScreen(ShelfMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public UiSkin skin() {
        return UiSkin.of(menu.view().style().orElse(null));
    }

    @Override
    protected long balanceOf(ShelfView view) {
        return view.balance();
    }

    @Override
    protected Component titleOf(ShelfView view) {
        return view.title();
    }

    @Override
    protected Rect panelRect() {
        return Rect.centred(width, height, Math.min(width - 16, 420), Math.min(height - 16, 300));
    }

    private static List<String> categories(ShelfView view) {
        List<String> out = new ArrayList<>();
        for (ShelfView.OfferView o : view.offers()) o.category().filter(c -> !out.contains(c)).ifPresent(out::add);
        return out;
    }

    static Component categoryName(String key) {
        return Component.translatableWithFallback("apoc_trade.category." + key, key);
    }

    @Override
    protected void layout(Rect content) {
        UiSkin skin = UiSkin.get();
        ShelfView view = menu.view();
        laidOutCategories = categories(view);
        if (tab != null && !laidOutCategories.contains(tab)) tab = null;
        boolean merchant = view.trust().isPresent();
        commissions &= merchant;
        Rect rest = content;
        if (merchant || !laidOutCategories.isEmpty()) {
            List<Component> names = new ArrayList<>();
            names.add(Component.translatable("apoc_trade.shelf.all"));
            for (String c : laidOutCategories) names.add(categoryName(c));
            if (merchant) names.add(Component.translatable("apoc_trade.commission.tab"));
            TabBar tabs = addRenderableWidget(new TabBar(content.top(skin.metric(UiSkin.TAB_HEIGHT))));
            tabs.tabs(names).select(commissions ? names.size() - 1 : tab == null ? 0 : laidOutCategories.indexOf(tab) + 1).onSelect(i -> {
                boolean was = commissions;
                commissions = merchant && i == names.size() - 1;
                if (!commissions) tab = i == 0 ? null : laidOutCategories.get(i - 1);
                // The two are laid out differently; not now, while the tab bar takes the click.
                if (commissions != was) minecraft.tell(this::rebuildWidgets);
                else viewChanged(menu.view());
            });
            rest = content.withoutTop(skin.metric(UiSkin.TAB_HEIGHT));
        }
        int leftWidth = Math.max(150, rest.width() * 56 / 100);
        Rect listBox = rest.left(leftWidth);
        Rect listInner = listBox.inset(3);
        Rect trustBox = listInner.bottom(view.trust().isPresent() ? 12 : 0).inset(2, 0);
        Rect detailBox = rest.withoutLeft(leftWidth + skin.gap());
        Rect inner = detailBox.inset(skin.padding() / 2 + 2);
        detailHead = inner.top(26);
        int footerHeight = skin.buttonHeight() * 2 + skin.gap();
        Rect footer = inner.bottom(footerHeight);
        noticeBox = inner.withoutBottom(footerHeight + skin.gap()).bottom(10);
        addDrawn((g, mx, my, pt) -> {
            UiDraw.inset(g, listBox);
            UiDraw.inset(g, detailBox);
            if (!commissions) drawHead(g, mx, my);
            menu.view().trust().ifPresent(trust -> {
                boolean cut = UiDraw.textIn(g, trust, trustBox, UiSkin.get().colour(UiSkin.MUTED));
                if (cut && trustBox.contains(mx, my)) ui.tooltip(trust);
            });
            drawNotice(g, noticeBox);
        });

        list = null;
        commissionList = null;
        if (commissions) {
            layoutCommissions(listInner.withoutBottom(trustBox.height()), inner);
            return;
        }
        list = addRenderableWidget(new ScrollList<ShelfView.OfferView>(listInner.withoutBottom(trustBox.height())))
                .columns(List.of(
                        ScrollList.Column.icon(o -> UiIcon.item(o.icon())),
                        ScrollList.Column.custom(Component.translatable("apoc_trade.shelf.column.item"), 0, 1, new ScrollList.Cell<>() {
                            @Override
                            public boolean render(GuiGraphics g, ShelfView.OfferView o, Rect cell, ScrollList.RowState state) {
                                Rect text = cell.inset(2, 0);
                                boolean cut = UiDraw.textIn(g, o.name(), text, state.textColour());
                                if (o.status() == ShelfView.Status.SOLD_OUT) {
                                    int w = Math.min(text.width(), UiDraw.font().width(o.name()));
                                    g.fill(text.x() - 1, text.centreY(), text.x() + w + 1, text.centreY() + 1, UiSkin.get().colour(UiSkin.STRIKE));
                                }
                                return cut;
                            }

                            @Override
                            public Component text(ShelfView.OfferView o) {
                                return o.name();
                            }
                        }),
                        ScrollList.Column.custom(Component.translatable("apoc_trade.shelf.column.price"), 44, 0,
                                new TextCell(ShelfScreen::priceText, ShelfScreen::priceColour)),
                        ScrollList.Column.custom(Component.translatable("apoc_trade.shelf.column.left"), 32, 0,
                                new TextCell(ShelfScreen::leftText, ShelfScreen::leftColour))))
                .dimmed(ShelfView.OfferView::dimmed)
                .tooltip(this::rowTooltip)
                .emptyText(Component.translatable(view.missing() ? "apoc_trade.shelf.missing_short" : "apoc_trade.shelf.empty"))
                .onSelect(o -> {
                    selectedKey = o.key();
                    quantity = 1;
                    amount.value(1);
                    updateDetails(menu.view());
                })
                .onActivate(o -> { if (o.maxCount() > 0) buy(); });

        details = addRenderableWidget(new TextBlock(inner.withoutTop(detailHead.height() + skin.gap()).withoutBottom(footerHeight + skin.gap() + 12)));
        amount = addRenderableWidget(new NumberInput(footer.top(skin.buttonHeight()), 1, dev.apoc.trade.shelf.ShelfTrade.MAX_COUNT, quantity)).onChange(v -> {
            quantity = v;
            updateDetails(menu.view());
        });
        buy = addRenderableWidget(new UiButton(footer.bottom(skin.buttonHeight()), Component.translatable("apoc_trade.shelf.buy"), b -> buy()));
    }

    private void layoutCommissions(Rect listBox, Rect inner) {
        UiSkin skin = UiSkin.get();
        commissionList = addRenderableWidget(new ScrollList<CommissionView>(listBox))
                .columns(List.of(
                        ScrollList.Column.text(Component.translatable("apoc_trade.commission.column.title"), 1, CommissionView::title),
                        ScrollList.Column.fixed(Component.translatable("apoc_trade.commission.column.state"), 48, UiDraw.Align.RIGHT, ShelfScreen::stateText)))
                .emptyText(Component.translatable("apoc_trade.commission.empty"))
                .onSelect(c -> {
                    selectedCommission = c.id();
                    updateCommission(c);
                });
        act = addRenderableWidget(new UiButton(inner.bottom(skin.buttonHeight()), Component.translatable("apoc_trade.commission.accept"), b -> {
            if (selectedCommission != null) PacketDistributor.sendToServer(new TradePayloads.Commission(menu.containerId, selectedCommission));
        }));
        Rect rest = inner.withoutBottom(skin.buttonHeight() + skin.gap());
        noticeBox = rest.bottom(10);
        details = addRenderableWidget(new TextBlock(rest.withoutBottom(12)));
    }

    /** Where the player stands with it: not taken on, under way, or ready to hand in. */
    private static Component stateText(CommissionView c) {
        if (!c.accepted()) return Component.translatable("apoc_trade.commission.state.new");
        if (c.wanting().isEmpty()) return Component.translatable("apoc_trade.commission.state.ready").withColor(UiSkin.get().colour(UiSkin.POSITIVE));
        return c.goal() > 1 ? Component.literal(c.progress() + " / " + c.goal()) : Component.translatable("apoc_trade.commission.state.active");
    }

    private void refreshCommissions(ShelfView view) {
        commissionList.rows(view.commissions());
        CommissionView chosen = null;
        for (CommissionView c : view.commissions()) if (chosen == null || c.id().equals(selectedCommission)) chosen = c;
        selectedCommission = chosen == null ? null : chosen.id();
        commissionList.select(chosen);
        updateCommission(chosen);
    }

    private void updateCommission(@Nullable CommissionView c) {
        List<TextBlock.Line> lines = new ArrayList<>();
        if (c != null) {
            lines.add(TextBlock.Line.of(c.title(), UiSkin.TITLE));
            c.kind().ifPresent(kind -> lines.add(TextBlock.Line.of(kind, UiSkin.MUTED)));
            c.text().ifPresent(text -> lines.add(TextBlock.Line.of(text, UiSkin.BODY)));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.commission.task"), UiSkin.HEADER));
            lines.add(TextBlock.Line.of(c.task(), UiSkin.BODY));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.commission.pays"), UiSkin.HEADER));
            for (ShelfView.RewardLine r : c.rewards()) lines.add(TextBlock.Line.of(UiIcon.item(r.icon()), r.text()));
        }
        details.lines(lines);
        act.setMessage(Component.translatable(c != null && c.accepted() ? "apoc_trade.commission.hand_in" : "apoc_trade.commission.accept"));
        act.enabledUnless(c == null ? Component.translatable("apoc_trade.commission.empty") : c.accepted() ? c.wanting().orElse(null) : null);
    }

    @Override
    protected void viewChanged(ShelfView view) {
        // A tab was just picked, and the layout for it is on its way.
        if ((commissions ? commissionList : list) == null) return;
        if (!categories(view).equals(laidOutCategories)) {
            rebuildWidgets();
            return;
        }
        if (commissions) {
            refreshCommissions(view);
            return;
        }
        refreshRows(view);
        updateDetails(view);
    }

    private void refreshRows(ShelfView view) {
        List<ShelfView.OfferView> rows = new ArrayList<>();
        for (ShelfView.OfferView o : view.offers()) if (tab == null || o.category().filter(tab::equals).isPresent()) rows.add(o);
        list.rows(rows);
        ShelfView.OfferView chosen = find(rows, selectedKey);
        if (chosen == null && !rows.isEmpty()) chosen = rows.get(0);
        selectedKey = chosen == null ? null : chosen.key();
        list.select(chosen);
    }

    @Nullable
    private static ShelfView.OfferView find(List<ShelfView.OfferView> rows, @Nullable String key) {
        if (key == null) return null;
        for (ShelfView.OfferView o : rows) if (o.key().equals(key)) return o;
        return null;
    }

    @Nullable
    private ShelfView.OfferView selected() {
        return list == null ? null : list.selected();
    }

    private void updateDetails(ShelfView view) {
        ShelfView.OfferView o = selected();
        List<TextBlock.Line> lines = new ArrayList<>();
        if (o == null) {
            details.lines(lines);
            amount.range(1, 1);
            amount.active = false;
            buy.disable(Component.translatable(view.missing() ? "apoc_trade.shelf.missing_short" : "apoc_trade.shelf.empty"));
            return;
        }
        int max = Math.max(1, o.maxCount());
        amount.range(1, max);
        amount.active = o.maxCount() > 1;
        amount.limitReason(Component.translatable("apoc_trade.shelf.max", o.maxCount()));
        long n = quantity;
        o.reason().ifPresent(r -> lines.add(TextBlock.Line.of(r, o.status() == ShelfView.Status.SHORT ? UiSkin.PRICE_SHORT : UiSkin.NEGATIVE)));
        if (o.limit() >= 0) lines.add(TextBlock.Line.of(restockLine(), UiSkin.MUTED));
        if (!lines.isEmpty()) lines.add(TextBlock.Line.gap());
        lines.add(TextBlock.Line.of(Component.translatable(n > 1 ? "apoc_trade.shelf.you_get_each" : "apoc_trade.shelf.you_get"), UiSkin.HEADER));
        for (ShelfView.RewardLine r : o.rewards()) lines.add(TextBlock.Line.of(UiIcon.item(r.icon()), r.text()));
        lines.add(TextBlock.Line.gap());
        if (o.costs().isEmpty()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.shelf.free"), UiSkin.POSITIVE));
        } else {
            lines.add(TextBlock.Line.of(Component.translatable(n > 1 ? "apoc_trade.shelf.costs_each" : "apoc_trade.shelf.costs"), UiSkin.HEADER));
            for (ShelfView.CostLine c : o.costs()) {
                Component have = Component.translatable("apoc_trade.shelf.have", c.kind() == ShelfView.CostKind.OTHER ? Component.translatable(c.payable() ? "apoc_trade.shelf.can_pay" : "apoc_trade.shelf.cannot_pay")
                        : Component.literal(String.valueOf(c.have())));
                boolean enough = c.kind() == ShelfView.CostKind.OTHER ? c.payable() : c.have() >= c.amount() * n;
                lines.add(TextBlock.Line.of(UiIcon.item(c.icon()), Component.empty().append(c.text()).append(" ").append(have),
                        enough ? UiSkin.PRICE : UiSkin.PRICE_SHORT));
            }
            if (n > 1 && o.moneyPrice() > 0) {
                lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.shelf.total", Mailbox.money(o.moneyPrice() * n)), UiSkin.PRICE));
            }
        }
        details.lines(lines);
        buy.setMessage(n > 1 ? Component.translatable("apoc_trade.shelf.buy_n", n) : Component.translatable("apoc_trade.shelf.buy"));
        buy.enabledUnless(o.maxCount() == 0 ? o.reason().orElse(Component.translatable("apoc_trade.shelf.outcome.cant_afford")) : null);
    }

    private void buy() {
        ShelfView.OfferView o = selected();
        if (o == null || o.maxCount() == 0) return;
        int count = (int) Math.min(quantity, o.maxCount());
        PacketDistributor.sendToServer(new TradePayloads.Buy(menu.containerId, menu.view().generation(), o.key(), count));
    }

    /** The selected offer's big slot, name, and what is left of it until the restock. */
    private void drawHead(GuiGraphics g, int mouseX, int mouseY) {
        ShelfView.OfferView o = selected();
        if (o == null) return;
        UiSkin skin = UiSkin.get();
        Rect slot = detailHead.left(26);
        UiDraw.sprite(g, UiSprites.SLOT_LARGE, slot);
        g.renderItem(o.icon(), slot.x() + 5, slot.y() + 5);
        g.renderItemDecorations(UiDraw.font(), o.icon(), slot.x() + 5, slot.y() + 5);
        if (slot.contains(mouseX, mouseY)) ui.itemTooltip(o.icon(), List.of());
        Rect text = detailHead.withoutLeft(26 + skin.gap());
        boolean cut = UiDraw.textIn(g, o.name(), text.top(13), skin.colour(UiSkin.TITLE));
        if (cut && text.top(13).contains(mouseX, mouseY)) ui.tooltip(o.name());
        Component line = limitLine(o);
        boolean lineCut = UiDraw.textIn(g, line, text.withoutTop(13), skin.colour(o.left() == 0 ? UiSkin.LIMIT_OUT : o.left() < 0 ? UiSkin.MUTED : UiSkin.LIMIT));
        if (lineCut && text.withoutTop(13).contains(mouseX, mouseY)) ui.tooltip(line);
    }

    /** "2 of 4 left", or "No limit". */
    private static Component limitLine(ShelfView.OfferView o) {
        if (o.limit() < 0) return Component.translatable("apoc_trade.shelf.no_limit");
        return Component.translatable("apoc_trade.shelf.limit", o.left(), o.limit());
    }

    private Component restockLine() {
        return Component.translatable("apoc_trade.shelf.restock_in", duration(menu.view().restockAt() - menu.serverNow()));
    }

    private int ticks;

    @Override
    public void tick() {
        super.tick();
        // The countdown in the details.
        if (++ticks % 20 == 0 && list != null) updateDetails(menu.view());
    }

    private List<Component> rowTooltip(ShelfView.OfferView o) {
        List<Component> lines = new ArrayList<>();
        UiSkin skin = UiSkin.get();
        Component left = o.left() < 0 ? Component.translatable("apoc_trade.shelf.no_limit")
                : o.left() == 0 ? Component.translatable("apoc_trade.shelf.sold_out_short")
                : Component.translatable("apoc_trade.shelf.limit", o.left(), o.limit());
        lines.add(left.copy().withColor(skin.tooltipColour(o.left() == 0 ? UiSkin.LIMIT_OUT : o.left() < 0 ? UiSkin.MUTED : UiSkin.LIMIT)));
        o.reason().ifPresent(r -> lines.add(r.copy().withColor(skin.tooltipColour(o.status() == ShelfView.Status.SHORT ? UiSkin.PRICE_SHORT : UiSkin.NEGATIVE))));
        if (o.status() == ShelfView.Status.SOLD_OUT) {
            lines.add(Component.translatable("apoc_trade.shelf.restock_in", duration(menu.view().restockAt() - menu.serverNow()))
                    .withColor(skin.tooltipColour(UiSkin.MUTED)));
        }
        return lines;
    }

    static Component priceText(ShelfView.OfferView o) {
        if (o.moneyPrice() > 0) return Component.literal(String.valueOf(o.moneyPrice()));
        if (o.costs().isEmpty()) return Component.translatable("apoc_trade.shelf.free");
        return o.costs().get(0).text();
    }

    private static int priceColour(ShelfView.OfferView o) {
        UiSkin skin = UiSkin.get();
        if (o.dimmed()) return skin.colour(UiSkin.MUTED);
        if (o.costs().isEmpty()) return skin.colour(UiSkin.POSITIVE);
        return skin.colour(o.status() == ShelfView.Status.SHORT ? UiSkin.PRICE_SHORT : UiSkin.PRICE);
    }

    /** What is left this restock, short: a number, "-" for no limit. The row's tooltip says it in words. */
    static Component leftText(ShelfView.OfferView o) {
        return Component.literal(o.left() < 0 ? "-" : String.valueOf(o.left()));
    }

    /** A right-aligned text cell in a colour of its own; cut text shows whole on hover. */
    private record TextCell(java.util.function.Function<ShelfView.OfferView, Component> text,
                            java.util.function.ToIntFunction<ShelfView.OfferView> colour) implements ScrollList.Cell<ShelfView.OfferView> {
        @Override
        public boolean render(GuiGraphics g, ShelfView.OfferView o, Rect cell, ScrollList.RowState state) {
            return UiDraw.textIn(g, text.apply(o), cell.inset(2, 0), colour.applyAsInt(o), UiDraw.Align.RIGHT);
        }

        @Override
        public Component text(ShelfView.OfferView o) {
            return text.apply(o);
        }
    }

    private static int leftColour(ShelfView.OfferView o) {
        UiSkin skin = UiSkin.get();
        return skin.colour(o.left() < 0 ? UiSkin.MUTED : o.left() == 0 ? UiSkin.LIMIT_OUT : UiSkin.LIMIT);
    }
}
