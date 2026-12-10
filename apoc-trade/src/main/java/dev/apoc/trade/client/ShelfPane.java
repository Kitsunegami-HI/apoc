package dev.apoc.trade.client;

import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/**
 * What one tab of a {@link ShelfScreen} shows, below the tabs. It is laid out anew each time it comes up or the window
 * changes, and keeps its own state (what is picked) meanwhile.
 */
abstract class ShelfPane {
    protected final ShelfScreen screen;

    protected ShelfPane(ShelfScreen screen) {
        this.screen = screen;
    }

    /** Puts its widgets in {@code rest}. */
    abstract void layout(Rect rest);

    /** The view is new, or the layout is. */
    abstract void update(ShelfView view);

    void tick() {}

    protected ShelfView view() {
        return screen.getMenu().view();
    }

    protected <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return screen.add(widget);
    }

    /** A list on the left and details on the right: the space inside each. */
    protected record Halves(Rect list, Rect details) {}

    /** Draws the two halves' boxes, and how far the merchant's faction trusts the player below the list. */
    protected Halves halves(Rect rest) {
        UiSkin skin = UiSkin.get();
        int leftWidth = Math.max(150, rest.width() * 56 / 100);
        Rect listBox = rest.left(leftWidth);
        Rect listInner = listBox.inset(3);
        Rect trustBox = listInner.bottom(view().trust().isPresent() ? 12 : 0).inset(2, 0);
        Rect detailBox = rest.withoutLeft(leftWidth + skin.gap());
        screen.draw((g, mx, my, pt) -> {
            UiDraw.inset(g, listBox);
            UiDraw.inset(g, detailBox);
            drawTrust(g, trustBox, mx, my);
        });
        return new Halves(listInner.withoutBottom(trustBox.height()), detailBox.inset(skin.padding() / 2 + 2));
    }

    /** A part of a price, {@code n} times, and what the player has of it. */
    protected static TextBlock.Line costLine(ShelfView.CostLine c, long n) {
        boolean other = c.kind() == ShelfView.CostKind.OTHER;
        Component have = Component.translatable("apoc_trade.shelf.have", other ? Component.translatable(c.payable() ? "apoc_trade.shelf.can_pay" : "apoc_trade.shelf.cannot_pay")
                : Component.literal(String.valueOf(c.have())));
        boolean enough = other ? c.payable() : c.have() >= c.amount() * n;
        return TextBlock.Line.of(UiIcon.item(c.icon()), Component.empty().append(c.text()).append(" ").append(have), enough ? UiSkin.PRICE : UiSkin.PRICE_SHORT);
    }

    protected void drawTrust(GuiGraphics g, Rect box, int mouseX, int mouseY) {
        view().trust().ifPresent(trust -> {
            boolean cut = UiDraw.textIn(g, trust, box, UiSkin.get().colour(UiSkin.MUTED));
            if (cut && box.contains(mouseX, mouseY)) screen.ui().tooltip(trust);
        });
    }
}
