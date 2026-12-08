package dev.apoc.medical.damage;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.HitLocation;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Where each hit on a player lands, decided once as it comes in ({@code LivingIncomingDamageEvent}, design doc, medical,
 * principle 2) and kept with the hit's {@link DamageContainer} until the damage pipeline books it. In between, the armour
 * step reduces each share by the armour on its part ({@link PartArmor}) and moves the shares to where the damage that
 * gets through lands.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Hits {
    /** Per hit: shares of the damage by part ordinal. Weak, so hits that never reach the body (blocked, cancelled) go. */
    private static final Map<DamageContainer, float[]> SHARES = Collections.synchronizedMap(new WeakHashMap<>());

    private Hits() {}

    /**
     * Highest priority, so the armour modifier is the first to run on vanilla's armour reduction, and whatever other
     * mods add to the armour step applies on top of it. {@link MedicalTags#PASSTHROUGH} damage skips the parts.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void incoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        DamageSource source = event.getSource();
        if (source.is(MedicalTags.PASSTHROUGH)) return;
        DamageContainer container = event.getContainer();
        float[] shares = HitLocation.of(player, source).clone();
        SHARES.put(container, shares);
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return;
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, vanilla) -> {
            float[] landed = new float[shares.length];
            float reduction = PartArmor.reduction(player, c.getSource(), c.getNewDamage(), shares, landed);
            SHARES.put(c, landed);
            return reduction;
        });
    }

    /** Where the hit lands: as decided when it came in, after armour; worked out now if it never came in that way. */
    public static float[] of(ServerPlayer player, DamageContainer container) {
        float[] shares = SHARES.remove(container);
        return shares != null ? shares : HitLocation.of(player, container.getSource());
    }
}
