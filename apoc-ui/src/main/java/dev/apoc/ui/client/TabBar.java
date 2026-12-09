package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A row of tabs. Each is as wide as its name; when they do not all fit they shrink alike (names cut, shown whole on
 * hover) down to {@link #MIN_TAB}, and past that the row scrolls (wheel, or the arrows at its ends) and keeps the
 * selected tab in view. Left and right change the tab when it has focus.
 */
public class TabBar extends AbstractWidget {
    /** No tab is narrower than this (GUI pixels). */
    public static final int MIN_TAB = 28;
    static final int ARROW = 8;

    private List<Component> tabs = List.of();
    private List<UiIcon> icons = List.of();
    private int selected;
    private int first;
    @Nullable
    private IntConsumer onSelect;

    public TabBar(int x, int y, int width) {
        super(x, y, width, UiSkin.get().metric(UiSkin.TAB_HEIGHT), Component.empty());
    }

    public TabBar(Rect r) {
        this(r.x(), r.y(), r.width());
    }

    public TabBar tabs(List<Component> names) {
        tabs = List.copyOf(names);
        icons = List.of();
        selected = Math.max(0, Math.min(selected, tabs.size() - 1));
        return this;
    }

    /** One icon per tab, drawn before its name ({@link UiIcon#NONE} for none). */
    public TabBar icons(List<UiIcon> icons) {
        this.icons = List.copyOf(icons);
        return this;
    }

    public TabBar onSelect(@Nullable IntConsumer listener) {
        onSelect = listener;
        return this;
    }

    public int selected() {
        return selected;
    }

    /** Selects a tab without telling the listener. */
    public TabBar select(int index) {
        if (tabs.isEmpty()) return this;
        selected = Math.max(0, Math.min(index, tabs.size() - 1));
        return this;
    }

    private void choose(int index) {
        if (index < 0 || index >= tabs.size() || index == selected) return;
        selected = index;
        if (onSelect != null) onSelect.accept(index);
    }

    // --- layout

    private int naturalWidth(int i) {
        int icon = i < icons.size() && !icons.get(i).isNone() ? UiIcon.SIZE + UiSkin.get().metric(UiSkin.ICON_GAP) : 0;
        return UiDraw.font().width(tabs.get(i)) + icon + 2 * UiSkin.get().padding();
    }

    private int[] widths() {
        int[] natural = new int[tabs.size()];
        for (int i = 0; i < natural.length; i++) natural[i] = naturalWidth(i);
        return fit(natural, getWidth(), MIN_TAB);
    }

    private boolean overflows(int[] widths) {
        int sum = 0;
        for (int w : widths) sum += w;
        return sum > getWidth();
    }

    /**
     * Tab widths for {@code available} pixels: each its natural width if all fit; otherwise the widest shrink first
     * (all tabs over a cap are cut to it) so the short names stay whole, but none below {@code min}.
     */
    static int[] fit(int[] natural, int available, int min) {
        int n = natural.length;
        int[] out = natural.clone();
        long sum = 0;
        for (int w : natural) sum += w;
        if (sum <= available || n == 0) return out;
        // Find the cap c such that sum(min(natural, c)) = available.
        int lo = min, hi = 0;
        for (int w : natural) hi = Math.max(hi, w);
        while (lo < hi) {
            int c = (lo + hi + 1) / 2;
            long s = 0;
            for (int w : natural) s += Math.max(min, Math.min(w, c));
            if (s <= available) lo = c;
            else hi = c - 1;
        }
        for (int i = 0; i < n; i++) out[i] = Math.max(min, Math.min(natural[i], lo));
        return out;
    }

    /** The tabs' rectangles from the first shown one, with the arrows' room taken off if the row scrolls. */
    private List<Rect> rects(int[] widths) {
        List<Rect> out = new ArrayList<>();
        boolean scrolls = overflows(widths);
        int x = getX() + (scrolls ? ARROW : 0);
        int end = getX() + getWidth() - (scrolls ? ARROW : 0);
        for (int i = 0; i < widths.length; i++) {
            if (i < first || x + widths[i] > end && i > first) {
                out.add(null);
                continue;
            }
            out.add(new Rect(x, getY(), Math.min(widths[i], end - x), getHeight()));
            x += widths[i];
        }
        return out;
    }

    private void keepSelectedVisible(int[] widths) {
        if (!overflows(widths)) {
            first = 0;
            return;
        }
        first = Math.max(0, Math.min(first, tabs.size() - 1));
        if (selected < first) first = selected;
        while (first < selected) {
            int room = getWidth() - 2 * ARROW;
            int used = 0;
            for (int i = first; i <= selected; i++) used += widths[i];
            if (used <= room) break;
            first++;
        }
    }

    // --- drawing and input

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (tabs.isEmpty()) return;
        UiSkin skin = UiSkin.get();
        int[] widths = widths();
        keepSelectedVisible(widths);
        List<Rect> rects = rects(widths);
        for (int i = 0; i < tabs.size(); i++) {
            Rect r = rects.get(i);
            if (r == null) continue;
            boolean hover = r.contains(mouseX, mouseY);
            UiDraw.sprite(g, i == selected ? UiSprites.TAB_SELECTED : hover ? UiSprites.TAB_HOVER : UiSprites.TAB, r);
            int colour = skin.colour(i == selected ? UiSkin.TAB_TEXT_SELECTED : UiSkin.TAB_TEXT);
            Rect inner = r.inset(skin.padding(), 0);
            UiIcon icon = i < icons.size() ? icons.get(i) : UiIcon.NONE;
            if (!icon.isNone() && inner.width() >= UiIcon.SIZE) {
                icon.render(g, inner.x(), r.y() + (r.height() - UiIcon.SIZE) / 2);
                inner = inner.withoutLeft(UiIcon.SIZE + skin.metric(UiSkin.ICON_GAP));
            }
            boolean cut = UiDraw.textIn(g, tabs.get(i), inner, colour, icon.isNone() ? UiDraw.Align.CENTRE : UiDraw.Align.LEFT);
            if (cut && hover) UiButton.showTooltip(List.of(tabs.get(i)));
        }
        if (overflows(widths)) {
            int colour = skin.colour(UiSkin.TAB_TEXT_SELECTED);
            Rect last = rects.get(rects.size() - 1);
            if (first > 0) UiDraw.textIn(g, Component.literal("<"), new Rect(getX(), getY(), ARROW, getHeight()), colour, UiDraw.Align.CENTRE);
            if (last == null) UiDraw.textIn(g, Component.literal(">"), new Rect(getX() + getWidth() - ARROW, getY(), ARROW, getHeight()), colour, UiDraw.Align.CENTRE);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!active || !visible || button != 0 || !isMouseOver(x, y)) return false;
        int[] widths = widths();
        if (overflows(widths)) {
            if (x < getX() + ARROW) {
                first = Math.max(0, first - 1);
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
            if (x >= getX() + getWidth() - ARROW) {
                first = Math.min(tabs.size() - 1, first + 1);
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
        }
        List<Rect> rects = rects(widths);
        for (int i = 0; i < rects.size(); i++) {
            Rect r = rects.get(i);
            if (r != null && r.contains(x, y)) {
                if (i != selected) playDownSound(Minecraft.getInstance().getSoundManager());
                choose(i);
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y) || !overflows(widths())) return false;
        first = Math.max(0, Math.min(tabs.size() - 1, first - (int) Math.signum(scrollY)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!isFocused()) return false;
        if (key == InputConstants.KEY_LEFT) {
            choose(selected - 1);
            return true;
        }
        if (key == InputConstants.KEY_RIGHT) {
            choose(selected + 1);
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        if (!tabs.isEmpty()) output.add(NarratedElementType.TITLE, tabs.get(selected));
    }
}
