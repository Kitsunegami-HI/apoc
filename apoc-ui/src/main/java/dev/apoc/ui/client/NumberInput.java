package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A whole number between a minimum and a maximum: {@code [-] 12 [+]}. Type digits, press the buttons, scroll, or use
 * the arrow keys (Page Up/Down and Shift for steps of 10, Home and End for the ends). The value is always in range;
 * {@link #onChange} hears every change. A reason can say why the maximum is what it is ({@link #limitReason}), shown
 * on hover and when the + button is held at the top.
 */
public class NumberInput extends AbstractWidget {
    private final NumberField field;
    @Nullable
    private LongConsumer onChange;
    @Nullable
    private Component limitReason;

    public NumberInput(int x, int y, int width, long min, long max, long value) {
        super(x, y, width, UiSkin.get().buttonHeight(), Component.empty());
        field = new NumberField(min, max, value);
    }

    public NumberInput(Rect r, long min, long max, long value) {
        this(r.x(), r.y(), r.width(), min, max, value);
    }

    public NumberInput onChange(@Nullable LongConsumer listener) {
        onChange = listener;
        return this;
    }

    /** Why it cannot go higher (shown on hover); null for nothing. */
    public NumberInput limitReason(@Nullable Component reason) {
        limitReason = reason;
        return this;
    }

    public long value() {
        return field.value();
    }

    /** Sets the value (clamped) and tells the listener if it changed. */
    public NumberInput value(long v) {
        changed(field.set(v));
        return this;
    }

    /** New bounds; tells the listener if that moved the value. */
    public NumberInput range(long min, long max) {
        changed(field.range(min, max));
        return this;
    }

    public long min() {
        return field.min();
    }

    public long max() {
        return field.max();
    }

    private void changed(boolean changed) {
        if (changed && onChange != null) onChange.accept(field.value());
    }

    // --- layout

    private Rect minusRect() {
        return new Rect(getX(), getY(), getHeight(), getHeight());
    }

    private Rect plusRect() {
        return new Rect(getX() + getWidth() - getHeight(), getY(), getHeight(), getHeight());
    }

    private Rect fieldRect() {
        return new Rect(getX(), getY(), getWidth(), getHeight()).inset(getHeight() + 1, 0).middle(UiSkin.get().metric(UiSkin.FIELD_HEIGHT));
    }

    private static long stepSize() {
        return Screen.hasShiftDown() ? 10 : 1;
    }

    // --- drawing

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        button(g, minusRect(), Component.literal("-"), active && field.value() > field.min(), mouseX, mouseY);
        button(g, plusRect(), Component.literal("+"), active && field.value() < field.max(), mouseX, mouseY);
        Rect box = fieldRect();
        UiDraw.sprite(g, UiSprites.FIELD, box);
        if (isFocused()) UiDraw.outline(g, box, skin.colour(UiSkin.FOCUS));
        String text = field.text();
        int colour = skin.colour(active ? UiSkin.BODY : UiSkin.MUTED);
        UiDraw.textIn(g, Component.literal(text), box.inset(3, 0), colour, UiDraw.Align.CENTRE);
        if (isFocused() && Util.getMillis() / 500 % 2 == 0) {
            int w = UiDraw.font().width(text);
            int cx = box.centreX() + (w + 1) / 2 + 1;
            int cy = box.y() + (box.height() - 9) / 2;
            g.fill(cx, cy, cx + 1, cy + 9, skin.colour(UiSkin.TITLE));
        }
        if (isHovered()) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("apoc_ui.number.range", field.min(), field.max()));
            if (limitReason != null && field.value() >= field.max()) lines.add(limitReason.copy().withColor(skin.tooltipColour(UiSkin.WARNING)));
            lines.add(Component.translatable("apoc_ui.number.hint").withColor(skin.tooltipColour(UiSkin.MUTED)));
            UiButton.showTooltip(lines);
        }
    }

    private void button(GuiGraphics g, Rect r, Component label, boolean enabled, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        boolean hover = enabled && r.contains(mouseX, mouseY);
        boolean pressed = hover && UiButton.leftButtonDown();
        UiDraw.sprite(g, !enabled ? UiSprites.BUTTON_DISABLED : pressed ? UiSprites.BUTTON_PRESSED : hover ? UiSprites.BUTTON_HOVER : UiSprites.BUTTON, r);
        int colour = skin.colour(!enabled ? UiSkin.BUTTON_TEXT_DISABLED : hover ? UiSkin.BUTTON_TEXT_HOVER : UiSkin.BUTTON_TEXT);
        UiDraw.textIn(g, label, r.moved(0, pressed ? skin.metric(UiSkin.PRESSED_DY) : 0), colour, UiDraw.Align.CENTRE);
    }

    // --- input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!active || !visible || button != 0 || !isMouseOver(x, y)) return false;
        if (minusRect().contains(x, y)) {
            press(-stepSize());
        } else if (plusRect().contains(x, y)) {
            press(stepSize());
        }
        return true;
    }

    private void press(long delta) {
        boolean changed = field.step(delta);
        if (changed) playDownSound(Minecraft.getInstance().getSoundManager());
        changed(changed);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!active || !isMouseOver(x, y) || scrollY == 0) return false;
        changed(field.step((long) Math.signum(scrollY) * stepSize()));
        return true;
    }

    @Override
    public void setFocused(boolean focused) {
        boolean was = isFocused();
        super.setFocused(focused);
        if (focused && !was) field.focus();
        if (!focused && was) field.commit();
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (!active || !isFocused()) return false;
        if (c < '0' || c > '9') return false;
        changed(field.type(c));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!active || !isFocused()) return false;
        switch (key) {
            case InputConstants.KEY_BACKSPACE -> changed(field.backspace());
            case InputConstants.KEY_UP -> changed(field.step(stepSize()));
            case InputConstants.KEY_DOWN -> changed(field.step(-stepSize()));
            case InputConstants.KEY_PAGEUP -> changed(field.step(10));
            case InputConstants.KEY_PAGEDOWN -> changed(field.step(-10));
            case InputConstants.KEY_HOME -> changed(field.set(field.min()));
            case InputConstants.KEY_END -> changed(field.set(field.max()));
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> field.commit();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.literal(field.text()));
    }
}
