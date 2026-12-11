package dev.apoc.viewtuner;

import dev.apoc.fx.client.view.Darkness;
import dev.apoc.fx.client.view.Dial;
import dev.apoc.fx.client.view.View;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** Everything there is to set of the view that is on, and of the dark: a line for each. */
final class Rows extends ContainerObjectSelectionList<Rows.Row> {
    private static final int BAR = 6;

    Rows(int width, int height, int y) {
        super(Minecraft.getInstance(), width, height, y, TunerScreen.ROW);
    }

    /** Anew, from what is set. */
    void fill() {
        clearEntries();
        Sheet view = Tuning.sheet(Tuning.chosen()), dark = Tuning.sheet(Tuning.DARKNESS);
        if (view != null) {
            String group = null;
            for (Dial d : View.DIALS) {
                if (!d.group().equals(group)) {
                    group = d.group();
                    heading(group, null);
                    if (group.equals("shape")) circles(view);
                }
                dial(view, d);
                if (d.equals(View.PHOSPHOR)) color(view);
            }
        }
        heading("night", null);
        for (Dial d : Darkness.DIALS) dial(dark, d);
        clampScrollAmount();
    }

    private void heading(String name, @Nullable IntSupplier color) {
        addEntry(new Row(null, TunerScreen.text((color == null ? "group." : "dial.") + name), color));
    }

    private void dial(Sheet sheet, Dial d) {
        // The file's name for it, if this panel is older than the view.
        Component name = Component.translatableWithFallback("apoc_viewtuner.dial." + d.group() + "." + d.name(), d.name());
        addEntry(new Row(new Slider(name, d.min(), d.max(), sheet.get(d), v -> Sheet.rounded(d, v).toPlainString(), v -> sheet.set(d, v)), null, null));
    }

    private void circles(Sheet sheet) {
        addEntry(new Row(CycleButton.<Integer>builder(n -> Component.literal(n.toString())).withValues(1, 2, 4).withInitialValue(sheet.circles())
                .create(0, 0, 100, TunerScreen.HIGH, TunerScreen.text("dial.shape.circles"), (button, n) -> {
                    sheet.circles(n);
                    Tuning.changed();
                }), null, null));
    }

    private void color(Sheet sheet) {
        heading("picture.color", sheet::color);
        String[] names = {"red", "green", "blue"};
        for (int i = 0; i < names.length; i++) {
            int shift = 16 - 8 * i;
            addEntry(new Row(new Slider(TunerScreen.text("dial.picture.color." + names[i]), 0, 255, sheet.color() >> shift & 255, v -> Integer.toString(Math.round(v)),
                    v -> sheet.color(sheet.color() & ~(255 << shift) | Math.round(v) << shift)), null, null));
        }
    }

    @Override
    public int getRowWidth() {
        return width - 2 * TunerScreen.GAP - BAR - 2;
    }

    @Override
    public int getRowLeft() {
        return getX() + TunerScreen.GAP;
    }

    @Override
    protected int getScrollbarPosition() {
        return getRight() - BAR;
    }

    @Override
    protected void renderListBackground(GuiGraphics g) {}

    @Override
    protected void renderListSeparators(GuiGraphics g) {}

    /** A slider or a button; or a heading, with a patch of colour if it is about one. */
    static final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final @Nullable AbstractWidget widget;
        private final @Nullable Component heading;
        private final @Nullable IntSupplier color;

        Row(@Nullable AbstractWidget widget, @Nullable Component heading, @Nullable IntSupplier color) {
            this.widget = widget;
            this.heading = heading;
            this.color = color;
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float partialTick) {
            if (widget != null) {
                widget.setRectangle(width, TunerScreen.HIGH, left, top - 2);
                widget.render(g, mouseX, mouseY, partialTick);
                return;
            }
            Font font = Minecraft.getInstance().font;
            int y = top + (TunerScreen.HIGH - font.lineHeight) / 2;
            g.drawString(font, heading, left + 2, y, color == null ? 0xFFFFD24A : 0xFFE0E0E0);
            if (color == null) return;
            Component code = Component.literal(String.format(Locale.ROOT, "#%06X", color.getAsInt()));
            int x = left + width - font.width(code) - 2;
            g.drawString(font, code, x, y, 0xFFE0E0E0);
            g.fill(left + font.width(heading) + 8, top - 1, x - 4, top + TunerScreen.HIGH - 4, 0xFF000000 | color.getAsInt());
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widget == null ? List.of() : List.of(widget);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widget == null ? List.of() : List.of(widget);
        }
    }

    private static final class Slider extends AbstractSliderButton {
        private final Component name;
        private final float min, max;
        private final Function<Float, String> shown;
        private final Consumer<Float> set;

        Slider(Component name, float min, float max, float now, Function<Float, String> shown, Consumer<Float> set) {
            super(0, 0, 100, TunerScreen.HIGH, CommonComponents.EMPTY, (now - min) / (max - min));
            this.name = name;
            this.min = min;
            this.max = max;
            this.shown = shown;
            this.set = set;
            updateMessage();
        }

        private float now() {
            return Mth.lerp((float) value, min, max);
        }

        @Override
        protected void updateMessage() {
            setMessage(CommonComponents.optionNameValue(name, Component.literal(shown.apply(now()))));
        }

        @Override
        protected void applyValue() {
            set.accept(now());
            Tuning.changed();
        }
    }
}
