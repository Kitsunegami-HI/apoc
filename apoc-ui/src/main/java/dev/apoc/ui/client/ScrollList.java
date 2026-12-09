package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A scrolling list of rows in columns, with an optional header: click or arrow keys to select, double click or Enter to
 * act, wheel or the scrollbar to scroll. Rows alternate {@code row} and {@code row_alt}; a row can be dimmed (shown
 * {@code row_disabled} but still selectable, so its details can say why) and has a tooltip; a cell whose text is cut
 * shows it whole on hover.
 *
 * <pre>{@code
 * ScrollList<Offer> list = new ScrollList<Offer>(rect)
 *         .columns(List.of(
 *                 ScrollList.Column.icon(Offer::icon),
 *                 ScrollList.Column.text(Component.translatable("…name"), 3, Offer::name),
 *                 ScrollList.Column.fixed(Component.translatable("…price"), 48, UiDraw.Align.RIGHT, Offer::price)))
 *         .dimmed(o -> !o.available())
 *         .onSelect(this::showDetails);
 * list.rows(offers);
 * }</pre>
 */
public class ScrollList<T> extends AbstractWidget {
    private static final long DOUBLE_CLICK_MS = 300;

    /** Draws one cell; returns whether its text was cut (the row's tooltip then starts with the whole text). */
    @FunctionalInterface
    public interface Cell<T> {
        boolean render(GuiGraphics g, T row, Rect cell, RowState state);

        /** The cell's whole text, for the tooltip when it was cut. */
        default Component text(T row) {
            return Component.empty();
        }
    }

    /** How a row is shown: hovered, selected, dimmed; and the text colour that follows from it. */
    public record RowState(boolean hovered, boolean selected, boolean dimmed) {
        public int textColour() {
            return UiSkin.get().colour(dimmed ? UiSkin.MUTED : UiSkin.BODY);
        }
    }

    /**
     * A column: its header, a fixed width in pixels or (width 0) a share of what the fixed ones leave by weight, and how
     * its cells are drawn.
     */
    public record Column<T>(Component header, int width, int weight, UiDraw.Align align, Cell<T> cell) {
        /** Text taking a share of the free width. */
        public static <T> Column<T> text(Component header, int weight, Function<T, Component> text) {
            return text(header, weight, UiDraw.Align.LEFT, text);
        }

        public static <T> Column<T> text(Component header, int weight, UiDraw.Align align, Function<T, Component> text) {
            return new Column<>(header, 0, Math.max(1, weight), align, textCell(align, text));
        }

        /** Text in a fixed width. */
        public static <T> Column<T> fixed(Component header, int width, UiDraw.Align align, Function<T, Component> text) {
            return new Column<>(header, width, 0, align, textCell(align, text));
        }

        /** A 16 × 16 icon. */
        public static <T> Column<T> icon(Function<T, UiIcon> icon) {
            return new Column<>(Component.empty(), UiIcon.SIZE + 4, 0, UiDraw.Align.CENTRE, (g, row, cell, state) -> {
                icon.apply(row).render(g, cell.x() + (cell.width() - UiIcon.SIZE) / 2, cell.y() + (cell.height() - UiIcon.SIZE) / 2);
                return false;
            });
        }

        /** Anything: {@code width} pixels, or a share by {@code weight} if width is 0. */
        public static <T> Column<T> custom(Component header, int width, int weight, Cell<T> cell) {
            return new Column<>(header, width, width > 0 ? 0 : Math.max(1, weight), UiDraw.Align.LEFT, cell);
        }

        private static <T> Cell<T> textCell(UiDraw.Align align, Function<T, Component> text) {
            return new Cell<>() {
                @Override
                public boolean render(GuiGraphics g, T row, Rect cell, RowState state) {
                    return UiDraw.textIn(g, text.apply(row), cell.inset(2, 0), state.textColour(), align);
                }

                @Override
                public Component text(T row) {
                    return text.apply(row);
                }
            };
        }
    }

    private List<Column<T>> columns = List.of();
    private List<T> rows = List.of();
    @Nullable
    private T selected;
    private Predicate<T> dimmed = r -> false;
    private Function<T, List<Component>> tooltip = r -> List.of();
    @Nullable
    private Consumer<T> onSelect;
    @Nullable
    private Consumer<T> onActivate;
    private boolean header = true;
    private Component emptyText = Component.empty();
    private final ScrollState scroll = new ScrollState();
    private boolean draggingThumb;
    private double thumbGrab;
    private long lastClick;
    @Nullable
    private T lastClicked;

