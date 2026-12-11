package dev.apoc.optics.device;

import dev.apoc.optics.ApocOptics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A lamp for a gun, in the main hand. */
public final class WeaponLightItem extends DeviceItem {
    public WeaponLightItem(int minutes, ResourceLocation view) {
        super(Kind.LAMP, minutes, view);
    }

    @Override
    public boolean worksIn(EquipmentSlot slot) {
        return slot == EquipmentSlot.MAINHAND;
    }

    @Override
    public boolean fits(Player player, ItemStack stack) {
        return stack.is(ApocOptics.TAKES_WEAPON_LIGHT);
    }
}
