package dev.apoc.ui.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What a screen of apoc-ui widgets shares above them: drag and drop between widgets, and tooltips drawn last (over
 * everything) in the skin's colours (the skin in effect where the tooltip was asked for). {@link UiScreen} owns one and passes it its mouse and key events first; a screen
 * that cannot extend it implements {@link UiHost} and does the same.
 *
 * <p>A drag starts when a source ({@link ItemGrid}) is pressed and the mouse moves a few pixels, and ends where the
 * button is let go. A press let go without moving either does the source's click action or, if it has none, picks the
 * item up to carry: then the next click drops it (a right click or Esc puts it back). Both suit a mouse and a trackpad.
 */
public final class UiLayer {
    /** How far (GUI pixels) a press must move to become a drag. */
    static final double DRAG_SLOP = 3;

    private final List<DropTarget> targets = new ArrayList<>();
    /** The skin each target was added in, if not the screen's. */
    private final Map<DropTarget, ResourceLocation> targetSkins = new IdentityHashMap<>();
    @Nullable
    private UiDrag pressed;
    @Nullable
    private Runnable pressClick;
    private double pressX, pressY;
    @Nullable
    private UiDrag drag;
    private boolean carried;
    /** Each target's answer to the current drag, asked once per frame. */
    private final Map<DropTarget, DropCheck> checks = new IdentityHashMap<>();

    @Nullable
    private List<Component> tooltip;
    private ItemStack tooltipStack = ItemStack.EMPTY;
    /** The skin in effect where the tooltip was asked for: it is drawn in it. */
    private UiSkin tooltipSkin = UiSkin.byDefault();

