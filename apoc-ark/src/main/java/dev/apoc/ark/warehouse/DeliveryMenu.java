package dev.apoc.ark.warehouse;

import dev.apoc.ark.block.ArkBlocks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A delivery machine: a row of slots, and the button that sends what is in them ({@link Delivery}). What was not sent
 * comes back to the player as it closes, as from a crafting table.
 */
public final class DeliveryMenu extends StorageMenu {
    public static final int SLOTS = 9;
    /** The button that sends, for {@link #clickMenuButton}. */
    public static final int SEND = 0;
    /** The room for the button and the line beside it, under the slots. */
    public static final int BAR_Y = SLOT + 3, BAR_HEIGHT = 18;

    private final ContainerLevelAccess access;
    private final Container machine = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            slotsChanged(this);
        }
    };
    private final DataSlot outcome = DataSlot.standalone();

    public DeliveryMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(DELIVERY.get(), id, SLOTS, BAR_Y + BAR_HEIGHT);
        this.access = access;
        for (int i = 0; i < SLOTS; i++) {
            addSlot(new Slot(machine, i, i * SLOT + 1, 1) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !Warehouse.holdsThings(stack);
                }
            });
        }
        addInventory(inventory);
        addDataSlot(outcome);
    }

    /** How many stacks are in it. */
    public int stacks() {
        return Delivery.stacks(machine).size();
    }

    /** What came of the last delivery, until what is in the machine changes. */
    public Delivery.Outcome outcome() {
        return Delivery.Outcome.values()[outcome.get()];
    }

    @Override
    public void slotsChanged(Container container) {
        outcome.set(Delivery.Outcome.NONE.ordinal());
        super.slotsChanged(container);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button != SEND || !(player instanceof ServerPlayer sender)) return false;
        outcome.set(Delivery.send(sender, machine).ordinal());
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && stillValid(access, player, ArkBlocks.DELIVERY_MACHINE.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, machine));
    }
}
