package dev.apoc.medical;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/**
 * apoc-medical's own tags: where each kind of damage lands, and what kind of hit a melee attacker deals
 * ({@link dev.apoc.medical.injury.HitKinds}). They are data, so a pack or another mod's data can add its own without
 * code. Damage in none of the location tags lands by its source: projectiles where they hit, melee at random weighted
 * by part size, anything else over the whole body.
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
     * downed player taking it dies outright. Falls, drowning, lava, and all that is {@code #apoc:beyond_rescue}.
     */
    public static final TagKey<DamageType> DIRECT_DEATH = tag("direct_death");
    /**
     * Lingering conditions: bleeding, starving, poison, wither, freezing. On a lethally wounded player who has been got up
     * they drain the chest's hidden bar rather than count as new damage that kills outright (decision 30).
     */
    public static final TagKey<DamageType> LINGERING = tag("lingering");
    /** Shared between the legs (falls). */
    public static final TagKey<DamageType> HITS_LEGS = tag("hits_legs");
    /** Shared between the chest and the abdomen (drowning, poison, starving). */
    public static final TagKey<DamageType> HITS_TORSO = tag("hits_torso");
    /** Where it strikes: projectiles, and guns' bullets. */
    public static final TagKey<DamageType> HITS_WHERE_STRUCK = tag("hits_where_struck");
    /** Spread over every part by size (fire, explosions). */
    public static final TagKey<DamageType> HITS_WHOLE_BODY = tag("hits_whole_body");
    /**
     * Applied independently to every body part exposed to {@code source.getSourcePosition()} (or all seven parts when the
     * source has no position), reduced per part by {@link dev.apoc.medical.damage.PartArmor}. Non-bodied entities and
     * bodies with {@link Subsystem#PARTS} off take normal single-pool damage.
     */
    public static final TagKey<DamageType> HITS_EACH_PART = tag("hits_each_part");

    /** Attackers whose melee hits bite (the infected, zombies, spiders, wolves), when their weapon says nothing. */
    public static final TagKey<EntityType<?>> BITING_ATTACKERS = entities("attackers/biting");
    /** Attackers whose melee hits cut, when their weapon says nothing (claws). */
    public static final TagKey<EntityType<?>> SLASHING_ATTACKERS = entities("attackers/slashing");
    /** Attackers whose melee hits stab, when their weapon says nothing. */
    public static final TagKey<EntityType<?>> PIERCING_ATTACKERS = entities("attackers/piercing");
    /** Attackers whose melee hits are blunt blows, when their weapon says nothing (golems, rams). */
    public static final TagKey<EntityType<?>> BLUNT_ATTACKERS = entities("attackers/blunt");

    /** What guns fire ({@link dev.apoc.medical.damage.Gunfire}). */
    public static final TagKey<EntityType<?>> GUNFIRE = entities("gunfire");

    /**
     * Non-players with a body as a player has ({@link dev.apoc.medical.body.Bodies#has}): parts, wounds, drugs, downed
     * instead of dying, the medical screen. Empty by default; a mod adds its own entity (a companion) by data.
     */
    public static final TagKey<EntityType<?>> HAS_BODY = entities("has_body");

    /** Food that may give typhoid ({@link dev.apoc.medical.illness.Catching}). */
    public static final TagKey<Item> DIRTY_FOOD = TagKey.create(Registries.ITEM, ApocMedical.id("dirty_food"));

    /**
     * Surgery kits ({@link dev.apoc.medical.drug.Surgery}): drugs that, used on someone lying on a surgery bed, also bring
     * back a part at zero and end a lethal wound. The surgery button spends a charge of one of these.
     */
    public static final TagKey<Item> SURGERY_KITS = TagKey.create(Registries.ITEM, ApocMedical.id("surgery_kits"));

    private static TagKey<EntityType<?>> entities(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, ApocMedical.id(path));
    }

    private static TagKey<DamageType> tag(String path) {
        return TagKey.create(Registries.DAMAGE_TYPE, ApocMedical.id(path));
    }
}
