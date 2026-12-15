package dev.apoc.gear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * What is in a carrier, live: read from its stack's {@code minecraft:container} component when made, and written back to
 * it at every change, so the stack always holds it. What lies past its slots (a carrier given fewer since) stays in the
 * component, out of use.
 */
public final class CarrierInventory extends ItemStackHandler {
    private final ItemStack carrier;
    private final Runnable changed;
    private final List<ItemStack> beyond = new ArrayList<>();

    /** @param changed told after each change, the stack written */
    public CarrierInventory(ItemStack carrier, Runnable changed) {
        super(Carrier.of(carrier).slots());
        this.carrier = carrier;
        this.changed = changed;
        NonNullList<ItemStack> all = NonNullList.withSize(256, ItemStack.EMPTY);
        contents(carrier).copyInto(all);
        for (int i = 0; i < all.size(); i++) {
            if (i < stacks.size()) stacks.set(i, all.get(i));
            else beyond.add(all.get(i));
        }
        while (!beyond.isEmpty() && beyond.getLast().isEmpty()) beyond.removeLast();
    }

    /** The stack it is the inside of. */
    public ItemStack carrier() {
        return carrier;
    }

    /** What is in {@code stack}'s container component. */
    public static ItemContainerContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }

    /**
     * Whether {@code stack} holds things, or is made to: a carrier or anything else with something in it, a shulker box,
     * a bundle, whatever has an inventory of its own. Such may not go into a carrier.
     */
    public static boolean holdsThings(ItemStack stack) {
        return !stack.canFitInsideContainerItems() || stack.has(DataComponents.BUNDLE_CONTENTS)
                || stack.getCapability(Capabilities.ItemHandler.ITEM) != null
                || contents(stack).nonEmptyItems().iterator().hasNext();
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return !holdsThings(stack);
    }

    @Override
    protected void onContentsChanged(int slot) {
        save();
    }

    /** Writes what is in it back to the stack, and says so. Slots call it after changing a stack in place. */
    public void save() {
        carrier.set(DataComponents.CONTAINER, written());
        changed.run();
    }

    /**
     * Writes it back if a stack in it was changed in place, unseen (other mods' item handlers do: TaCZ takes rounds out of
     * an ammunition box where it lies), and says so; returns whether it had to. Done each second, before the carrier is
     * saved, and before it leaves the slot it is worn in.
     */
    public boolean flush() {
        ItemContainerContents now = written();
        if (now.equals(contents(carrier))) return false;
        carrier.set(DataComponents.CONTAINER, now);
        changed.run();
        return true;
    }

    private ItemContainerContents written() {
        List<ItemStack> all = new ArrayList<>(stacks);
        all.addAll(beyond);
        while (!all.isEmpty() && all.getLast().isEmpty()) all.removeLast();
        return ItemContainerContents.fromItems(all);
    }
}
