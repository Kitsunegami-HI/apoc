package dev.apoc.optics.device;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The devices someone has where they do something: lamps in their hands and on their gun, and what is on their head. On either side. */
public final class Carried {
    /** Where that can be; of two lamps the first is the one that counts. */
    static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD);

    private Carried() {}

    /** The device {@code who} has in {@code slot}, itself or mounted on what is there; empty if none that works there. */
    public static ItemStack at(LivingEntity who, EquipmentSlot slot) {
        ItemStack device = Devices.in(who.getItemBySlot(slot));
        return device.getItem() instanceof DeviceItem item && item.worksIn(slot) ? device : ItemStack.EMPTY;
    }

    /** Where {@code who} has one of that kind, on or off; null if nowhere. */
    public static @Nullable EquipmentSlot slot(LivingEntity who, Kind kind) {
        return slot(who, kind, false);
    }

    /** Where {@code who} has one of that kind that is on; null if nowhere. */
    public static @Nullable EquipmentSlot lit(LivingEntity who, Kind kind) {
        return slot(who, kind, true);
    }

    /** Whether {@code who} has a lamp on. */
    public static boolean lit(LivingEntity who) {
        return lit(who, Kind.LAMP) != null;
    }

    private static @Nullable EquipmentSlot slot(LivingEntity who, Kind kind, boolean on) {
        for (EquipmentSlot slot : SLOTS) {
            ItemStack device = at(who, slot);
            if (device.getItem() instanceof DeviceItem item && item.kind() == kind && (!on || Devices.on(device))) return slot;
        }
        return null;
    }

    /** What {@code who} sees by: goggles that are on, or else a lamp that is; null if neither. */
    public static @Nullable ResourceLocation view(LivingEntity who) {
        EquipmentSlot goggles = lit(who, Kind.GOGGLES), by = goggles != null ? goggles : lit(who, Kind.LAMP);
        return by != null && at(who, by).getItem() instanceof DeviceItem device ? device.view() : null;
    }
}
