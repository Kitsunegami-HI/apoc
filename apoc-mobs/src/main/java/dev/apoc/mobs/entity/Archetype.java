package dev.apoc.mobs.entity;

import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;

/**
 * The kinds of infected (design doc, mobs, archetypes). Each is an entity type of its own, and so is its elite (design
 * decision 40: {@code <id>_elite}); all of them share one model and one class, {@link Infected}. Variants (frost,
 * crawling ambushers, outfits) are data, later. The ids are neutral: the pack's language files give them their names.
 *
 * @param id     the entity type's path
 * @param health vanilla health, which alone decides death (the core and the limbs are booked beside it)
 * @param speed  walking speed (a zombie's is 0.23)
 * @param damage a claw's damage
 * @param sprints whether it breaks into a run when it has a target in sight
 * @param leaps  whether it leaps at a target a few blocks off
 */
public enum Archetype {
    /** The mainstay: slow, in numbers. From threat 0. (Breaking doors is an ability, drawn by threat level.) */
    SHAMBLER("shambler", 30, 0.20, 3.0, false, false),
    /** Fast and light: sprints at what it sees and leaps the last stretch. From threat 20. */
    RUNNER("runner", 20, 0.26, 2.5, true, true);

    private final String id;
    private final float health;
    private final double speed;
    private final double damage;
    private final boolean sprints;
    private final boolean leaps;

    Archetype(String id, float health, double speed, double damage, boolean sprints, boolean leaps) {
        this.id = id;
        this.health = health;
        this.speed = speed;
        this.damage = damage;
        this.sprints = sprints;
        this.leaps = leaps;
    }

    public String id() {
        return id;
    }

    public float health() {
        return health;
    }

    public boolean sprints() {
        return sprints;
    }

    public boolean leaps() {
        return leaps;
    }

    /** The id of this archetype's entity type, or of its elite's. */
    public String id(boolean elite) {
        return elite ? id + "_elite" : id;
    }

    /**
     * The attributes. No armour: a hit lands as the weapon deals it, so the benchmarks (design doc: five iron-sword hits
     * to the trunk) hold. An elite has {@link Elite#HEALTH} times the health, {@link Elite#DAMAGE} times the claw and
     * {@link Elite#KNOCKBACK_RESISTANCE}.
     */
    public AttributeSupplier.Builder attributes(boolean elite) {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, elite ? health * Elite.HEALTH : health)
                .add(Attributes.MOVEMENT_SPEED, speed)
                .add(Attributes.ATTACK_DAMAGE, elite ? damage * Elite.DAMAGE : damage)
                .add(Attributes.KNOCKBACK_RESISTANCE, elite ? Elite.KNOCKBACK_RESISTANCE : 0)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.FOLLOW_RANGE, 32);
    }
}
