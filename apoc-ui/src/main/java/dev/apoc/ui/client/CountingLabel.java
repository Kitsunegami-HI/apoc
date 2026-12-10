package dev.apoc.ui.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.LongFunction;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

/**
 * A number that counts to each new value (a balance, a stock): it rolls over {@code transition_ms}, tinted positive
 * while rising and negative while falling, and the change ("+120", "-40") floats up beside it and fades over
 * {@code delta_ms}. The first value shows at once.
 */
public class CountingLabel extends AbstractWidget {
    private static final int MAX_DELTAS = 3;

    private record Delta(long amount, long start) {}

    private final LongFunction<Component> format;
    private final Transition shown = new Transition(0);
    private final Deque<Delta> deltas = new ArrayDeque<>();
    private long value;
    private boolean known;
    private UiIcon icon = UiIcon.NONE;
    private UiDraw.Align align = UiDraw.Align.RIGHT;
    private String colourKey = UiSkin.BODY;
    private List<Component> tooltip = List.of();

    /** {@code format} turns a value into its text (with units), such as {@code v -> Component.literal(v + " C")}. */
    public CountingLabel(int x, int y, int width, int height, LongFunction<Component> format) {
        super(x, y, width, height, Component.empty());
        this.format = format;
    }

    public CountingLabel(Rect r, LongFunction<Component> format) {
        this(r.x(), r.y(), r.width(), r.height(), format);
    }

    public CountingLabel set(long newValue) {
        long now = Util.getMillis();
        if (!known) {
            shown.jump(newValue);
            known = true;
        } else if (newValue != value) {
            shown.set(newValue, now, UiSkin.get().metric(UiSkin.TRANSITION_MS));
            deltas.addLast(new Delta(newValue - value, now));
            while (deltas.size() > MAX_DELTAS) deltas.removeFirst();
        }
        value = newValue;
        return this;
    }

    public long value() {
        return value;
    }

    public CountingLabel icon(UiIcon icon) {
        this.icon = icon;
        return this;
    }

    public CountingLabel align(UiDraw.Align align) {
        this.align = align;
        return this;
    }

    /** The skin colour of the number when still ({@code text.body} by default). */
    public CountingLabel colour(String skinKey) {
        colourKey = skinKey;
        return this;
    }

    public CountingLabel tooltip(List<Component> lines) {
        tooltip = List.copyOf(lines);
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!known) return;
        UiSkin skin = UiSkin.get();
        long now = Util.getMillis();
        Component text = format.apply(Math.round(shown.value(now)));
        int direction = shown.direction(now);
        int colour = skin.colour(direction > 0 ? UiSkin.POSITIVE : direction < 0 ? UiSkin.NEGATIVE : colourKey);

        int iconRoom = icon.isNone() ? 0 : UiIcon.SIZE + skin.metric(UiSkin.ICON_GAP);
        int textWidth = Math.min(UiDraw.font().width(text), getWidth() - iconRoom);
        int total = iconRoom + textWidth;
        int x = switch (align) {
            case LEFT -> getX();
            case CENTRE -> getX() + (getWidth() - total) / 2;
            case RIGHT -> getX() + getWidth() - total;
        };
        Rect box = new Rect(x, getY(), total, getHeight());
        if (!icon.isNone()) icon.render(g, x, box.y() + (box.height() - UiIcon.SIZE) / 2);
        boolean cut = UiDraw.textIn(g, text, box.withoutLeft(iconRoom), colour);

        int life = Math.max(1, skin.metric(UiSkin.DELTA_MS));
        deltas.removeIf(d -> now - d.start() >= life);
        int stack = 0;
        for (Delta d : deltas) {
            double t = (now - d.start()) / (double) life;
            int alpha = (int) Math.round(255 * (1 - t));
            if (alpha < 8) continue;
            Component change = Component.literal((d.amount() > 0 ? "+" : "") + d.amount());
            int c = skin.colour(d.amount() > 0 ? UiSkin.POSITIVE : UiSkin.NEGATIVE) & 0x00FFFFFF | alpha << 24;
            int w = UiDraw.font().width(change);
            int dx = align == UiDraw.Align.RIGHT ? box.x() - w - 2 : box.right() + 2;
            int dy = box.y() + (box.height() - 8) / 2 - (int) Math.round(8 * t) - stack * 2;
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.drawString(UiDraw.font(), change, dx, dy, c, skin.textShadow());
            g.pose().popPose();
            stack++;
        }

        if (isHovered()) {
            List<Component> lines = new ArrayList<>();
            // In the tooltip's colours, not the label's.
            if (cut) lines.add(format.apply(value).copy().withStyle(s -> s.withColor((TextColor) null)));
            lines.addAll(tooltip);
            UiButton.showTooltip(lines);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, format.apply(value));
    }
}