    public ScrollList(int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty());
    }

    public ScrollList(Rect r) {
        this(r.x(), r.y(), r.width(), r.height());
    }

    public ScrollList<T> columns(List<Column<T>> columns) {
        this.columns = List.copyOf(columns);
        return this;
    }

    /** Whether the column headers show (on by default). */
    public ScrollList<T> header(boolean show) {
        header = show;
        return this;
    }

    public ScrollList<T> dimmed(Predicate<T> dimmed) {
        this.dimmed = dimmed;
        return this;
    }

    public ScrollList<T> tooltip(Function<T, List<Component>> tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    /** Called when the player selects a row (not when {@link #select} is called). */
    public ScrollList<T> onSelect(@Nullable Consumer<T> listener) {
        onSelect = listener;
        return this;
    }

    /** Called on a double click or Enter on a row. */
    public ScrollList<T> onActivate(@Nullable Consumer<T> listener) {
        onActivate = listener;
        return this;
    }

    /** What shows when there are no rows. */
    public ScrollList<T> emptyText(Component text) {
        emptyText = text;
        return this;
    }

    /**
     * Replaces the rows, keeping the scroll and the selection if an equal row is still there (it becomes that row);
     * otherwise nothing is selected.
     */
    public ScrollList<T> rows(List<T> rows) {
        this.rows = List.copyOf(rows);
        if (selected != null) {
            T same = null;
            for (T r : this.rows) if (Objects.equals(r, selected)) same = r;
            selected = same;
        }
        scroll.setSizes(this.rows.size() * rowHeight(), body().height());
        return this;
    }

    public List<T> rows() {
        return rows;
    }

    @Nullable
    public T selected() {
        return selected;
    }

    /** Selects {@code row} (null for none) and scrolls to it, without telling the listener. */
    public ScrollList<T> select(@Nullable T row) {
        selected = row != null && rows.contains(row) ? row : null;
        if (selected != null) showRow(rows.indexOf(selected));
        return this;
    }

    public ScrollState scroll() {
        return scroll;
    }

    // --- layout

    private int rowHeight() {
        return UiSkin.get().rowHeight();
    }

    private int headerHeight() {
        return header ? UiSkin.get().metric(UiSkin.HEADER_HEIGHT) : 0;
    }

    /** Where the rows are. */
    private Rect body() {
        Rect all = new Rect(getX(), getY(), getWidth(), getHeight()).withoutTop(headerHeight());
        return scroll.scrolls() ? all.withoutRight(scrollbarWidth() + 1) : all;
    }

    private int scrollbarWidth() {
        return UiSkin.get().metric(UiSkin.SCROLLBAR);
    }

    private Rect track() {
        return new Rect(getX(), getY(), getWidth(), getHeight()).withoutTop(headerHeight()).right(scrollbarWidth());
    }

    private int[] columnWidths(int total) {
        int fixed = 0, weights = 0;
        for (Column<T> c : columns) {
            fixed += c.width();
            weights += c.weight();
        }
        int free = Math.max(0, total - fixed);
        int[] out = new int[columns.size()];
        int given = 0, lastFlex = -1;
        for (int i = 0; i < out.length; i++) {
            Column<T> c = columns.get(i);
            if (c.width() > 0) out[i] = c.width();
            else {
                out[i] = weights == 0 ? 0 : free * c.weight() / weights;
                given += out[i];
                lastFlex = i;
            }
        }
        if (lastFlex >= 0) out[lastFlex] += free - given;
        return out;
    }

    private void showRow(int index) {
        scroll.setSizes(rows.size() * rowHeight(), body().height());
        scroll.ensureVisible(index * rowHeight(), (index + 1) * rowHeight());
    }

    private int rowAt(double x, double y) {
        Rect body = body();
        if (!body.contains(x, y)) return -1;
        int index = (int) ((y - body.y() + scroll.offset()) / rowHeight());
        return index >= 0 && index < rows.size() ? index : -1;
    }

    // --- drawing

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        scroll.setSizes(rows.size() * rowHeight(), new Rect(getX(), getY(), getWidth(), getHeight()).withoutTop(headerHeight()).height());
        Rect body = body();
        int[] widths = columnWidths(body.width());

        if (header) {
            Rect head = new Rect(getX(), getY(), body.width(), headerHeight());
            int x = head.x();
            for (int i = 0; i < columns.size(); i++) {
                UiDraw.textIn(g, columns.get(i).header(), new Rect(x, head.y(), widths[i], head.height()).inset(2, 0),
                        skin.colour(UiSkin.HEADER), columns.get(i).align());
                x += widths[i];
            }
            UiDraw.divider(g, head.bottom(1), skin.colour(UiSkin.DIVIDER));
        }

        if (rows.isEmpty()) {
            UiDraw.textIn(g, emptyText, body.top(rowHeight()), skin.colour(UiSkin.MUTED), UiDraw.Align.CENTRE);
        }

        int hoveredRow = isHovered() ? rowAt(mouseX, mouseY) : -1;
        List<Component> cutTexts = new ArrayList<>();
        g.enableScissor(body.x(), body.y(), body.right(), body.bottom());
        int rh = rowHeight();
        int firstRow = (int) (scroll.offset() / rh);
        for (int i = firstRow; i < rows.size(); i++) {
            int y = body.y() + i * rh - (int) scroll.offset();
            if (y >= body.bottom()) break;
            T row = rows.get(i);
            Rect rect = new Rect(body.x(), y, body.width(), rh);
            boolean isSelected = row.equals(selected);
            RowState state = new RowState(i == hoveredRow, isSelected, dimmed.test(row));
            UiDraw.sprite(g, isSelected ? UiSprites.ROW_SELECTED : state.hovered() ? UiSprites.ROW_HOVER
                    : state.dimmed() ? UiSprites.ROW_DISABLED : i % 2 == 1 ? UiSprites.ROW_ALT : UiSprites.ROW, rect);
            int x = rect.x();
            for (int c = 0; c < columns.size(); c++) {
                Rect cell = new Rect(x, y, widths[c], rh);
                boolean cut = columns.get(c).cell().render(g, row, cell, state);
                if (cut && state.hovered() && cell.contains(mouseX, mouseY)) cutTexts.add(columns.get(c).cell().text(row));
                x += widths[c];
            }
        }
        g.disableScissor();

        if (scroll.scrolls()) {
            Rect track = track();
            UiDraw.sprite(g, UiSprites.SCROLL_TRACK, track);
            int size = scroll.thumbSize(track.height());
            Rect thumb = new Rect(track.x(), track.y() + scroll.thumbPos(track.height()), track.width(), size);
            UiDraw.sprite(g, UiSprites.SCROLLER, thumb);
        }

        if (hoveredRow >= 0) {
            List<Component> lines = new ArrayList<>(cutTexts);
            lines.addAll(tooltip.apply(rows.get(hoveredRow)));
            UiButton.showTooltip(lines);
        }
    }

    // --- input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!active || !visible || !isMouseOver(x, y)) return false;
        if (button != 0) return false;
        if (scroll.scrolls() && track().contains(x, y)) {
            Rect track = track();
            int size = scroll.thumbSize(track.height());
            int pos = track.y() + scroll.thumbPos(track.height());
            if (y < pos || y >= pos + size) scroll.dragThumbTo(y - track.y() - size / 2.0, track.height());
            draggingThumb = true;
            thumbGrab = y - (track.y() + scroll.thumbPos(track.height()));
            return true;
        }
        int index = rowAt(x, y);
        if (index < 0) return true;
        T row = rows.get(index);
        long now = Util.getMillis();
        boolean twice = row.equals(lastClicked) && now - lastClick < DOUBLE_CLICK_MS;
        lastClick = now;
        lastClicked = row;
        choose(row);
        if (twice && onActivate != null) onActivate.accept(row);
        return true;
    }

    private void choose(T row) {
        boolean changed = !row.equals(selected);
        selected = row;
        showRow(rows.indexOf(row));
        if (changed && onSelect != null) onSelect.accept(row);
    }

    @Override
    protected void onDrag(double x, double y, double dx, double dy) {
        if (draggingThumb) {
            Rect track = track();
            scroll.dragThumbTo(y - track.y() - thumbGrab, track.height());
        }
    }

    @Override
    public void onRelease(double x, double y) {
        draggingThumb = false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y) || !scroll.scrolls()) return false;
        scroll.scrollBy(-scrollY * rowHeight());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!isFocused() || rows.isEmpty()) return false;
        int index = selected == null ? -1 : rows.indexOf(selected);
        int page = Math.max(1, body().height() / rowHeight());
        int target = switch (key) {
            case InputConstants.KEY_UP -> Math.max(0, index - 1);
            case InputConstants.KEY_DOWN -> Math.min(rows.size() - 1, index + 1);
            case InputConstants.KEY_PAGEUP -> Math.max(0, index - page);
            case InputConstants.KEY_PAGEDOWN -> Math.min(rows.size() - 1, Math.max(0, index) + page);
            case InputConstants.KEY_HOME -> 0;
            case InputConstants.KEY_END -> rows.size() - 1;
            default -> Integer.MIN_VALUE;
        };
        if (target != Integer.MIN_VALUE) {
            choose(rows.get(target));
            return true;
        }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && selected != null && onActivate != null) {
            onActivate.accept(selected);
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        if (selected != null && !columns.isEmpty()) output.add(NarratedElementType.TITLE, columns.get(Math.min(1, columns.size() - 1)).cell().text(selected));
    }
}
