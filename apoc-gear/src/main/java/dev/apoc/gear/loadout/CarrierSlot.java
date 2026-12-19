package dev.apoc.gear.loadout;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * A slot of the rig or the backpack {@code wearer} has on, whichever that is now: none worn, or past its size, it is
 * inactive and empty. What is in it is the carrier's {@link CarrierInventory}, written back to its stack at each change.
 * The inventory screen has them for the player's own ({@link LoadoutMenu}); another menu may have them for someone else
 * (a companion's equipment screen), and then whoever has that menu open is sent what is inside, as the wearer is
 * ({@link dev.apoc.gear.GearSync}).
 */
public final class CarrierSlot extends Slot {
    private static final Container NONE = new SimpleContainer(0);
    private final LivingEntity wearer;
    private final Carrier.Kind kind;
    private final int cell;

    /** The {@code cell}th slot of {@code wearer}'s carrier of {@code kind}, its item at {@code x, y}. */
    public CarrierSlot(LivingEntity wearer, Carrier.Kind kind, int cell, int x, int y) {
        super(NONE, cell, x, y);
        this.wearer = wearer;
        this.kind = kind;
        this.cell = cell;
    }

    /** Whose carrier it is a slot of. */
    public LivingEntity wearer() {
        return wearer;
    }

    private @Nullable CarrierInventory inside() {
        CarrierInventory inside = Gear.of(wearer).carrier(kind);
        return inside != null && cell < inside.getSlots() ? inside : null;
    }

    @Override
    public boolean isActive() {
        return inside() != null;
    }

    @Override
    public ItemStack getItem() {
        CarrierInventory inside = inside();
        return inside == null ? ItemStack.EMPTY : inside.getStackInSlot(cell);
    }

    @Override
    public boolean hasItem() {
        return !getItem().isEmpty();
    }

    @Override
    public void set(ItemStack stack) {
        CarrierInventory inside = inside();
        if (inside != null) inside.setStackInSlot(cell, stack);
    }

    @Override
    public void setChanged() {
        CarrierInventory inside = inside();
        if (inside != null) inside.save();
    }

    @Override
    public ItemStack remove(int amount) {
        CarrierInventory inside = inside();
        return inside == null ? ItemStack.EMPTY : inside.extractItem(cell, amount, false);
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        CarrierInventory inside = inside();
        return inside != null && !stack.isEmpty() && inside.isItemValid(cell, stack);
    }

    @Override
    public boolean mayPickup(Player player) {
        return isActive();
    }

    @Override
    public int getMaxStackSize() {
        return Item.ABSOLUTE_MAX_STACK_SIZE;
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return Math.min(stack.getMaxStackSize(), getMaxStackSize());
    }
}
