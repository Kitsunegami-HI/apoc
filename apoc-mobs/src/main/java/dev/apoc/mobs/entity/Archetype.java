package dev.apoc.mobs.entity;

import java.util.Set;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;

/**
 * The kinds of infected (design doc, mobs, archetypes). Each is an entity type of its own, and so is the elite of those
 * that have one (design decision 40: {@code <id>_elite}); all of them share one model and one class, {@link Infected}. What
 * the special ones do is data by entity type, such as {@link dev.apoc.mobs.kind.Blast}. Variants (frost, crawling
 * ambushers, outfits) are data, later. The ids are neutral: the pack's language files give them their names.
 */
public enum Archetype {
    /** The mainstay: slow, in numbers. From threat 0. (Breaking doors is an ability, drawn by threat level.) */
    SHAMBLER("shambler", 30, 0.20, 3.0, Trait.HAS_ELITE, Trait.CLIMBS),
    /** Fast and light: sprints at what it sees and leaps the last stretch. From threat 20. */
    RUNNER("runner", 20, 0.26, 2.5, Trait.HAS_ELITE, Trait.SPRINTS, Trait.LEAPS, Trait.CLIMBS),
    /** Runs up to whom it is after and goes off. From threat 15. */
    LUNGER("lunger", 16, 0.27, 2.0, Trait.SPRINTS, Trait.GOES_OFF),
    /** Fat and slow: goes off once it has lost half its health, unless what took that killed it. From threat 30. */
    BLOATER("bloater", 50, 0.16, 3.0, Trait.GOES_OFF),
    /** A common one until it is dead; then the sacs on its back go off. From threat 45. */
    FESTERER("festerer", 30, 0.20, 3.0, Trait.GOES_OFF),
    /** Spits acid from a way off, and only bites up close. From threat 25. */
    SPITTER("spitter", 22, 0.20, 2.0, Trait.ONLY_BITES),
    /** Breathes fire up close, and does not burn. From threat 45. */
    SCORCHER("scorcher", 28, 0.20, 3.0, Trait.FIRE_PROOF),
    /** Wakes and calls all about at the sight of anyone, and keeps away from them. From threat 30. */
    SCREAMER("screamer", 24, 0.23, 2.0),
    /** A screamer gone further: its scream strikes, too. From threat 45. */
    RESONATOR("resonator", 28, 0.22, 2.0),
    /** Takes down walls, and smashes whoever it reaches, with its right arm. From threat 40. */
    BREAKER("breaker", 45, 0.18, 3.0, Trait.WIDE),
    /** What is left of a soldier fires what is left in the gun. From threat 60. */
    GUNNER("gunner", 30, 0.18, 4.0, Trait.CLIMBS),
    /** The mainstay of the water: stands on the bed in small groups, comes up at a noise and drags down whoever is there. From threat 0. */
    SUNKEN("sunken", 28, 0.15, 3.0, Trait.CLIMBS, Trait.OF_THE_WATER),
    /** The water's runner: swims round a noise, comes in from behind, claws once and is gone. On land it can only crawl. From threat 20. */
    FINNED("finned", 18, 0.12, 2.5, Trait.OF_THE_WATER, Trait.FLAT),
    /** Hangs at the top of the water like an empty life jacket, and goes off when anything touches it ({@link Floater}). From threat 15. */
    FLOATER("floater", 20, 0, 0, Trait.GOES_OFF, Trait.OF_THE_WATER),
    /** Its lamp over the water is a buoy's to look at; close by it calls those of the water ({@link Lurer}). From threat 30. */
    LURER("lurer", 22, 0.15, 3.0, Trait.OF_THE_WATER),
    /** Walks on the bed, and throws an anchor on a chain at boats and swimmers ({@link Hauler}). From threat 45. */
    HAULER("hauler", 50, 0.12, 5.0, Trait.WIDE, Trait.OF_THE_WATER);

    private enum Trait {
        /** It has an elite of its own. */
        HAS_ELITE,
        /** It breaks into a run when it has a target in sight. */
        SPRINTS,
        /** It leaps at a target a few blocks off. */
        LEAPS,
        /** It climbs ladders, and over walls on the others' backs. */
        CLIMBS,
        /** What it winds up to is going off (when is data, {@link dev.apoc.mobs.kind.Blast}): its sacs swell and flicker. */
        GOES_OFF,
        /** It never claws. */
        ONLY_BITES,
        FIRE_PROOF,
        /** Broader than the rest, though not than a door. */
        WIDE,
        /** It lives in the water, and hears only ({@link WaterInfected}). */
        OF_THE_WATER,
        /** It never stands: it swims, and on land it crawls ({@link Finned}). */
        FLAT
    }

    private final String id;
    private final float health;
    private final double speed;
    private final double damage;
    private final Set<Trait> traits;

    /**
     * @param id     the entity type's path
     * @param health vanilla health, which alone decides death (the core and the limbs are booked beside it)
     * @param speed  walking speed (a zombie's is 0.23)
     * @param damage a claw's damage
     */
    Archetype(String id, float health, double speed, double damage, Trait... traits) {
        this.id = id;
        this.health = health;
        this.speed = speed;
        this.damage = damage;
        this.traits = Set.of(traits);
    }

    public String id() {
        return id;
    }

    public float health() {
        return health;
    }

    public boolean hasElite() {
        return traits.contains(Trait.HAS_ELITE);
    }

    public boolean sprints() {
        return traits.contains(Trait.SPRINTS);
    }

    public boolean leaps() {
        return traits.contains(Trait.LEAPS);
    }

    public boolean climbs() {
        return traits.contains(Trait.CLIMBS);
    }

    public boolean goesOff() {
        return traits.contains(Trait.GOES_OFF);
    }

    public boolean onlyBites() {
        return traits.contains(Trait.ONLY_BITES);
    }

    public boolean fireProof() {
        return traits.contains(Trait.FIRE_PROOF);
    }

    public boolean ofTheWater() {
        return traits.contains(Trait.OF_THE_WATER);
    }

    public boolean flat() {
        return traits.contains(Trait.FLAT);
    }

    /** How wide it is; all that stand are a zombie's height, or two-high doors would stop them. */
    public float width() {
        return traits.contains(Trait.WIDE) ? 0.9F : 0.6F;
    }

    /** The id of this archetype's entity type, or of its elite's. */
    public String id(boolean elite) {
        return elite ? id + "_elite" : id;
    }

    /**
     * The attributes, an elite's too (it is strengthened when it draws: {@link Elite}). No armour: a hit lands as the
     * weapon deals it, so the benchmarks (design doc: five iron-sword hits to the trunk) hold.
     */
    public AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, health)
                .add(Attributes.MOVEMENT_SPEED, speed)
                .add(Attributes.ATTACK_DAMAGE, damage)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.FOLLOW_RANGE, 32);
    }
}
