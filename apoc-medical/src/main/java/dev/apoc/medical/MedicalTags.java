package dev.apoc.medical;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;

/**
 * apoc-medical's own tags: where each kind of damage lands, which damage is a direct death, and what kind of hit a melee
 * attacker deals ({@link dev.apoc.medical.injury.HitKinds}). They are data, so a pack or another mod's data can add its
 * own without code. Damage in none of the location tags lands by its source: projectiles where they hit, melee at random
 * weighted by part size, anything else over the whole body.
 */
public final class MedicalTags {
    private MedicalTags() {}

    /**
     * Never booked to a part and never turned into downed: the body empties evenly and the player dies as in vanilla.
     * {@code /kill} and falling out of the world.
     */
    public static final TagKey<DamageType> PASSTHROUGH = tag("passthrough");
    /**
     * Deaths with no downed state first (design doc: direct deaths): emptying the chest kills instead of downing, and a
     * downed player taking it dies outright. Falls, drowning, lava.
     */
    public static final TagKey<DamageType> DIRECT_DEATH = tag("direct_death");
    /** Shared between the legs (falls). */
    public static final TagKey<DamageType> HITS_LEGS = tag("hits_legs");
    /** Shared between the chest and the abdomen (drowning, poison, starving). */
    public static final TagKey<DamageType> HITS_TORSO = tag("hits_torso");
    /** Spread over every part by size (fire, explosions). */
    public static final TagKey<DamageType> HITS_WHOLE_BODY = tag("hits_whole_body");

    /** Attackers whose melee hits bite (the infected, zombies, spiders, wolves), when their weapon says nothing. */
    public static final TagKey<EntityType<?>> BITING_ATTACKERS = entities("attackers/biting");
    /** Attackers whose melee hits cut, when their weapon says nothing (claws). */
    public static final TagKey<EntityType<?>> SLASHING_ATTACKERS = entities("attackers/slashing");
    /** Attackers whose melee hits stab, when their weapon says nothing. */
    public static final TagKey<EntityType<?>> PIERCING_ATTACKERS = entities("attackers/piercing");
    /** Attackers whose melee hits are blunt blows, when their weapon says nothing (golems, rams). */
    public static final TagKey<EntityType<?>> BLUNT_ATTACKERS = entities("attackers/blunt");

    private static TagKey<EntityType<?>> entities(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, ApocMedical.id(path));
    }

    private static TagKey<DamageType> tag(String path) {
        return TagKey.create(Registries.DAMAGE_TYPE, ApocMedical.id(path));
    }
}
