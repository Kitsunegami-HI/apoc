package dev.apoc.ui.client;

import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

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
 *
 * <p>A panel may name a skin of its own ({@link #skin(ResourceLocation)}); it then draws, and works out its rectangles,
 * in that skin. For the widgets inside it to follow, make and add them inside {@link UiScreen#building(Panel)}.
 */
public class Panel implements Renderable {
    private Rect bounds;
    private Component title;
    private boolean titleBar = true;
    private int titleReserve;
    private boolean titleCut;
    @Nullable
    private ResourceLocation skinId;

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

    /** Draws in skin {@code id} (an id no pack has: the default skin); null for the skin in effect where it is drawn. */
    public Panel skin(@Nullable ResourceLocation id) {
        this.skinId = id;
        return this;
    }

    @Nullable
    public ResourceLocation skinId() {
        return skinId;
    }

    /** The skin it draws in: its own if it names one, else the one in effect. */
    public UiSkin skin() {
        return skinId != null ? UiSkin.of(skinId) : UiSkin.get();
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
        UiSkin skin = skin();
        int frame = skin.metric(UiSkin.FRAME);
        return bounds.inset(frame).top(skin.metric(UiSkin.TITLE_HEIGHT));
    }

    /** Where the close button goes: a square at the title bar's right end. */
    public Rect closeRect() {
        UiSkin skin = skin();
        int size = skin.metric(UiSkin.CLOSE_SIZE);
        Rect bar = titleBarRect();
        if (bar.height() == 0) bar = bounds.inset(skin.metric(UiSkin.FRAME)).top(size + 4);
        int margin = Math.max(0, (bar.height() - size) / 2);
        return new Rect(bar.right() - margin - size, bar.y() + margin, size, size);
    }

    /** The space for the screen's own layout: inside the padding, under the title bar and a gap. */
    public Rect content() {
        UiSkin skin = skin();
        int p = skin.padding();
        int top = titleBar ? skin.metric(UiSkin.FRAME) + skin.metric(UiSkin.TITLE_HEIGHT) + skin.gap() : p;
        return bounds.inset(p, top, p, p);
    }

    /** Where the title text sits: the title bar less its ends. */
    public Rect titleTextRect() {
        Rect bar = titleBarRect();
        UiSkin skin = skin();
        int p = skin.metric(UiSkin.GAP);
        return bar.inset(6, 0, p + titleReserve + skin.metric(UiSkin.CLOSE_SIZE) + p, 0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        try (UiSkin.Scope in = UiSkin.use(skin())) {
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
}
