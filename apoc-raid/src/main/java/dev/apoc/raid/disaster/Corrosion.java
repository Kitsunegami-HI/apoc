package dev.apoc.raid.disaster;

import dev.apoc.lib.service.GunWear;
import dev.apoc.raid.ApocRaid;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * What a disaster's {@link DisasterEffect.Corrosion} does to a player out under the open sky in it (design doc, raid: M3b
 * natural disasters and body temperature, acid rain): every so often everything they wear and hold wears a little, and
 * with nothing on the head or the chest their skin burns. A roof overhead, and nothing happens. The time is kept per
 * player, so a burn comes every so many seconds whatever the server's tick.
 */
public final class Corrosion {
    /** The burn's damage type (apoc-medical books it as a burn). */
    public static final ResourceKey<DamageType> ACID = ResourceKey.create(Registries.DAMAGE_TYPE, ApocRaid.id("acid_rain"));
    private static final EquipmentSlot[] GEAR = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** How far towards the next wearing and the next burn each player is, in shares of one. */
    private static final Map<ServerPlayer, float[]> OWED = Collections.synchronizedMap(new WeakHashMap<>());

    private Corrosion() {}

    /** One second of {@code player} in {@code corrosion} at {@code intensity}. */
    public static void second(ServerPlayer player, DisasterEffect.Corrosion corrosion, float intensity) {
        if (intensity <= 0 || player.isCreative() || player.isSpectator() || !Disasters.openAbove(player)) {
            OWED.remove(player);
            return;
        }
        float[] owed = OWED.computeIfAbsent(player, p -> new float[2]);
        if (corrosion.every() > 0) {
            owed[0] += (float) (intensity / corrosion.every());
            while (owed[0] >= 1 - 1e-4f) {
                owed[0] -= 1;
                wear(player, corrosion);
            }
        }
        boolean bare = player.getItemBySlot(EquipmentSlot.HEAD).isEmpty() || player.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        if (corrosion.burnEvery() <= 0 || corrosion.burn() <= 0 || !bare) {
            owed[1] = 0;
            return;
        }
        owed[1] += (float) (intensity / corrosion.burnEvery());
        if (owed[1] >= 1 - 1e-4f) {
            owed[1] -= 1;
            player.hurt(new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ACID)), corrosion.burn());
        }
    }

    /** Everything worn and held wears once: guns and what wears as they do by their share, the rest by durability. */
    private static void wear(ServerPlayer player, DisasterEffect.Corrosion corrosion) {
        GunWear guns = GunWear.get();
        for (EquipmentSlot slot : GEAR) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            if (guns.wears(stack)) {
                if (corrosion.wear() > 0) guns.wearTo(stack, guns.left(stack) - corrosion.wear());
            } else if (stack.isDamageableItem() && corrosion.durability() > 0) {
                stack.hurtAndBreak(corrosion.durability(), player, slot);
            }
        }
    }
}
