package dev.apoc.companion;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.lib.service.MedicalApi;
import javax.annotation.Nullable;
import net.minecraft.world.InteractionHand;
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
        return new CombinedInvWrapper(rig != null ? rig : none, backpack == null ? none : her instanceof CompanionEntity c ? c.cargo().supplies(backpack) : backpack);
    }

    /** Writes back what was changed in place in them (an ammunition box TaCZ took rounds out of). */
    public static void flush(LivingEntity her) {
        Gear.of(her).flush();
    }

    /** Puts {@code stack} in where it fits; what did not fit is returned. */
    public static ItemStack put(LivingEntity her, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(of(her), stack, false);
    }

    /**
     * A surgery kit on her that would bring {@code held} round now (lib 1.29.0 {@code MedicalApi#planRescue}), live where it
     * lies: in either hand, else the first in her rig or backpack. Null for none. A charge spent of it is spent of what she
     * carries ({@link #flush} writes one in her rig or backpack back).
     */
    public static @Nullable ItemStack kitFor(LivingEntity her, LivingEntity held) {
        MedicalApi medical = MedicalApi.get();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = her.getItemInHand(hand);
            if (!s.isEmpty() && medical.planRescue(her, held, s) != null) return s;
        }
        IItemHandlerModifiable carried = of(her);
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            if (!s.isEmpty() && medical.planRescue(her, held, s) != null) return s;
        }
        return null;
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
