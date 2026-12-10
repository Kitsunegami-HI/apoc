package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A screen built from apoc-ui widgets: the skin's backdrop, tooltips drawn last in the skin's colours, drag and drop
 * between widgets ({@link #addDropTarget}), closes on Esc and on the inventory key (like a container screen), and does
 * not pause the game.
 *
 * <p>Lay it out in {@link #init()} from {@code width} and {@code height}: it runs again when the window or GUI scale
 * changes, after the widgets and drop targets were cleared. Keep the state (selection, scroll, typed amounts) in fields
 * so it survives. For a screen opened by a server menu use {@link UiMenuScreen}.
 */
public abstract class UiScreen extends Screen implements UiHost {
    protected final UiLayer ui = new UiLayer();

    protected UiScreen(Component title) {
        super(title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    /** Draws {@code panel} under the widgets added after it. */
    protected Panel addPanel(Panel panel) {
        return addRenderableOnly(panel);
    }

    protected <T extends DropTarget> T addDropTarget(T target) {
        return ui.addTarget(target);
    }

    /** Draws something that is neither a widget nor a panel, in the order added. */
    protected <T extends Renderable> T addDrawn(T renderable) {
        return addRenderableOnly(renderable);
    }

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        ui.clearTargets();
        ui.cancelDrag();
    }

    /** Whether the inventory key closes it, as it does a container screen. */
    protected boolean closesOnInventoryKey() {
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ui.render(g, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && minecraft.level == null) renderPanorama(g, partialTick);
        g.fill(0, 0, width, height, UiSkin.get().colour(UiSkin.BACKDROP));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (ui.mouseClicked(x, y, button)) return true;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (ui.mouseDragged(x, y, button)) return true;
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (ui.mouseReleased(x, y, button)) {
            setDragging(false);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (ui.keyPressed(key)) return true;
        if (super.keyPressed(key, scanCode, modifiers)) return true;
        if (closesOnInventoryKey() && minecraft != null && !typing()
                && minecraft.options.keyInventory.isActiveAndMatches(InputConstants.getKey(key, scanCode))) {
            onClose();
            return true;
        }
        return false;
    }

    /** Whether a text field has the keyboard, so letters are text rather than key bindings. */
    protected boolean typing() {
        return getFocused() instanceof EditBox || getFocused() instanceof NumberInput;
    }
}
