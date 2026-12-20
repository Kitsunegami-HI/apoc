package dev.apoc.raid.gametest;

import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.Worn;
import dev.apoc.raid.secure.SecureBox;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

/**
 * apoc-gear as raid's GameTests need it (none is on their server): four slots that take anything, and nine slots carried;
 * or, given with {@link #carrying}, a rig and a backpack of so many slots each, which menus show ({@link #carrierSlot}),
 * taking anything but what holds things, as apoc-gear's.
 */
final class StandInGear implements GearQuery {
    final Map<UUID, ItemStack[]> worn = new HashMap<>();
    final Map<UUID, ItemStackHandler> carried = new HashMap<>();
    final Map<UUID, ItemStackHandler> rigs = new HashMap<>(), backpacks = new HashMap<>();

    /** Answers for apoc-gear (raid's {@link Worn}) until {@link #remove}. */
    static StandInGear install() {
        StandInGear stand = new StandInGear();
        Worn.standIn(stand);
        return stand;
    }

    static void remove() {
        Worn.standIn(null);
    }

    ItemStack[] slots(LivingEntity wearer) {
        return worn.computeIfAbsent(wearer.getUUID(), id -> {
            ItemStack[] slots = new ItemStack[SLOTS];
            Arrays.fill(slots, ItemStack.EMPTY);
            return slots;
        });
    }

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        return List.of(slots(wearer));
    }

    /** Puts a rig of {@code rig} slots and a backpack of {@code backpack} on {@code wearer}, empty; 0 for none. */
    void carrying(LivingEntity wearer, int rig, int backpack) {
        rigs.remove(wearer.getUUID());
        backpacks.remove(wearer.getUUID());
        if (rig > 0) rigs.put(wearer.getUUID(), new Inside(rig));
        if (backpack > 0) backpacks.put(wearer.getUUID(), new Inside(backpack));
    }

    /** What is in {@code wearer}'s rig ({@link #RIG}) or backpack, given with {@link #carrying}. */
    ItemStackHandler inside(LivingEntity wearer, int carrier) {
        return (carrier == RIG ? rigs : backpacks).get(wearer.getUUID());
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        ItemStackHandler rig = rigs.get(wearer.getUUID()), backpack = backpacks.get(wearer.getUUID());
        if (rig == null && backpack == null) return carried.computeIfAbsent(wearer.getUUID(), id -> new ItemStackHandler(9));
        return new CombinedInvWrapper(rig != null ? rig : new ItemStackHandler(0), backpack != null ? backpack : new ItemStackHandler(0));
    }

    @Override
    public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
        ItemStackHandler inside = inside(wearer, carrier);
        if (inside == null || cell >= inside.getSlots()) return GearQuery.ABSENT.carrierSlot(wearer, carrier, cell, x, y);
        return new SlotItemHandler(inside, cell, x, y);
    }

    /** A rig's or a backpack's inside: nothing that holds things goes in. */
    private static final class Inside extends ItemStackHandler {
        Inside(int slots) {
            super(slots);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !SecureBox.holdsThings(stack);
        }
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        ItemStack[] slots = slots(wearer);
        List<ItemStack> off = new ArrayList<>(List.of(slots));
        Arrays.fill(slots, ItemStack.EMPTY);
        return off;
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
        ItemStack[] slots = slots(wearer);
        if (!slots[slot].isEmpty()) return stack;
        slots[slot] = stack.split(1);
        return stack;
    }
}
