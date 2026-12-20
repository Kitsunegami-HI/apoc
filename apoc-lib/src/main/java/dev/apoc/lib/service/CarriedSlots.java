package dev.apoc.lib.service;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The slots of the rig and the backpack a player wears, in another mod's menu after its own slots: apoc-gear's own,
 * through {@link GearQuery#carrierSlot}, so they hold and take as on the inventory screen. Every such menu has
 * {@link GearQuery#MAX_RIG} and {@link GearQuery#MAX_BACKPACK} of them, on both sides alike; those past what is worn are
 * out of use. A slot screen draws them in a column right of the menu's own slots: the rig's four to a row, the
 * backpack's nine to a row under them, each under its name ({@link #RIG_NAME}, {@link #BACKPACK_NAME}); only what is
 * worn as the menu is made takes room there. Without apoc-gear, or with nothing worn, there is no column. Raid's search
 * screen and secure box have them, ark's warehouse and delivery machine, and trade's merchants and recyclers (which draw
 * them their own way). Lib 1.39.0.
 */
public final class CarriedSlots {
    private static final int SLOT = 18, LABEL = 11, GAP = 4, RIG_COLUMNS = 4, PACK_COLUMNS = 9;
    /** Between the menu's own slots and the column. */
    public static final int COLUMN_GAP = 8;
    /** The names over the rig's slots and the backpack's. */
    public static final Component RIG_NAME = Component.translatable("apoc.carried.rig"), BACKPACK_NAME = Component.translatable("apoc.carried.backpack");

    /** The menu's index of the first rig slot, of the first backpack slot, and past the last. */
    public final int rig, pack, end;
    /** How many of the rig's slots are in use, and of the backpack's, as the menu was made. */
    public final int rigCells, packCells;
    /** Where the column is (from the menu's left) and how wide; 0 wide for none. */
    public final int x, width;
    /** How high the column is. */
    public final int height;
    /** Where the rig's and the backpack's names are, -1 for none. */
    public final int rigLabelY, packLabelY;

    private CarriedSlots(int rig, int x, int rigCells, int packCells) {
        this.rig = rig;
        this.pack = rig + GearQuery.MAX_RIG;
        this.end = pack + GearQuery.MAX_BACKPACK;
        this.rigCells = rigCells;
        this.packCells = packCells;
        this.x = x;
        int y = 0;
        rigLabelY = rigCells > 0 ? y : -1;
        if (rigCells > 0) y += LABEL + rows(rigCells, RIG_COLUMNS) * SLOT + GAP;
        packLabelY = packCells > 0 ? y : -1;
        if (packCells > 0) y += LABEL + rows(packCells, PACK_COLUMNS) * SLOT;
        height = packCells > 0 ? y : Math.max(0, y - GAP);
        width = packCells > 0 ? PACK_COLUMNS * SLOT : rigCells > 0 ? RIG_COLUMNS * SLOT : 0;
    }

    private static int rows(int cells, int columns) {
        return (cells + columns - 1) / columns;
    }

    /**
     * Adds {@code wearer}'s to a menu through {@code add} (its {@code addSlot}), the first of them its slot {@code first},
     * the column right of its own slots, which are {@code ownWidth} wide. {@code gear} is {@link GearQuery#get()}, or a
     * GameTest's stand-in for it.
     */
    public static CarriedSlots add(GearQuery gear, Player wearer, int first, int ownWidth, UnaryOperator<Slot> add) {
        int rigCells = inUse(gear, wearer, GearQuery.RIG, GearQuery.MAX_RIG), packCells = inUse(gear, wearer, GearQuery.BACKPACK, GearQuery.MAX_BACKPACK);
        CarriedSlots carried = new CarriedSlots(first, ownWidth + COLUMN_GAP, rigCells, packCells);
        int rigTop = Math.max(0, carried.rigLabelY) + LABEL, packTop = Math.max(0, carried.packLabelY) + LABEL;
        for (int i = 0; i < GearQuery.MAX_RIG; i++) {
            add.apply(gear.carrierSlot(wearer, GearQuery.RIG, i, carried.x + i % RIG_COLUMNS * SLOT + 1, rigTop + i / RIG_COLUMNS * SLOT + 1));
        }
        for (int i = 0; i < GearQuery.MAX_BACKPACK; i++) {
            add.apply(gear.carrierSlot(wearer, GearQuery.BACKPACK, i, carried.x + i % PACK_COLUMNS * SLOT + 1, packTop + i / PACK_COLUMNS * SLOT + 1));
        }
        return carried;
    }

    /** How many of the {@code carrier}'s slots are in use now: those of what is worn, from the first. */
    private static int inUse(GearQuery gear, Player wearer, int carrier, int max) {
        int n = 0;
        while (n < max && gear.carrierSlot(wearer, carrier, n, 0, 0).isActive()) n++;
        return n;
    }

    /** How wide a menu {@code ownWidth} wide is with the column. */
    public int menuWidth(int ownWidth) {
        return width > 0 ? x + width : ownWidth;
    }

    /**
     * Moves {@code stack} into the player's side of a menu ({@code slots}) as a pickup would: first topping up stacks of
     * the same thing, in the inventory's slots ({@code inventory}, in that order), then the rig's, then the backpack's;
     * then into the first empty slot, in the same order. {@code into} moves it into the one slot it is given (the menu's
     * {@code moveItemStackTo} over that slot). Whether any of it moved.
     */
    public boolean moveIn(ItemStack stack, List<Slot> slots, IntStream inventory, IntPredicate into) {
        int[] order = IntStream.concat(inventory, IntStream.range(rig, end)).toArray();
        boolean moved = false;
        if (stack.isStackable()) {
            for (int i : order) {
                if (stack.isEmpty()) break;
                ItemStack there = slots.get(i).getItem();
                if (!there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack)) moved |= into.test(i);
            }
        }
        for (int i : order) {
            if (stack.isEmpty()) break;
            if (!slots.get(i).hasItem()) moved |= into.test(i);
        }
        return moved;
    }

    /** Whether menu slot {@code index} is one of these. */
    public boolean has(int index) {
        return index >= rig && index < end;
    }
}
