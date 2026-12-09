package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A screen built from apoc-ui widgets: the skin's backdrop, tooltips drawn last in the skin's colours, drag and drop
 * between widgets ({@link #addDropTarget}), closes on Esc and on the inventory key (like a container screen), and does
 * not pause the game.
 *
 * <p>Lay it out in {@link #init()} from {@code width} and {@code height}: it runs again when the window or GUI scale
 * changes, after the widgets and drop targets were cleared. Keep the state (selection, scroll, typed amounts) in fields
 * so it survives. For a screen opened by a server menu use {@link UiMenuScreen}.
 *
 * <p>It draws in the default skin unless it names another ({@link #skin(ResourceLocation)}). A panel with a skin of its
 * own takes the widgets made and added inside {@link #building(Panel)} with it:
 *
 * <pre>{@code
 * Panel chart = addPanel(new Panel(right, title).skin(Skins.LEDGER));
 * try (UiSkin.Scope in = building(chart)) {
 *     addRenderableWidget(UiButton.close(chart, this::onClose));
 *     list = addRenderableWidget(new ScrollList<>(chart.content()));
 * }
 * }</pre>
 */
public abstract class UiScreen extends Screen implements UiHost {
    protected final UiLayer ui = new UiLayer();
    @Nullable
    private ResourceLocation skinId;
    /** The skin each widget, drawn thing and drop target was added in, if not the screen's. */
    private final Map<Object, ResourceLocation> skinOf = new IdentityHashMap<>();
    /** The skin of the {@link #building} scope open, if any. */
    @Nullable
    private ResourceLocation building;
    /** The skin changed after the layout was made: make it again before the next frame. */
    private boolean relayout;

    protected UiScreen(Component title) {
        super(title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    /**
     * Draws in skin {@code id}: null for the default, and an id no resource pack has falls back to the default (reported
     * once in the log). Set it in the constructor; set later, the layout is made again before the next frame.
     */
    public void skin(@Nullable ResourceLocation id) {
        if (Objects.equals(id, skinId)) return;
        skinId = id;
        if (minecraft != null) relayout = true;
    }

    @Nullable
    public ResourceLocation skinId() {
        return skinId;
    }

    @Override
    public UiSkin skin() {
        return UiSkin.of(skinId);
    }

    /**
     * Until the returned scope closes, what is made and added takes {@code panel}'s skin (if it names one): widgets
     * size themselves, draw and take input in it, and drop targets mark themselves in it. Use with try.
     */
    protected UiSkin.Scope building(Panel panel) {
        return building(panel.skinId());
    }

    /** As {@link #building(Panel)}, for skin {@code id} (null: the screen's). */
    protected UiSkin.Scope building(@Nullable ResourceLocation id) {
        ResourceLocation before = building;
        building = id;
        return UiSkin.use(id != null ? UiSkin.of(id) : skin(), () -> building = before);
    }

    /** Draws {@code panel} under the widgets added after it. */
    protected Panel addPanel(Panel panel) {
        return addRenderableOnly(panel);
    }

    protected <T extends DropTarget> T addDropTarget(T target) {
        return ui.addTarget(target, building);
    }

    /** Draws something that is neither a widget nor a panel, in the order added. */
    protected <T extends Renderable> T addDrawn(T renderable) {
        return addRenderableOnly(renderable);
    }

    @Override
    protected <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget) {
        return super.addRenderableWidget(inBuilding(widget));
    }

    @Override
    protected <T extends Renderable> T addRenderableOnly(T renderable) {
        return super.addRenderableOnly(inBuilding(renderable));
    }

    @Override
    protected <T extends GuiEventListener & NarratableEntry> T addWidget(T widget) {
        return super.addWidget(inBuilding(widget));
    }

    @Override
    protected void removeWidget(GuiEventListener widget) {
        super.removeWidget(widget);
        skinOf.remove(widget);
    }

    private <T> T inBuilding(T added) {
        if (building != null) skinOf.put(added, building);
        return added;
    }

    /** Sets the skin {@code child} was added in (the screen's if none, or for null) until the scope closes. */
    private UiSkin.Scope in(@Nullable Object child) {
        ResourceLocation id = child == null ? null : skinOf.get(child);
        return UiSkin.use(id != null ? UiSkin.of(id) : skin());
    }

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        skinOf.clear();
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
        if (relayout) {
            relayout = false;
            rebuildWidgets();
        }
        // Screen.render, each widget in its own skin.
        try (UiSkin.Scope screen = in(null)) {
            renderBackground(g, mouseX, mouseY, partialTick);
            for (Renderable r : renderables) {
                try (UiSkin.Scope in = in(r)) {
                    r.render(g, mouseX, mouseY, partialTick);
                }
            }
            ui.render(g, mouseX, mouseY);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && minecraft.level == null) renderPanorama(g, partialTick);
        g.fill(0, 0, width, height, UiSkin.get().colour(UiSkin.BACKDROP));
    }

    // Input goes to the widget under the mouse, or the focused one, in that widget's skin.

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (ui.mouseClicked(x, y, button)) return true;
        try (UiSkin.Scope in = in(getChildAt(x, y).orElse(null))) {
            return super.mouseClicked(x, y, button);
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (ui.mouseDragged(x, y, button)) return true;
        try (UiSkin.Scope in = in(getFocused())) {
            return super.mouseDragged(x, y, button, dx, dy);
        }
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (ui.mouseReleased(x, y, button)) {
            setDragging(false);
            return true;
        }
        try (UiSkin.Scope in = in(isDragging() ? getFocused() : getChildAt(x, y).orElse(null))) {
            return super.mouseReleased(x, y, button);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        try (UiSkin.Scope in = in(getChildAt(x, y).orElse(null))) {
            return super.mouseScrolled(x, y, scrollX, scrollY);
        }
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        try (UiSkin.Scope in = in(getFocused())) {
            return super.keyReleased(key, scanCode, modifiers);
        }
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        try (UiSkin.Scope in = in(getFocused())) {
            return super.charTyped(c, modifiers);
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (ui.keyPressed(key)) return true;
        try (UiSkin.Scope in = in(getFocused())) {
            if (super.keyPressed(key, scanCode, modifiers)) return true;
        }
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
