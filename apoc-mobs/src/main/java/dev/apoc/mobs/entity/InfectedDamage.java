package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/**
 * The damage the infected deal, as their own damage types ({@code data/apoc_mobs/damage_type/}) so apoc-medical can tell
 * them apart through the lib's tags (design doc, mobs: claw → bleeding, in {@code #apoc:slashing}; bite → infection,
 * in {@code #apoc:bite}).
 */
public final class InfectedDamage {
    /** A swipe of the claws. */
    public static final ResourceKey<DamageType> CLAW = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("claw"));
    /** A bite: in {@code #apoc:bite}, for apoc-medical's infection. */
    public static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("bite"));

    private InfectedDamage() {}

    /** A claw's, {@code type} being {@link #CLAW} or a strain's own ({@link dev.apoc.mobs.kind.Strain}). */
    public static DamageSource claw(LivingEntity attacker, ResourceKey<DamageType> type) {
        return attacker.damageSources().source(type, attacker);
    }

    public static DamageSource bite(LivingEntity attacker) {
        return attacker.damageSources().source(BITE, attacker);
    }
}
