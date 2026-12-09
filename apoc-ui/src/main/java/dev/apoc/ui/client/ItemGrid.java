package dev.apoc.ui.client;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Item slots in a grid, read from a function each frame: the player's inventory ({@link #playerInventory}), a bin of
 * picked items, a single slot. It only shows items; it never moves them. Each cell has a slot number (by default its
 * index) that clicks, drags and tooltips report.
 *
 * <p>As a drag source ({@link #draggable}) a press and move drags the item ({@link UiDrag} with the slot number) to any
 * {@link DropTarget}; shift-click is {@link #onQuickMove}, a plain click {@link #onClick} (or, with no click action,
 * picks the item up to carry). As a drop target ({@link #acceptDrops}) it takes drags from elsewhere; register it with
 * {@link UiScreen#addDropTarget}.
 */
public class ItemGrid extends AbstractWidget implements DropTarget {
    /** Pixels between the main inventory and the hotbar in {@link #playerInventory}. */
    public static final int HOTBAR_GAP = 4;

    private final int columns;
    private final int rows;
    private IntFunction<ItemStack> items;
    private IntUnaryOperator slotOf = IntUnaryOperator.identity();
    private int gapAfterRow = -1;
    private int rowGap;
    private boolean draggable;
    @Nullable
    private IntConsumer onClick;
    @Nullable
    private IntConsumer onQuickMove;
    private IntPredicate dimmed = s -> false;
    private IntPredicate marked = s -> false;
    private IntFunction<List<Component>> extraTooltip = s -> List.of();
    @Nullable
    private Function<UiDrag, DropCheck> dropCheck;
    @Nullable
    private BiConsumer<UiDrag, Integer> onDrop;

    /** {@code columns × rows} cells; {@code items} gives the stack in each cell by its index (row by row). */
    public ItemGrid(int x, int y, int columns, int rows, IntFunction<ItemStack> items) {
        super(x, y, columns * UiSkin.get().slotSize(), rows * UiSkin.get().slotSize(), Component.empty());
        this.columns = columns;
        this.rows = rows;
        this.items = items;
    }

    /**
     * The player's 36 inventory slots as in the vanilla inventory: three rows of the main inventory, a gap, the
     * hotbar. Slot numbers are {@code Inventory} slots (9–35 the main rows, 0–8 the hotbar).
     */
    public static ItemGrid playerInventory(int x, int y, Inventory inventory) {
        return playerInventory(x, y, inventory::getItem);
    }

    /** The same layout over any 36 stacks numbered as an {@code Inventory}'s slots. */
    public static ItemGrid playerInventory(int x, int y, IntFunction<ItemStack> bySlot) {
        IntUnaryOperator slotOf = cell -> cell < 27 ? cell + 9 : cell - 27;
        ItemGrid grid = new ItemGrid(x, y, 9, 4, cell -> bySlot.apply(slotOf.applyAsInt(cell)));
        grid.slotOf = slotOf;
        grid.rowGap(2, HOTBAR_GAP);
        return grid;
    }

    /** Width of a grid {@code columns} wide in the current skin. */
    public static int width(int columns) {
        return columns * UiSkin.get().slotSize();
    }

    /** Height of {@link #playerInventory} in the current skin. */
    public static int inventoryHeight() {
        return 4 * UiSkin.get().slotSize() + HOTBAR_GAP;
    }

    /** Where the stacks come from, by cell. */
    public ItemGrid items(IntFunction<ItemStack> items) {
        this.items = items;
        return this;
    }

    /** The slot number each cell reports (cell index by default). */
    public ItemGrid slots(IntUnaryOperator slotOfCell) {
        this.slotOf = slotOfCell;
        return this;
    }

    /** Leaves {@code gap} pixels after row {@code row} (0-based). */
    public ItemGrid rowGap(int row, int gap) {
        gapAfterRow = row;
        rowGap = Math.max(0, gap);
        setHeight(rows * UiSkin.get().slotSize() + rowGap);
        return this;
    }

    public ItemGrid draggable(boolean draggable) {
        this.draggable = draggable;
        return this;
    }

    /** A click (press and let go without moving) on a slot with an item. */
    public ItemGrid onClick(@Nullable IntConsumer slotListener) {
        onClick = slotListener;
        return this;
    }

    /** A shift-click on a slot with an item. */
    public ItemGrid onQuickMove(@Nullable IntConsumer slotListener) {
        onQuickMove = slotListener;
        return this;
    }

    /** Slots shown greyed out (already picked, not allowed, …). */
    public ItemGrid dimmed(IntPredicate slots) {
        dimmed = slots;
        return this;
    }

    /** Slots outlined in the focus colour (picked). */
    public ItemGrid marked(IntPredicate slots) {
        marked = slots;
        return this;
    }

    /** Lines added under a slot's item tooltip (a price, why it is greyed out). */
    public ItemGrid extraTooltip(IntFunction<List<Component>> lines) {
        extraTooltip = lines;
        return this;
    }

    /**
     * Makes it a drop target: {@code check} answers each drag, {@code drop} gets an accepted one and the slot number
     * under the cursor ({@code -1} between cells).
     */
    public ItemGrid acceptDrops(Function<UiDrag, DropCheck> check, BiConsumer<UiDrag, Integer> drop) {
        dropCheck = check;
        onDrop = drop;
        return this;
    }

    public int cells() {
        return columns * rows;
    }

    public int slotOf(int cell) {
        return slotOf.applyAsInt(cell);
    }

    public ItemStack stackAt(int cell) {
        ItemStack s = items.apply(cell);
        return s == null ? ItemStack.EMPTY : s;
    }

    public Rect cellRect(int cell) {
        int size = UiSkin.get().slotSize();
        int row = cell / columns, col = cell % columns;
        int y = getY() + row * size + (gapAfterRow >= 0 && row > gapAfterRow ? rowGap : 0);
        return new Rect(getX() + col * size, y, size, size);
    }

    /** The cell under x,y, or -1. */
    public int cellAt(double x, double y) {
        if (!isMouseOver(x, y)) return -1;
        for (int i = 0; i < cells(); i++) if (cellRect(i).contains(x, y)) return i;
        return -1;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        UiLayer ui = UiLayer.current();
        UiDrag drag = ui != null ? ui.drag() : null;
        int hovered = isHovered() ? cellAt(mouseX, mouseY) : -1;
        for (int i = 0; i < cells(); i++) {
            Rect r = cellRect(i);
            int slot = slotOf(i);
            ItemStack stack = stackAt(i);
            boolean lifted = drag != null && drag.source() == this && drag.slot() == slot;
            UiDraw.sprite(g, i == hovered && drag == null ? UiSprites.SLOT_HOVER : UiSprites.SLOT, r);
            int ix = r.x() + (r.width() - 16) / 2, iy = r.y() + (r.height() - 16) / 2;
            if (!stack.isEmpty()) {
                g.renderItem(stack, ix, iy);
                g.renderItemDecorations(UiDraw.font(), stack, ix, iy);
            }
            if (lifted || dimmed.test(slot)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                UiDraw.fill(g, r.inset(1), skin.colour(UiSkin.SLOT_DIM));
                g.pose().popPose();
            }
            if (marked.test(slot)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                UiDraw.outline(g, r.inset(1), skin.colour(UiSkin.FOCUS));
                g.pose().popPose();
            }
        }
        if (hovered >= 0 && ui != null && drag == null) {
            ItemStack stack = stackAt(hovered);
            List<Component> extra = extraTooltip.apply(slotOf(hovered));
            if (!stack.isEmpty()) ui.itemTooltip(stack, extra);
            else if (!extra.isEmpty()) ui.tooltip(extra);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!active || !visible || button != 0) return false;
        int cell = cellAt(x, y);
        if (cell < 0) return false;
        int slot = slotOf(cell);
        ItemStack stack = stackAt(cell);
        if (stack.isEmpty()) return true;
        if (Screen.hasShiftDown() && onQuickMove != null) {
            onQuickMove.accept(slot);
            return true;
        }
        UiLayer ui = UiLayer.current();
        if (draggable && ui != null) {
            IntConsumer click = onClick;
            ui.press(new UiDrag(stack.copy(), slot, this), x, y, click == null ? null : () -> click.accept(slot));
            return true;
        }
        if (onClick != null) onClick.accept(slot);
        return true;
    }

    // --- as a drop target

    @Override
    public boolean isDropOver(double x, double y) {
        return dropCheck != null && visible && isMouseOver(x, y);
    }

    @Override
    public DropCheck checkDrop(UiDrag drag) {
        return dropCheck == null ? DropCheck.IGNORE : dropCheck.apply(drag);
    }

    @Override
    public void acceptDrop(UiDrag drag, double x, double y) {
        if (onDrop == null) return;
        int cell = cellAt(x, y);
        onDrop.accept(drag, cell < 0 ? -1 : slotOf(cell));
    }

    @Override
    public Rect dropBounds() {
        return new Rect(getX(), getY(), getWidth(), getHeight());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
