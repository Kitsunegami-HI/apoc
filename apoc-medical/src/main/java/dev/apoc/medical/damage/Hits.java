package dev.apoc.medical.damage;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Part;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import dev.apoc.medical.body.Bodies;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Where each hit on a player, or a non-player with a body, lands, decided once as it comes in ({@code LivingIncomingDamageEvent}, design doc, medical,
 * principle 2) and kept with the hit's {@link DamageContainer} until the damage pipeline books it. In between, the armour
 * step reduces each share by the armour on its part ({@link PartArmor}) and moves the shares to where the damage that
 * gets through lands.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Hits {
    /**
     * Where a hit lands.
     *
     * @param shares  of the damage, by part ordinal, summing to 1
     * @param through the share of the hit the armour on those parts let through
     */
    public record Hit(float[] shares, float through) {
        /** The part it lands on most. */
        public Part part() {
            int most = 0;
            for (int i = 1; i < shares.length; i++) if (shares[i] > shares[most]) most = i;
            return Part.ALL[most];
        }
    }

    /** Weak, so hits that never reach the body (blocked, cancelled) go. */
    private static final Map<DamageContainer, Hit> HITS = Collections.synchronizedMap(new WeakHashMap<>());

    private Hits() {}

    /**
     * Highest priority, so the armour modifier is the first to run on vanilla's armour reduction, and whatever other
     * mods add to the armour step applies on top of it. {@link MedicalTags#PASSTHROUGH} damage skips the parts.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity player = event.getEntity();
        if (player.level().isClientSide || !Bodies.has(player)) return;
        DamageSource source = event.getSource();
        if (source.is(MedicalTags.PASSTHROUGH)) return;
        DamageContainer container = event.getContainer();
        float[] shares = Gunfire.where(player, source).clone();
        HITS.put(container, new Hit(shares, 1));
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return;
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, vanilla) -> {
            float[] landed = shares.clone();
            float damage = c.getNewDamage(), reduction = Subsystem.PARTS.on() ? PartArmor.reduction(player, c.getSource(), damage, shares, landed) : vanilla;
            HITS.put(c, new Hit(landed, damage > 0 ? 1 - reduction / damage : 1));
            return reduction;
        });
    }

    /** Where the hit lands: as decided when it came in, after armour; worked out now if it never came in that way. */
    public static Hit of(LivingEntity player, DamageContainer container) {
        Hit hit = HITS.remove(container);
        return hit != null ? hit : new Hit(Gunfire.where(player, container.getSource()), 1);
    }
}
