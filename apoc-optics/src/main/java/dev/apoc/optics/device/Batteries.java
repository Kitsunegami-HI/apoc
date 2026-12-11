package dev.apoc.optics.device;

import dev.apoc.optics.ApocOptics;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Players' devices run down while they are on, where they do something; and go off once they are dead. */
@EventBusSubscriber(modid = ApocOptics.MODID)
public final class Batteries {
    /** Seconds that are taken off the charge at once: each time, the stack is sent to everyone who sees it. */
    static final int AT_ONCE = 5;
    /** The seconds not yet taken off, by slot. */
    private static final Map<Player, int[]> OWED = new WeakHashMap<>();

    private Batteries() {}

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide && player.tickCount % 20 == 0) second(player);
    }

    /** A second goes by for {@code player}. */
    public static void second(Player player) {
        if (player.hasInfiniteMaterials() || player.isSpectator()) return;
        for (EquipmentSlot slot : Carried.SLOTS) {
            ItemStack device = Carried.at(player, slot);
            if (!Devices.on(device)) continue;
            int[] owed = OWED.computeIfAbsent(player, p -> new int[EquipmentSlot.values().length]);
            if (++owed[slot.ordinal()] < AT_ONCE) continue;
            owed[slot.ordinal()] = 0;
            float left = Charge.after(Devices.charge(device), ((DeviceItem) device.getItem()).minutes(), AT_ONCE);
            Devices.change(player.getItemBySlot(slot), d -> {
                Devices.charge(d, left);
                if (left <= 0) Devices.turn(d, false);
            });
            if (left <= 0) Switches.dies(player);
        }
    }
}
