package dev.apoc.mobs.entity;

/**
 * What makes an elite (design decision 40, #88): the corroded infected, after vanilla's zombie leader. Each archetype has
 * one, an entity type of its own ({@code <archetype>_elite}, in {@code #apoc:elite}) so apoc-raid's director can name it
 * in a spawn pool and count it against its per-region cap. How often they come is the director's elite share, scaled by
 * the local difficulty where it spawns and the players' own difficulty (apoc-raid, design decision 39).
 *
 * <p>Its numbers are here; its core and limbs are in its anatomy ({@code data/apoc_mobs/apoc_mobs/anatomy/elite.json}:
 * core 24, limbs 12), and how it calls for help and how far its threat level is raised are in the server config. It
 * never falls dormant, spawns at full health (unlike vanilla 1.21.1's leaders, whose bonus health stayed empty), and
 * grows crystals on its right shoulder.
 */
public final class Elite {
    /** Times the archetype's health: a shambler's 30 becomes 60, five iron-sword hits to the trunk become ten. */
    public static final float HEALTH = 2;
    /** Times the archetype's claw. */
    public static final double DAMAGE = 1.5;
    /** Half of knockback shrugged off. */
    public static final double KNOCKBACK_RESISTANCE = 0.5;
    /** Experience dropped (an infected's is 5). */
    public static final int XP = 15;

    private Elite() {}
}
