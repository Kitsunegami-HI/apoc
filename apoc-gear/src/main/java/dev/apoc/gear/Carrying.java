package dev.apoc.gear;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What is picked up or given to a player and does not fit the inventory's open slots goes on into the rig they wear,
 * then the backpack ({@code InventoryMixin}): stacks of the same thing anywhere are topped up first, the inventory's and
 * then the rig's and the backpack's, and then the first empty slot, the inventory's, the rig's, the backpack's. What
 * holds things goes into neither ({@link CarrierInventory}). On the server.
 */
public final class Carrying {
    private Carrying() {}

    /** The rig and the backpack {@code player} wears, in that order, without the one not worn. */
    private static CarrierInventory[] worn(Player player) {
        Gear gear = Gear.of(player);
        CarrierInventory rig = gear.carrier(Carrier.Kind.RIG), backpack = gear.carrier(Carrier.Kind.BACKPACK);
        if (rig == null) return backpack == null ? new CarrierInventory[0] : new CarrierInventory[] {backpack};
        return backpack == null ? new CarrierInventory[] {rig} : new CarrierInventory[] {rig, backpack};
    }

    /** Tops up what is of the same thing in the rig, then the backpack, from {@code stack}; whether any of it went. */
    public static boolean topUp(Player player, ItemStack stack) {
        if (stack.isEmpty() || !stack.isStackable()) return false;
        boolean moved = false;
        for (CarrierInventory inside : worn(player)) {
            for (int i = 0; i < inside.getSlots() && !stack.isEmpty(); i++) {
                ItemStack there = inside.getStackInSlot(i);
                if (!there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack)) moved |= into(inside, i, stack);
            }
        }
        return moved;
    }

    /** Puts {@code stack} into the first empty slots of the rig, then the backpack; whether any of it went. */
    public static boolean fill(Player player, ItemStack stack) {
        boolean moved = false;
        for (CarrierInventory inside : worn(player)) {
            for (int i = 0; i < inside.getSlots() && !stack.isEmpty(); i++) {
                if (inside.getStackInSlot(i).isEmpty()) moved |= into(inside, i, stack);
            }
        }
        return moved;
    }

    /** As much of {@code stack} as slot {@code i} takes; the handler keeps the stack it is given, so a copy. */
    private static boolean into(CarrierInventory inside, int i, ItemStack stack) {
        int left = inside.insertItem(i, stack.copy(), false).getCount();
        if (left == stack.getCount()) return false;
        stack.setCount(left);
        return true;
    }
}
