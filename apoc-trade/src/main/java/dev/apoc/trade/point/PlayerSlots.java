package dev.apoc.trade.point;

import dev.apoc.lib.service.GearQuery;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The slots of a player's that a trade screen picks from to sell or recycle, by number, the same as the trade menus'
 * slots ({@link PointMenu}): the inventory's 36 (0–35, as in {@code Inventory}), then the rig's
 * {@link GearQuery#MAX_RIG} (from {@link #RIG}) and the backpack's {@link GearQuery#MAX_BACKPACK} (from
 * {@link #BACKPACK}) the player wears, through apoc-gear ({@link GearQuery#carrierSlot}). Those past what is worn, and
 * all of them without apoc-gear, are empty and give nothing.
 */
public final class PlayerSlots {
    public static final int RIG = PointMenu.INVENTORY_SLOTS, BACKPACK = RIG + GearQuery.MAX_RIG, COUNT = BACKPACK + GearQuery.MAX_BACKPACK;

    private PlayerSlots() {}

    /** The rig's or the backpack's slot {@code slot} (from {@link #RIG}) of {@code player}'s. */
    private static Slot carried(Player player, int slot) {
        return slot < BACKPACK ? GearQuery.get().carrierSlot(player, GearQuery.RIG, slot - RIG, 0, 0)
                : GearQuery.get().carrierSlot(player, GearQuery.BACKPACK, slot - BACKPACK, 0, 0);
    }

    /** What {@code player}'s slot {@code slot} holds; the stack itself, not a copy. */
    public static ItemStack get(Player player, int slot) {
        if (slot < 0 || slot >= COUNT) return ItemStack.EMPTY;
        return slot < RIG ? player.getInventory().getItem(slot) : carried(player, slot).getItem();
    }

    /** Takes {@code count} out of {@code player}'s slot {@code slot}. */
    public static void remove(Player player, int slot, int count) {
        if (slot < 0 || slot >= COUNT || count <= 0) return;
        if (slot < RIG) {
            player.getInventory().removeItem(slot, count);
            return;
        }
        Slot carried = carried(player, slot);
        carried.remove(count);
        carried.setChanged();
    }

    /** Whether {@code slots} are slots of a player's, none of them twice. */
    public static boolean valid(List<Integer> slots) {
        Set<Integer> seen = new HashSet<>();
        for (int slot : slots) if (slot < 0 || slot >= COUNT || !seen.add(slot)) return false;
        return true;
    }
}
