package dev.apoc.companion;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;

/**
 * What she carries as a companion: the insides of the rig and the backpack she wears (apoc-gear's, on her as on a
 * player). Her rounds and her medicine come out of it and nowhere else (design doc, the squad AI: 只用她身上带的).
 */
public final class Carried {
    private Carried() {}

    /** Her rig's slots, then her backpack's, live: what is taken through it is gone from them. */
    public static IItemHandlerModifiable of(LivingEntity her) {
        Gear gear = Gear.of(her);
        CarrierInventory rig = gear.carrier(Carrier.Kind.RIG), backpack = gear.carrier(Carrier.Kind.BACKPACK);
        IItemHandlerModifiable none = (IItemHandlerModifiable) EmptyItemHandler.INSTANCE;
        return new CombinedInvWrapper(rig != null ? rig : none, backpack != null ? backpack : none);
    }

    /** Writes back what was changed in place in them (an ammunition box TaCZ took rounds out of). */
    public static void flush(LivingEntity her) {
        Gear.of(her).flush();
    }

    /** Puts {@code stack} in where it fits; what did not fit is returned. */
    public static ItemStack put(LivingEntity her, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(of(her), stack, false);
    }

    /** How many of {@code like}'s item she carries. */
    public static int count(LivingEntity her, ItemStack like) {
        IItemHandlerModifiable carried = of(her);
        int n = 0;
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            if (ItemStack.isSameItem(s, like)) n += s.getCount();
        }
        return n;
    }
}
