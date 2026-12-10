package dev.apoc.raid.client;

import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollState;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Items shown as slots, {@code columns} wide and {@code rows} high, scrolling a whole row at a time (the wheel, or the
 * scrollbar beside it) when there are more: apoc-ui's {@link ItemGrid} over a {@link ScrollState}. It only shows them;
 * the slot under the mouse shows its item's tooltip.
 */
final class ItemScroller extends AbstractWidget {
    private final List<ItemStack> stacks;
    private final int columns;
    private final ItemGrid grid;
    private final ScrollState scroll = new ScrollState();
    private boolean draggingThumb;
    private double thumbGrab;

    ItemScroller(int x, int y, int columns, int rows, List<ItemStack> stacks) {
        super(x, y, width(columns, rows, stacks.size()), Math.max(1, rows) * slot(), Component.empty());
        this.stacks = List.copyOf(stacks);
        this.columns = columns;
        int shown = Math.max(1, rows);
        grid = new ItemGrid(x, y, columns, shown, cell -> stackAt(firstRow() * columns + cell));
        scroll.setSizes(rows(stacks.size(), columns) * slot(), shown * slot());
    }

    /** Rows {@code count} items take, {@code columns} to a row. */
    static int rows(int count, int columns) {
        return (count + columns - 1) / columns;
    }

    /** The width of one {@code columns} wide, with the scrollbar if it scrolls. */
    static int width(int columns, int rows, int count) {
        int grid = ItemGrid.width(columns);
        return rows(count, columns) > rows ? grid + 1 + UiSkin.get().metric(UiSkin.SCROLLBAR) : grid;
    }

    private static int slot() {
        return UiSkin.get().slotSize();
    }

    private ItemStack stackAt(int index) {
        return index >= 0 && index < stacks.size() ? stacks.get(index) : ItemStack.EMPTY;
    }

    /** The first row showing. */
    int firstRow() {
        return (int) Math.round(scroll.offset() / slot());
    }

    void scrollToRow(int row) {
        scroll.setOffset((double) row * slot());
    }

    boolean scrolls() {
        return scroll.scrolls();
    }

    private Rect track() {
        int bar = UiSkin.get().metric(UiSkin.SCROLLBAR);
        return new Rect(getX() + getWidth() - bar, getY(), bar, getHeight());
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        grid.render(g, mouseX, mouseY, partialTick);
        if (!scroll.scrolls()) return;
        Rect track = track();
        UiDraw.sprite(g, UiSprites.SCROLL_TRACK, track);
        // The thumb where the rows showing are, not where a drag between rows has it.
        ScrollState shown = new ScrollState();
        shown.setSizes(scroll.content(), scroll.viewport());
        shown.setOffset((double) firstRow() * slot());
        int size = shown.thumbSize(track.height());
        UiDraw.sprite(g, UiSprites.SCROLLER, new Rect(track.x(), track.y() + shown.thumbPos(track.height()), track.width(), size));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y) || !scroll.scrolls() || scrollY == 0) return false;
        scrollToRow(firstRow() - (int) Math.signum(scrollY));
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!active || !visible || button != 0 || !scroll.scrolls() || !track().contains(x, y)) return false;
        Rect track = track();
        int size = scroll.thumbSize(track.height());
        int pos = track.y() + scroll.thumbPos(track.height());
        if (y < pos || y >= pos + size) scroll.dragThumbTo(y - track.y() - size / 2.0, track.height());
        draggingThumb = true;
        thumbGrab = y - (track.y() + scroll.thumbPos(track.height()));
        return true;
    }

    @Override
    protected void onDrag(double x, double y, double dx, double dy) {
        if (draggingThumb) scroll.dragThumbTo(y - track().y() - thumbGrab, track().height());
    }

    @Override
    public void onRelease(double x, double y) {
        if (draggingThumb) scrollToRow(firstRow());
        draggingThumb = false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
