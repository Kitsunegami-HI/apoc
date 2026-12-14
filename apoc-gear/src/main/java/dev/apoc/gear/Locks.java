package dev.apoc.gear;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

/**
 * Which of a player's inventory slots are locked: the rows above the hotbar past the config's {@code openRows}. A
 * locked slot is drawn nowhere, takes nothing from a click or a pickup ({@code SlotMixin}, {@code InventoryMixin}), and
 * what gets into it some other way is moved out within a second ({@link Wearing}). In creative mode nothing is locked.
 */
public final class Locks {
    /** The hotbar is the first row of the inventory, the three above it the next 27. */
    public static final int HOTBAR = 9, MAIN_END = 36;

    private Locks() {}

    /** Whether any of {@code player}'s slots are locked. */
    public static boolean any(Player player) {
        return GearConfig.openRows() < 3 && !player.getAbilities().instabuild;
    }

    /** Whether {@code player}'s inventory slot {@code index} (as {@link Inventory} numbers them) is locked. */
    public static boolean locked(Player player, int index) {
        return index >= HOTBAR + 9 * GearConfig.openRows() && index < MAIN_END && any(player);
    }
}
