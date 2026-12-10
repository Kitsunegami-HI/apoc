package dev.apoc.trade.client;

import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.ui.client.CountingLabel;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiMenuScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What the trade screens share: the panel with the title, the balance at the top right (it counts to each new value),
 * the close button, and the last action's outcome shown for a few seconds. A new view from the server calls
 * {@link #viewChanged}; the layout runs again on a resize and keeps the screen's own state.
 */
abstract class TradeScreen<M extends PointMenu<V>, V> extends UiMenuScreen<M> {
    /** How long an outcome stays (ms). */
    static final long NOTICE_MS = 4000;
    static final int BALANCE_WIDTH = 86;

    protected Panel panel;
    @Nullable
    private CountingLabel balance;
    private long shownBalance = Long.MIN_VALUE;
    private int seenVersion = -1;
    @Nullable
    private Component notice;
    private boolean noticeOk;
    private long noticeAt;

    TradeScreen(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    /** The view's balance. */
    protected abstract long balanceOf(V view);

    /** The view's title. */
    protected abstract Component titleOf(V view);

    /** The panel's size for a screen {@code width} × {@code height}. */
    protected abstract Rect panelRect();

    /** Builds the widgets inside {@code content}. */
    protected abstract void layout(Rect content);

    /** The server sent a new view (also called once after each layout). */
    protected abstract void viewChanged(V view);

    @Override
    protected final void init() {
        V view = menu.view();
        panel = addPanel(new Panel(panelRect(), titleOf(view)).titleReserve(BALANCE_WIDTH));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect bar = panel.titleBarRect();
        UiSkin skin = UiSkin.get();
        Rect at = new Rect(panel.closeRect().x() - skin.gap() - BALANCE_WIDTH, bar.y(), BALANCE_WIDTH, bar.height());
        balance = addRenderableWidget(new CountingLabel(at, v -> Component.literal(String.valueOf(v)).withColor(skin.colour(UiSkin.PRICE))))
                .icon(UiIcon.item(new ItemStack(TradeIcon.BALANCE)))
                .tooltip(List.of(Component.translatable("apoc_trade.balance", Mailbox.money(balanceOf(view)))));
        if (shownBalance != Long.MIN_VALUE) balance.set(shownBalance);
        layout(panel.content());
        seenVersion = -1;
        checkView();
    }

    private void checkView() {
        if (menu.version() == seenVersion) return;
        seenVersion = menu.version();
        V view = menu.view();
        panel.title(titleOf(view));
        shownBalance = balanceOf(view);
        if (balance != null) {
            balance.set(shownBalance);
            balance.tooltip(List.of(Component.translatable("apoc_trade.balance", Mailbox.money(shownBalance))));
        }
        viewChanged(view);
    }

    @Override
    public void tick() {
        super.tick();
        checkView();
    }

    /** Shows how the last action went. */
    void notice(boolean ok, Component text) {
        notice = text;
        noticeOk = ok;
        noticeAt = Util.getMillis();
    }

    /** Draws the last outcome at the bottom of {@code box}, as wide as it and as many lines as it takes, while it is fresh. */
    protected void drawNotice(GuiGraphics g, Rect box) {
        if (notice == null) return;
        long age = Util.getMillis() - noticeAt;
        if (age > NOTICE_MS) return;
        int colour = UiSkin.get().colour(noticeOk ? UiSkin.POSITIVE : UiSkin.NEGATIVE);
        int alpha = age < NOTICE_MS - 600 ? 255 : (int) (255 * (NOTICE_MS - age) / 600);
        if (alpha < 8) return;
        List<FormattedCharSequence> lines = UiDraw.wrap(notice, box.width());
        int y = box.bottom() - lines.size() * UiDraw.font().lineHeight;
        for (FormattedCharSequence line : lines) {
            UiDraw.text(g, line, box.centreX() - UiDraw.font().width(line) / 2, y, colour & 0x00FFFFFF | alpha << 24);
            y += UiDraw.font().lineHeight;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        checkView();
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** "2 h 14 min" to the restock, or "1 min" at the least. */
    static Component duration(long millis) {
        long minutes = Math.max(1, (millis + 59_999) / 60_000);
        long hours = minutes / 60;
        return hours > 0 ? Component.translatable("apoc_trade.time.hours", hours, minutes % 60)
                : Component.translatable("apoc_trade.time.minutes", minutes);
    }
}
