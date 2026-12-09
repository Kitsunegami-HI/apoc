package dev.apoc.ui.client;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A bar from 0 to 1 that glides to new values, in a colour of the skin (or any), with an optional label on it and a
 * tooltip. For a reading (today's allowance used, a treatment's progress), not for input.
 */
public class ProgressBar extends AbstractWidget {
    private final Transition value = new Transition(0);
    private boolean started;
    private String colourKey;
    private int colour = 0xFFFFFFFF;
    private Component label = Component.empty();
    private List<Component> tooltip = List.of();

    public ProgressBar(int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty());
    }

    public ProgressBar(Rect r) {
        this(r.x(), r.y(), r.width(), r.height());
    }

    /** The new value, 0 to 1; the bar glides there (the first value is shown at once). */
    public ProgressBar value(double v) {
        v = Math.max(0, Math.min(1, v));
        if (!started) {
            value.jump(v);
            started = true;
        } else value.set(v, Util.getMillis(), UiSkin.get().metric(UiSkin.TRANSITION_MS));
        return this;
    }

    public double value() {
        return value.target();
    }

    /** Tints the fill sprite with a colour of the skin (by default it is drawn as it is). */
    public ProgressBar colour(String skinKey) {
        colourKey = skinKey;
        colour = 0;
        return this;
    }

    /** Tints the fill sprite with a fixed colour (ARGB), whatever the skin. */
    public ProgressBar colour(int argb) {
        colourKey = null;
        colour = argb;
        return this;
    }

    /** Text drawn centred on the bar (only if it is tall enough for text). */
    public ProgressBar label(Component label) {
        this.label = label;
        return this;
    }

    public ProgressBar tooltip(List<Component> lines) {
        tooltip = List.copyOf(lines);
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        Rect r = new Rect(getX(), getY(), getWidth(), getHeight());
        UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, r);
        int fill = (int) Math.round(r.width() * value.value(Util.getMillis()));
        // Too short a fill would squeeze its nine-slice ends together.
        if (fill >= 4) UiDraw.tinted(g, UiSprites.PROGRESS_FILL, r.left(fill), colourKey != null ? skin.colour(colourKey) : colour);
        if (!label.getString().isEmpty() && r.height() >= UiDraw.font().lineHeight) {
            UiDraw.textIn(g, label, r, skin.colour(UiSkin.BODY), UiDraw.Align.CENTRE);
        }
        if (isHovered() && !tooltip.isEmpty()) UiButton.showTooltip(tooltip);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, label);
    }
}
