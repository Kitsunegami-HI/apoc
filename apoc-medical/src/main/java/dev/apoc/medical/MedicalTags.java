package dev.apoc.medical;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

/**
 * apoc-medical's own tags: where each kind of damage lands. They are data ({@code data/apoc_medical/tags/damage_type/}),
 * so a pack or another mod's data can add its damage types without code. Damage in none of them lands by its source:
 * projectiles where they hit, melee at random weighted by part size, anything else over the whole body.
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

    private static TagKey<DamageType> tag(String path) {
        return TagKey.create(Registries.DAMAGE_TYPE, ApocMedical.id(path));
    }
}
