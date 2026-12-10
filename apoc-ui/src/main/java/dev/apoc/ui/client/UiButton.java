package dev.apoc.ui.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * A button in the skin (normal, hovered, pressed, disabled): a label and/or an icon, and when it cannot be pressed a
 * reason shown on hover ({@link #disable}). A label too long for it is cut and shown whole on hover. Make it
 * {@link UiSkin#buttonHeight()} tall to match the sprites.
 */
public class UiButton extends AbstractButton {
    private enum Kind {
        NORMAL, CLOSE
    }

    private final Consumer<UiButton> onPress;
    private Kind kind = Kind.NORMAL;
    private UiIcon icon = UiIcon.NONE;
    private List<Component> tooltip = List.of();
    @Nullable
    private Component disabledReason;

    public UiButton(int x, int y, int width, int height, Component label, Consumer<UiButton> onPress) {
        super(x, y, width, height, label);
        this.onPress = onPress;
    }

    public UiButton(Rect r, Component label, Consumer<UiButton> onPress) {
        this(r.x(), r.y(), r.width(), r.height(), label, onPress);
    }

    /** The close button for a panel's title bar. */
    public static UiButton close(Panel panel, Runnable onClose) {
        UiButton b = new UiButton(panel.closeRect(), Component.translatable("apoc_ui.close"), x -> onClose.run());
        b.kind = Kind.CLOSE;
        return b;
    }

    public UiButton icon(UiIcon icon) {
        this.icon = icon;
        return this;
    }

    public UiButton tooltip(Component... lines) {
        this.tooltip = List.of(lines);
        return this;
    }

    /** Greys it out; hovering says why. */
    public UiButton disable(Component reason) {
        this.active = false;
        this.disabledReason = reason;
        return this;
    }

    public UiButton enable() {
        this.active = true;
        this.disabledReason = null;
        return this;
    }

    /** Enabled, or disabled for {@code reason} if it is not null. */
    public UiButton enabledUnless(@Nullable Component reason) {
        return reason == null ? enable() : disable(reason);
    }

    @Nullable
    public Component disabledReason() {
        return disabledReason;
    }

    @Override
    public void onPress() {
        onPress.accept(this);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        Rect r = new Rect(getX(), getY(), getWidth(), getHeight());
        boolean lit = active && (isHovered() || isFocused());
        boolean pressed = active && isHovered() && leftButtonDown();
        if (kind == Kind.CLOSE) {
            UiDraw.sprite(g, pressed ? UiSprites.CLOSE_PRESSED : lit ? UiSprites.CLOSE_HOVER : UiSprites.CLOSE, r);
            if (isHovered()) showTooltip(List.of(getMessage()));
            return;
        }
        ResourceLocation sprite = !active ? UiSprites.BUTTON_DISABLED
                : pressed ? UiSprites.BUTTON_PRESSED : lit ? UiSprites.BUTTON_HOVER : UiSprites.BUTTON;
        UiDraw.sprite(g, sprite, r);
        int colour = skin.colour(!active ? UiSkin.BUTTON_TEXT_DISABLED : lit ? UiSkin.BUTTON_TEXT_HOVER : UiSkin.BUTTON_TEXT);

        Rect inner = r.inset(4, 0).moved(0, pressed ? skin.metric(UiSkin.PRESSED_DY) : 0);
        boolean cut = false;
        boolean hasLabel = !getMessage().getString().isEmpty();
        if (!icon.isNone()) {
            int textWidth = hasLabel ? Math.min(UiDraw.font().width(getMessage()), inner.width() - UiIcon.SIZE - skin.metric(UiSkin.ICON_GAP)) : 0;
            int total = UiIcon.SIZE + (hasLabel ? skin.metric(UiSkin.ICON_GAP) + textWidth : 0);
            int x = inner.x() + Math.max(0, (inner.width() - total) / 2);
            icon.render(g, x, r.y() + (r.height() - UiIcon.SIZE) / 2);
            if (hasLabel) {
                Rect text = new Rect(x + UiIcon.SIZE + skin.metric(UiSkin.ICON_GAP), r.y(), inner.right() - x - UiIcon.SIZE - skin.metric(UiSkin.ICON_GAP), r.height());
                cut = UiDraw.textIn(g, getMessage(), text, colour);
            }
        } else if (hasLabel) {
            cut = UiDraw.textIn(g, getMessage(), inner, colour, UiDraw.Align.CENTRE);
        }

        if (isHovered()) {
            List<Component> lines = new ArrayList<>();
            if (cut) lines.add(getMessage());
            lines.addAll(tooltip);
            if (disabledReason != null) lines.add(disabledReason.copy().withColor(skin.tooltipColour(UiSkin.NEGATIVE)));
            showTooltip(lines);
        }
    }

    /** Whether the left mouse button is held (a button under it shows pressed). */
    static boolean leftButtonDown() {
        Minecraft mc = Minecraft.getInstance();
        return GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    static void showTooltip(List<Component> lines) {
        UiLayer ui = UiLayer.current();
        if (ui != null && !lines.isEmpty()) ui.tooltip(lines);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
