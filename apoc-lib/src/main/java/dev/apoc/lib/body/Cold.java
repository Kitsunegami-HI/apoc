package dev.apoc.lib.body;

import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/**
 * The cold, for a mod that makes some ({@link ClimateEvent}), when nobody keeps a body temperature: apoc-medical is what
 * does, and what posts that event. Without it the cold freezes as vanilla's does instead (design doc, raid: M3b natural
 * disasters and body temperature): out in a cold of {@link #BITES} degrees or worse, a point of vanilla freeze damage
 * every {@link #SECONDS_PER_POINT} seconds for each piece of warm clothing ({@code #apoc:warm_clothing}) missing; none
 * at all in all four. Lib 1.16.0.
 */
public final class Cold {
    /** A cold at least this cold hurts, in degrees Celsius. */
    public static final float BITES = -10;
    /** Seconds to a point of damage, for one piece missing; two pieces missing, half as long. */
    public static final int SECONDS_PER_POINT = 20;
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /**
     * Damage owed to each, in points, towards the next whole one; by their UUID, so it outlasts leaving. Never taken off:
     * it only stops growing while it is mild or they are dressed for it.
     */
    private static final Map<UUID, Float> OWED = new ConcurrentHashMap<>();

    private Cold() {}

    /** Whether a body temperature is kept (apoc-medical is installed): then the cold goes through {@link ClimateEvent} alone. */
    public static boolean kept() {
        return ModList.get().isLoaded("apoc_medical");
    }

    /** How many of the four pieces of warm clothing {@code entity} goes without. */
    public static int missing(LivingEntity entity) {
        int missing = 0;
        for (EquipmentSlot slot : WORN) {
            if (!entity.getItemBySlot(slot).is(ApocTags.Items.WARM_CLOTHING)) missing++;
        }
        return missing;
    }

    /**
     * One second of {@code entity} out in {@code celsius}, the cold a mod makes there: call it each second for those out in
     * it, and only for them (out in two colds at once, both count). Nothing when a body temperature is kept
     * ({@link #kept}), above {@link #BITES}, in creative, or in all four pieces of warm clothing.
     */
    public static void second(LivingEntity entity, float celsius) {
        if (kept() || celsius > BITES || entity instanceof Player p && p.getAbilities().invulnerable) return;
        int missing = missing(entity);
        if (missing == 0) return;
        float owed = OWED.getOrDefault(entity.getUUID(), 0f) + missing / (float) SECONDS_PER_POINT;
        if (owed >= 1 - 1e-4f) {
            owed -= 1;
            entity.hurt(entity.damageSources().freeze(), 1);
        }
        OWED.put(entity.getUUID(), owed);
    }
}
