package dev.apoc.ui.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.network.chat.Component;

/**
 * A screen's window: the nine-slice panel, a title bar with the title on the left, and the rectangles to lay the rest
 * out in. The right end of the title bar is left for what the screen puts there ({@link #titleReserve}): the close
 * button ({@link UiButton#close}) and, say, a balance.
 *
 * <pre>{@code
 * Panel panel = addPanel(new Panel(Rect.centred(width, height, 320, 220), title).titleReserve(90));
 * addRenderableWidget(UiButton.close(panel, this::onClose));
 * Rect body = panel.content();
 * }</pre>
 */
public class Panel implements Renderable {
    private Rect bounds;
    private Component title;
    private boolean titleBar = true;
    private int titleReserve;
    private boolean titleCut;

    public Panel(Rect bounds, Component title) {
        this.bounds = bounds;
        this.title = title;
    }

    public Rect bounds() {
        return bounds;
    }

    public Panel bounds(Rect bounds) {
        this.bounds = bounds;
        return this;
    }

    public Panel title(Component title) {
        this.title = title;
        return this;
    }

    public Component title() {
        return title;
    }

    /** Whether it has a title bar (on by default). */
    public Panel titleBar(boolean show) {
        this.titleBar = show;
        return this;
    }

    /** Pixels at the right end of the title bar the title must not run into (besides the close button). */
    public Panel titleReserve(int pixels) {
        this.titleReserve = Math.max(0, pixels);
        return this;
    }

    /** The title bar's area (empty if it has none). */
    public Rect titleBarRect() {
        if (!titleBar) return new Rect(bounds.x(), bounds.y(), bounds.width(), 0);
        UiSkin skin = UiSkin.get();
        int frame = skin.metric(UiSkin.FRAME);
        return bounds.inset(frame).top(skin.metric(UiSkin.TITLE_HEIGHT));
    }

    /** Where the close button goes: a square at the title bar's right end. */
    public Rect closeRect() {
        UiSkin skin = UiSkin.get();
        int size = skin.metric(UiSkin.CLOSE_SIZE);
        Rect bar = titleBarRect();
        if (bar.height() == 0) bar = bounds.inset(skin.metric(UiSkin.FRAME)).top(size + 4);
        int margin = Math.max(0, (bar.height() - size) / 2);
        return new Rect(bar.right() - margin - size, bar.y() + margin, size, size);
    }

    /** The space for the screen's own layout: inside the padding, under the title bar and a gap. */
    public Rect content() {
        UiSkin skin = UiSkin.get();
        int p = skin.padding();
        int top = titleBar ? skin.metric(UiSkin.FRAME) + skin.metric(UiSkin.TITLE_HEIGHT) + skin.gap() : p;
        return bounds.inset(p, top, p, p);
    }

    /** Where the title text sits: the title bar less its ends. */
    public Rect titleTextRect() {
        Rect bar = titleBarRect();
        int p = UiSkin.get().metric(UiSkin.GAP);
        return bar.inset(6, 0, p + titleReserve + UiSkin.get().metric(UiSkin.CLOSE_SIZE) + p, 0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiDraw.panel(g, bounds);
        if (!titleBar) return;
        UiSkin skin = UiSkin.get();
        Rect bar = titleBarRect();
        UiDraw.sprite(g, UiSprites.TITLE, bar);
        Rect text = titleTextRect();
        titleCut = UiDraw.textIn(g, title, text, skin.colour(UiSkin.TITLE));
        if (titleCut && text.contains(mouseX, mouseY)) {
            UiLayer ui = UiLayer.current();
            if (ui != null) ui.tooltip(title);
        }
    }
}
