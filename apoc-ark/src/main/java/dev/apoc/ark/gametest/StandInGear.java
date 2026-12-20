package dev.apoc.ark.gametest;

import dev.apoc.ark.warehouse.WornGear;
import dev.apoc.lib.service.GearQuery;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

/**
 * apoc-gear's rig and backpack as the warehouse's GameTests and scenes need them (none is on their server), answering
 * for it ({@link WornGear}) from {@link #install} to {@link #remove}: one given them with {@link #carrying} wears a rig
 * and a backpack of so many slots, which menus show ({@link #carrierSlot}), taking anything but what holds things, as
 * apoc-gear's; nothing else is worn.
 */
public final class StandInGear implements GearQuery {
    /** By the wearer's id: on a single-player client (the scenes) the screen sees what the server's menu does. */
    private final Map<UUID, ItemStackHandler> rigs = new ConcurrentHashMap<>(), backpacks = new ConcurrentHashMap<>();

    public static StandInGear install() {
        StandInGear stand = new StandInGear();
        WornGear.setTestQuery(stand);
        return stand;
    }

    public static void remove() {
        WornGear.setTestQuery(null);
    }

    /** Puts a rig of {@code rig} slots and a backpack of {@code backpack} on {@code wearer}, empty; 0 for none. */
    public void carrying(LivingEntity wearer, int rig, int backpack) {
        rigs.remove(wearer.getUUID());
        backpacks.remove(wearer.getUUID());
        if (rig > 0) rigs.put(wearer.getUUID(), new Inside(rig));
        if (backpack > 0) backpacks.put(wearer.getUUID(), new Inside(backpack));
    }

    /** What is in {@code wearer}'s rig ({@link #RIG}) or backpack, given with {@link #carrying}. */
    @Nullable
    public ItemStackHandler inside(LivingEntity wearer, int carrier) {
        return (carrier == RIG ? rigs : backpacks).get(wearer.getUUID());
    }

    @Override
    public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
        ItemStackHandler inside = inside(wearer, carrier);
        if (inside == null || cell >= inside.getSlots()) return ABSENT.carrierSlot(wearer, carrier, cell, x, y);
        return new SlotItemHandler(inside, cell, x, y);
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        ItemStackHandler rig = inside(wearer, RIG), backpack = inside(wearer, BACKPACK);
        return new CombinedInvWrapper(rig != null ? rig : new ItemStackHandler(0), backpack != null ? backpack : new ItemStackHandler(0));
    }

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        return ABSENT.worn(wearer);
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        return ABSENT.takeOff(wearer);
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
        return stack;
    }

    /** A rig's or a backpack's inside: nothing that holds things goes in. */
    private static final class Inside extends ItemStackHandler {
        Inside(int slots) {
            super(slots);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.canFitInsideContainerItems() && stack.getCapability(Capabilities.ItemHandler.ITEM) == null;
        }
    }
}
