package dev.apoc.companion.client.hub;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The status tab: the panels the mods added ({@link StatusPanel}), each under its heading in a sunken box, in two columns
 * where they fit (each panel to the shorter one, in their order), else one; the wheel scrolls when they run past the
 * bottom. A panel with nothing to show yet (height 0) is left out until it has.
 */
final class StatusPane extends AbstractWidget {
    /** The tab is at least this wide for two columns (at 320 × 240 it is a little wider). */
    static final int TWO_COLUMNS = 260;
    /** The heading's height; the box's border inside. */
    private static final int HEADING = 11, INSIDE = 4, SCROLL_STEP = 12;

    private final List<StatusPanel> panels;
    /** Where each panel was last drawn, inside its box (screen coordinates). */
    private final List<Placed> placed = new ArrayList<>();
    private double scroll;
    private int contentHeight;

    private record Placed(StatusPanel panel, Rect inside) {}

    StatusPane(Rect area, List<StatusPanel> panels) {
        super(area.x(), area.y(), area.width(), area.height(), Component.empty());
        this.panels = panels;
    }

    /**
     * Lays the panels out in {@code columns} of {@code width} pixels {@code gap} apart: each, in turn, under the shorter
     * column so far. Returns each panel's column and top (relative), and in {@code [n]} the tallest column's height.
     */
    static int[][] lay(int[] heights, int columns, int gap) {
        int[] tops = new int[columns];
        int[][] out = new int[heights.length + 1][];
        for (int i = 0; i < heights.length; i++) {
            if (heights[i] <= 0) {
                out[i] = null;
                continue;
            }
            int col = 0;
            for (int c = 1; c < columns; c++) if (tops[c] < tops[col]) col = c;
            out[i] = new int[] {col, tops[col]};
            tops[col] += heights[i] + gap;
        }
        int tallest = 0;
        for (int t : tops) tallest = Math.max(tallest, t - gap);
        out[heights.length] = new int[] {Math.max(0, tallest)};
        return out;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        int gap = skin.gap(), columns = getWidth() >= TWO_COLUMNS ? 2 : 1;
        int columnWidth = (getWidth() - (columns - 1) * gap - (contentHeight > getHeight() ? skin.metric(UiSkin.SCROLLBAR) + 1 : 0)) / columns;
        int inner = columnWidth - 2 * INSIDE;
        int[] insides = new int[panels.size()], boxes = new int[panels.size()];
        for (int i = 0; i < panels.size(); i++) {
            insides[i] = panels.get(i).height(inner);
            boxes[i] = insides[i] > 0 ? HEADING + insides[i] + 2 * INSIDE : 0;
        }
        int[][] at = lay(boxes, columns, gap);
        contentHeight = at[panels.size()][0];
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight - getHeight()));
        placed.clear();
        if (contentHeight == 0) {
            UiDraw.textIn(g, Component.translatable("apoc_companion.hub.status.none"), new Rect(getX(), getY(), getWidth(), skin.rowHeight()),
                    skin.colour(UiSkin.MUTED), UiDraw.Align.CENTRE);
            return;
        }
        g.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
        boolean inside = isHovered();
        for (int i = 0; i < panels.size(); i++) {
            if (at[i] == null) continue;
            StatusPanel panel = panels.get(i);
            int x = getX() + at[i][0] * (columnWidth + gap), y = getY() + at[i][1] - (int) scroll;
            UiDraw.textIn(g, panel.title(), new Rect(x + 1, y, columnWidth - 2, HEADING - 2), skin.colour(UiSkin.HEADER));
            UiDraw.inset(g, new Rect(x, y + HEADING, columnWidth, insides[i] + 2 * INSIDE));
            Rect box = new Rect(x + INSIDE, y + HEADING + INSIDE, inner, insides[i]);
            placed.add(new Placed(panel, box));
            panel.render(g, box.x(), box.y(), box.width(), box.height(), inside ? mouseX : -1, inside ? mouseY : -1, partialTick);
        }
        g.disableScissor();
        if (contentHeight > getHeight()) {
            Rect track = new Rect(getX() + getWidth() - skin.metric(UiSkin.SCROLLBAR), getY(), skin.metric(UiSkin.SCROLLBAR), getHeight());
            UiDraw.sprite(g, UiSprites.SCROLL_TRACK, track);
            int size = Math.max(8, getHeight() * getHeight() / contentHeight);
            int top = (int) ((getHeight() - size) * scroll / Math.max(1, contentHeight - getHeight()));
            UiDraw.sprite(g, UiSprites.SCROLLER, new Rect(track.x(), track.y() + top, track.width(), size));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!isMouseOver(x, y)) return false;
        for (Placed p : placed) if (p.inside().contains(x, y) && p.panel().mouseClicked(x, y, button)) return true;
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y) || contentHeight <= getHeight()) return false;
        scroll = Mth.clamp(scroll - scrollY * SCROLL_STEP, 0, contentHeight - getHeight());
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