    /** The layer of the screen showing now, if it is an apoc-ui screen. */
    @Nullable
    public static UiLayer current() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof UiHost host ? host.ui() : null;
    }

    // --- drop targets

    public <T extends DropTarget> T addTarget(T target) {
        return addTarget(target, null);
    }

    /** A target that marks itself in skin {@code skin} (null: the screen's). */
    public <T extends DropTarget> T addTarget(T target, @Nullable ResourceLocation skin) {
        targets.add(target);
        if (skin != null) targetSkins.put(target, skin);
        return target;
    }

    public void removeTarget(DropTarget target) {
        targets.remove(target);
        targetSkins.remove(target);
    }

    public void clearTargets() {
        targets.clear();
        targetSkins.clear();
    }

    public List<DropTarget> targets() {
        return List.copyOf(targets);
    }

    // --- dragging

    /**
     * A source was pressed at x,y on something it can drag. {@code onClick} is what a press let go without moving does;
     * null to pick the item up and carry it instead.
     */
    public void press(UiDrag what, double x, double y, @Nullable Runnable onClick) {
        if (drag != null) return;
        pressed = what;
        pressClick = onClick;
        pressX = x;
        pressY = y;
    }

    @Nullable
    public UiDrag drag() {
        return drag;
    }

    public boolean isDragging() {
        return drag != null;
    }

    /** Whether the drag is a carried item (picked up by a click) rather than a held button. */
    public boolean isCarrying() {
        return drag != null && carried;
    }

    /** Ends any drag without dropping; the item never left its place. */
    public void cancelDrag() {
        drag = null;
        pressed = null;
        pressClick = null;
        carried = false;
        checks.clear();
    }

    /** The target under x,y that the drag concerns (topmost: the last added), or null. */
    @Nullable
    public DropTarget targetAt(double x, double y) {
        if (drag == null) return null;
        for (int i = targets.size() - 1; i >= 0; i--) {
            DropTarget t = targets.get(i);
            if (t.isDropOver(x, y) && !check(t).ignored()) return t;
        }
        return null;
    }

    /** The current drag's answer from {@code target} (asked once per frame). */
    public DropCheck check(DropTarget target) {
        if (drag == null) return DropCheck.IGNORE;
        return checks.computeIfAbsent(target, t -> t.checkDrop(drag));
    }

    /** Ends the drag at x,y: the target there gets it if it accepts it. Returns whether one did. */
    boolean drop(double x, double y) {
        UiDrag what = drag;
        DropTarget target = targetAt(x, y);
        boolean taken = target != null && check(target).accepted();
        cancelDrag();
        if (taken) target.acceptDrop(what, x, y);
        return taken;
    }

    // --- events, before the widgets get them; each returns whether it used the event

    public boolean mouseClicked(double x, double y, int button) {
        if (drag == null || !carried) return false;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) drop(x, y);
        else cancelDrag();
        return true;
    }

    public boolean mouseDragged(double x, double y, int button) {
        if (drag != null) return true;
        if (pressed == null || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (Math.abs(x - pressX) < DRAG_SLOP && Math.abs(y - pressY) < DRAG_SLOP) return true;
        drag = pressed;
        carried = false;
        pressed = null;
        pressClick = null;
        checks.clear();
        return true;
    }

    public boolean mouseReleased(double x, double y, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (drag != null && !carried) {
            drop(x, y);
            return true;
        }
        if (pressed != null) {
            Runnable click = pressClick;
            UiDrag what = pressed;
            pressed = null;
            pressClick = null;
            if (click != null) click.run();
            else {
                drag = what;
                carried = true;
                checks.clear();
            }
            return true;
        }
        return false;
    }

    public boolean keyPressed(int key) {
        if (drag == null || key != InputConstants.KEY_ESCAPE) return false;
        cancelDrag();
        return true;
    }

    // --- tooltips

    /**
     * Shows {@code lines} as this frame's tooltip, over everything (the last call in a frame wins). Lines without a
     * colour of their own take the skin's: the first {@code text.tooltip_title} if there are several, the rest
     * {@code text.body}, as the skin has them in tooltips. For a line in another of the skin's colours use
     * {@link UiSkin#tooltipColour}.
     */
    public void tooltip(List<Component> lines) {
        if (lines.isEmpty()) return;
        UiSkin skin = UiSkin.get();
        List<Component> styled = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            if (line.getStyle().getColor() == null) {
                line = line.copy().withColor(skin.tooltipColour(i == 0 && lines.size() > 1 ? UiSkin.TOOLTIP_TITLE : UiSkin.BODY));
            }
            styled.add(line);
        }
        tooltip = styled;
        tooltipStack = ItemStack.EMPTY;
        tooltipSkin = skin;
    }

    public void tooltip(Component line) {
        tooltip(List.of(line));
    }

    /** An item's own tooltip (with other mods' additions) and then {@code extra}. */
    public void itemTooltip(ItemStack stack, List<Component> extra) {
        if (stack.isEmpty()) {
            tooltip(extra);
            return;
        }
        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), stack));
        lines.addAll(extra);
        tooltip = lines;
        tooltipStack = stack;
        tooltipSkin = UiSkin.get();
    }

    // --- drawing, after the widgets

    /** Draws the drag (targets' marks, the item under the cursor, a refusal's reason) and the tooltip. */
    public void render(GuiGraphics g, int mouseX, int mouseY) {
        if (drag != null) {
            checks.clear();
            DropTarget over = targetAt(mouseX, mouseY);
            for (DropTarget t : targets) {
                DropCheck c = check(t);
                if (c.ignored()) continue;
                try (UiSkin.Scope in = UiSkin.use(skinOf(t))) {
                    t.renderDropState(g, c, t == over);
                }
            }
            g.pose().pushPose();
            g.pose().translate(0, 0, 232);
            g.renderItem(drag.stack(), mouseX - 8, mouseY - 8);
            g.renderItemDecorations(UiDraw.font(), drag.stack(), mouseX - 8, mouseY - 8);
            g.pose().popPose();
            // While dragging, only the target's refusal speaks.
            tooltip = null;
            tooltipStack = ItemStack.EMPTY;
            if (over != null && check(over).denied()) {
                tooltipSkin = skinOf(over);
                tooltip = List.of(check(over).reason().copy().withColor(tooltipSkin.tooltipColour(UiSkin.NEGATIVE)));
            } else if (over == null && carried) {
                tooltipSkin = UiSkin.get();
                tooltip = List.of(Component.translatable("apoc_ui.drag.carrying").withColor(tooltipSkin.tooltipColour(UiSkin.MUTED)));
            }
        }
        if (tooltip != null) {
            try (UiSkin.Scope in = UiSkin.use(tooltipSkin)) {
                if (tooltipStack.isEmpty()) g.renderComponentTooltip(UiDraw.font(), tooltip, mouseX, mouseY);
                else g.renderTooltip(UiDraw.font(), tooltip, tooltipStack.getTooltipImage(), tooltipStack, mouseX, mouseY);
            }
        }
        tooltip = null;
        tooltipStack = ItemStack.EMPTY;
    }

    /** The skin {@code target} marks itself in. */
    private UiSkin skinOf(DropTarget target) {
        ResourceLocation id = targetSkins.get(target);
        return id != null ? UiSkin.of(id) : UiSkin.get();
    }
}
