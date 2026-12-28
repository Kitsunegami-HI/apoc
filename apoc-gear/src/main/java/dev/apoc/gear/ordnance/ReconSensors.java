package dev.apoc.gear.ordnance;

import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.NoiseEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Server-side {@link NoiseEvent} forwarding for players carrying a {@link ShotDetectorItem}. */
public final class ReconSensors {
    public static final float MIN_LOUDNESS = 22.0F;
    public static final double DETECT_RANGE = 120.0;

    private ReconSensors() {}

    public static void onNoise(NoiseEvent event) {
        if (event.loudness() < MIN_LOUDNESS) return;
        double maxDistSq = DETECT_RANGE * DETECT_RANGE;
        String kind = event.kind().toString();
        for (ServerPlayer player : event.level().players()) {
            if (player.isSpectator() || player.hasDisconnected()) continue;
            if (player.position().distanceToSqr(event.pos()) > maxDistSq) continue;
            if (!carriesShotDetector(player)) continue;
            OrdnancePackets.sendAcousticPing(
                    player,
                    (float) event.pos().x, (float) event.pos().y, (float) event.pos().z,
                    event.loudness(),
                    kind);
        }
    }

    /** True if {@code player} carries a shot detector in either hand, hotbar slots 0–8, or worn chest rig. */
    public static boolean carriesShotDetector(Player player) {
        if (player.getMainHandItem().is(Ordnance.SHOT_DETECTOR.get())
                || player.getOffhandItem().is(Ordnance.SHOT_DETECTOR.get())) {
            return true;
        }
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Ordnance.SHOT_DETECTOR.get())) {
                return true;
            }
        }
        ItemStack rig = Gear.of(player).get(GearSlot.RIG);
        if (!rig.isEmpty()) {
            for (ItemStack inside : CarrierInventory.contents(rig).nonEmptyItems()) {
                if (inside.is(Ordnance.SHOT_DETECTOR.get())) return true;
            }
        }
        return false;
    }
}
