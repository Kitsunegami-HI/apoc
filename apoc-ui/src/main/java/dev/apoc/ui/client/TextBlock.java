package dev.apoc.ui.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Lines of text in a box, for a details pane: plain lines wrap, lines with an icon (an item and what it is) stay on one
 * line and are cut, with the whole text on hover. Scrolls with the wheel when it does not fit.
 */
public class TextBlock extends AbstractWidget {
    /** One entry: text in a colour of the skin (or its own style's), optionally after an icon. */
    public record Line(UiIcon icon, Component text, String colourKey) {
        public static Line of(Component text) {
            return new Line(UiIcon.NONE, text, UiSkin.BODY);
        }

        public static Line of(Component text, String colourKey) {
            return new Line(UiIcon.NONE, text, colourKey);
        }

        public static Line of(UiIcon icon, Component text) {
            return new Line(icon, text, UiSkin.BODY);
        }

        public static Line of(UiIcon icon, Component text, String colourKey) {
            return new Line(icon, text, colourKey);
        }

        /** An empty line, half the usual height. */
        public static Line gap() {
            return new Line(UiIcon.NONE, Component.empty(), UiSkin.BODY);
        }
    }

    private record Laid(Line line, FormattedCharSequence text, int height) {}

    private List<Line> lines = List.of();
    private final ScrollState scroll = new ScrollState();

    public TextBlock(int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty());
    }

    public TextBlock(Rect r) {
        this(r.x(), r.y(), r.width(), r.height());
    }

    public TextBlock lines(List<Line> lines) {
        if (!lines.equals(this.lines)) scroll.setOffset(0);
        this.lines = List.copyOf(lines);
        return this;
    }

    private List<Laid> layout(int width) {
        List<Laid> out = new ArrayList<>();
        int lineHeight = UiDraw.font().lineHeight + 1;
        for (Line line : lines) {
            if (line.text().getString().isEmpty() && line.icon().isNone()) {
                out.add(new Laid(line, FormattedCharSequence.EMPTY, lineHeight / 2));
            } else if (!line.icon().isNone()) {
                out.add(new Laid(line, null, UiIcon.SIZE + 2));
            } else {
                for (FormattedCharSequence part : UiDraw.wrap(line.text(), width)) out.add(new Laid(line, part, lineHeight));
            }
        }
        return out;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        Rect box = new Rect(getX(), getY(), getWidth(), getHeight());
        List<Laid> laid = layout(box.width());
        int total = laid.stream().mapToInt(Laid::height).sum();
        scroll.setSizes(total, box.height());
        Rect text = scroll.scrolls() ? box.withoutRight(skin.metric(UiSkin.SCROLLBAR) + 2) : box;
        if (scroll.scrolls()) laid = layout(text.width());
        total = laid.stream().mapToInt(Laid::height).sum();
        scroll.setSizes(total, box.height());

        Component hoverText = null;
        g.enableScissor(box.x(), box.y(), box.right(), box.bottom());
        int y = box.y() - (int) scroll.offset();
        for (Laid l : laid) {
            if (y + l.height() > box.y() && y < box.bottom()) {
                int colour = skin.colour(l.line().colourKey(), skin.colour(UiSkin.BODY));
                if (l.text() == null) {
                    l.line().icon().render(g, text.x(), y + 1);
                    Rect rest = new Rect(text.x() + UiIcon.SIZE + skin.metric(UiSkin.ICON_GAP), y, text.width() - UiIcon.SIZE - skin.metric(UiSkin.ICON_GAP), l.height());
                    boolean cut = UiDraw.textIn(g, l.line().text(), rest, colour);
                    if (cut && rest.contains(mouseX, mouseY)) hoverText = l.line().text();
                } else {
                    UiDraw.text(g, l.text(), text.x(), y, colour);
                }
            }
            y += l.height();
        }
        g.disableScissor();
        if (scroll.scrolls()) {
            Rect track = box.right(skin.metric(UiSkin.SCROLLBAR));
            UiDraw.sprite(g, UiSprites.SCROLL_TRACK, track);
            UiDraw.sprite(g, UiSprites.SCROLLER, new Rect(track.x(), track.y() + scroll.thumbPos(track.height()), track.width(), scroll.thumbSize(track.height())));
        }
        if (hoverText != null && isHovered()) UiButton.showTooltip(List.of(hoverText));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y) || !scroll.scrolls()) return false;
        scroll.scrollBy(-scrollY * (UiDraw.font().lineHeight + 1) * 2);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        if (!lines.isEmpty()) output.add(NarratedElementType.TITLE, lines.get(0).text());
    }
}
