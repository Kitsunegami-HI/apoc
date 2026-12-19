package dev.apoc.trade.client;

import dev.apoc.lib.service.CarriedSlots;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The player's slots in a trade screen that picks from them (to sell, to recycle): the inventory's, and the rig's and
 * the backpack's they wear as the menu opened, as many cells as each has ({@link PointMenu#carried}), laid out as
 * {@link PlayerStrip} says: in a row along the bottom, or the rig and the backpack in a column right of the screen. Each
 * cell reports its slot's number as {@link PlayerSlots} has it, and shows what the menu's slot of that number holds, so
 * the three act alike.
 */
final class PlayerGrids {
    private static final Component INVENTORY = Component.translatable("container.inventory");

    private final PointMenu<?> menu;
    private final PlayerStrip strip;
    private final int rigCells, packCells;
    /** Where the bottom part's top left is, and the column's (in a row, the bottom part's too). */
    private int x, y, columnX, columnY;

    /** {@code room}: how wide the screen's part for them is. */
    PlayerGrids(PointMenu<?> menu, int room) {
        this.menu = menu;
        CarriedSlots carried = menu.carried();
        rigCells = carried.rigCells;
        packCells = carried.packCells;
        UiSkin skin = UiSkin.get();
        strip = PlayerStrip.of(rigCells, packCells, room, skin.slotSize(), ItemGrid.inventoryHeight(), skin.gap());
    }

    /** Whether a rig or a backpack is shown: in a row beside the inventory, or in a column. */
    boolean carriers() {
        return strip.named() || strip.column();
    }

    /** Whether the rig and the backpack are in a column right of the screen ({@link #columnWidth} wide). */
    boolean column() {
        return strip.column();
    }

    /** How wide and how high the bottom part is: the inventory's grid, with the rig's and the backpack's in a row. */
    int width() {
        return strip.width();
    }

    int height() {
        return strip.height();
    }

    int columnWidth() {
        return strip.columnWidth();
    }

    /** What the player's slot {@code slot} holds, on this side. */
    ItemStack stack(int slot) {
        return slot >= 0 && slot < PlayerSlots.COUNT ? menu.getSlot(slot).getItem() : ItemStack.EMPTY;
    }

    /**
     * The grids, for the screen to set up alike and add: the bottom part's top left at {@code x, y}, the column's (if
     * there is one) at {@code columnX, columnY}.
     */
    List<ItemGrid> place(int x, int y, int columnX, int columnY) {
        this.x = x;
        this.y = y;
        this.columnX = strip.column() ? columnX : x;
        this.columnY = strip.column() ? columnY : y;
        List<ItemGrid> grids = new ArrayList<>();
        grids.add(ItemGrid.playerInventory(x, y + (strip.named() ? PlayerStrip.NAME : 0), this::stack));
        cells(grids, this.columnX + strip.rigX(), this.columnY + strip.rigY(), strip.rigColumns(), rigCells, PlayerSlots.RIG);
        cells(grids, this.columnX + strip.packX(), this.columnY + strip.packY(), strip.packColumns(), packCells, PlayerSlots.BACKPACK);
        return grids;
    }

    /** {@code cells} slots from {@code first}, {@code columns} to a row: the full rows, then what is left in one row. */
    private void cells(List<ItemGrid> grids, int left, int top, int columns, int cells, int first) {
        if (columns <= 0 || cells <= 0) return;
        int full = cells / columns, rest = cells % columns, size = UiSkin.get().slotSize();
        if (full > 0) grids.add(grid(left, top, columns, full, first));
        if (rest > 0) grids.add(grid(left, top + full * size, rest, 1, first + full * columns));
    }

    private ItemGrid grid(int left, int top, int columns, int rows, int first) {
        IntFunction<ItemStack> stacks = cell -> stack(first + cell);
        return new ItemGrid(left, top, columns, rows, stacks).slots(cell -> first + cell);
    }

    /** The grids' names, over each, once placed; none with the inventory's alone. */
    void drawNames(GuiGraphics g) {
        int colour = UiSkin.get().colour(UiSkin.HEADER), size = UiSkin.get().slotSize();
        if (strip.named()) UiDraw.textIn(g, INVENTORY, new Rect(x, y, ItemGrid.width(9), PlayerStrip.NAME), colour);
        if (strip.rigColumns() > 0) {
            UiDraw.textIn(g, CarriedSlots.RIG_NAME, new Rect(columnX + strip.rigX(), columnY + strip.rigY() - PlayerStrip.NAME,
                    strip.rigColumns() * size, PlayerStrip.NAME), colour);
        }
        if (strip.packColumns() > 0) {
            UiDraw.textIn(g, CarriedSlots.BACKPACK_NAME, new Rect(columnX + strip.packX(), columnY + strip.packY() - PlayerStrip.NAME,
                    strip.packColumns() * size, PlayerStrip.NAME), colour);
        }
    }
}
