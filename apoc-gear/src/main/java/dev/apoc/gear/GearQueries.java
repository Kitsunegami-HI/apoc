package dev.apoc.gear;

import dev.apoc.gear.loadout.CarrierSlot;
import dev.apoc.lib.service.GearQuery;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;

/** apoc-gear's answer to {@link GearQuery} (lib 1.18.0): its four slots are {@link GearSlot}'s, in the same order. */
final class GearQueries implements GearQuery {
    static final GearQueries INSTANCE = new GearQueries();

    private GearQueries() {}

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        Gear gear = Gear.of(wearer);
        List<ItemStack> worn = new ArrayList<>(SLOTS);
        for (GearSlot slot : GearSlot.values()) worn.add(gear.get(slot));
        return worn;
    }

    @Override
    public void changed(LivingEntity wearer) {
        GearSync.send(wearer);
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        Gear gear = Gear.of(wearer);
        CarrierInventory rig = gear.carrier(Carrier.Kind.RIG), backpack = gear.carrier(Carrier.Kind.BACKPACK);
        IItemHandlerModifiable none = (IItemHandlerModifiable) EmptyItemHandler.INSTANCE;
        return new CombinedInvWrapper(rig != null ? rig : none, backpack != null ? backpack : none);
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        Gear gear = Gear.of(wearer);
        List<ItemStack> off = new ArrayList<>(SLOTS);
        for (GearSlot slot : GearSlot.values()) off.add(gear.take(slot));
        return off;
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int index, ItemStack stack) {
        if (index < 0 || index >= SLOTS || stack.isEmpty()) return stack;
        GearSlot slot = GearSlot.values()[index];
        Gear gear = Gear.of(wearer);
        if (!gear.get(slot).isEmpty() || !slot.mayWear(wearer, stack)) return stack;
        gear.set(slot, stack.split(1));
        return stack;
    }

    /** lib 1.37.0: the inventory screen's own ({@link CarrierSlot}). */
    @Override
    public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
        if (carrier != RIG && carrier != BACKPACK) throw new IllegalArgumentException("not a rig or a backpack: worn slot " + carrier);
        return new CarrierSlot(wearer, carrier == RIG ? Carrier.Kind.RIG : Carrier.Kind.BACKPACK, cell, x, y);
    }
}
