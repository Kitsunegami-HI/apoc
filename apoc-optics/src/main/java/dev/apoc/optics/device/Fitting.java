package dev.apoc.optics.device;

import dev.apoc.optics.ApocOptics;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;

/**
 * Right clicks in any inventory: with a device for the head on a helmet, to mount it there; with nothing, to take it off
 * again; with a battery on a device, or on a helmet with one, to charge it.
 */
@EventBusSubscriber(modid = ApocOptics.MODID)
public final class Fitting {
    private Fitting() {}

    @SubscribeEvent
    static void clicked(ItemStackedOnOtherEvent event) {
        Slot slot = event.getSlot();
        Player player = event.getPlayer();
        if (event.getClickAction() != ClickAction.SECONDARY || event.getStackedOnItem().isEmpty() || !slot.allowModification(player)) return;
        // Asked only now: some slots give out a copy each time, and keep the last as they are told of a change.
        ItemStack stack = slot.getItem();
        SlotAccess cursor = event.getCarriedSlotAccess();
        if (cursor.get().is(ApocOptics.BATTERIES) ? !charge(player, stack, cursor.get()) : !mount(player, stack, cursor)) return;
        slot.setChanged();
        event.setCanceled(true);
    }

    private static boolean charge(Player player, ItemStack stack, ItemStack battery) {
        ItemStack device = Devices.in(stack);
        if (device.isEmpty() || Devices.charge(device) >= 1) return false;
        Devices.change(stack, d -> Devices.charge(d, 1));
        if (!player.hasInfiniteMaterials()) battery.shrink(1);
        player.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 0.5F, 1.6F);
        return true;
    }

    /** What the cursor holds goes on {@code helmet}, and what was there on the cursor. */
    private static boolean mount(Player player, ItemStack helmet, SlotAccess cursor) {
        ItemStack device = cursor.get();
        Mounted was = helmet.get(ApocOptics.MOUNTED);
        if (device.isEmpty() ? was == null : !(device.getItem() instanceof HeadDeviceItem) || !isHelmet(player, helmet)) return false;
        if (device.isEmpty()) helmet.remove(ApocOptics.MOUNTED);
        else helmet.set(ApocOptics.MOUNTED, new Mounted(device.copy()));
        cursor.set(was == null ? ItemStack.EMPTY : was.device().copy());
        player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8F, 1.3F);
        return true;
    }

    /** Whether something can be mounted on it: worn on the head, and one to a stack. */
    private static boolean isHelmet(Player player, ItemStack stack) {
        return (stack.is(ItemTags.HEAD_ARMOR) || player.getEquipmentSlotForItem(stack) == EquipmentSlot.HEAD)
                && stack.getMaxStackSize() == 1 && !(stack.getItem() instanceof DeviceItem);
    }
}
