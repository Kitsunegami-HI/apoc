package dev.apoc.optics.device;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One for the head: put on in a helmet's place, or mounted on one ({@link Fitting}). */
public final class HeadDeviceItem extends DeviceItem implements Equipable {
    public HeadDeviceItem(Kind kind, int minutes, ResourceLocation view) {
        super(kind, minutes, view);
    }

    @Override
    public boolean worksIn(EquipmentSlot slot) {
        return slot == EquipmentSlot.HEAD;
    }

    /** On whatever else is worn there. */
    @Override
    public boolean fits(Player player, ItemStack stack) {
        return stack.is(ItemTags.HEAD_ARMOR) || player.getEquipmentSlotForItem(stack) == EquipmentSlot.HEAD;
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }
}
