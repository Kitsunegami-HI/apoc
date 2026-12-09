package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * What makes an elite (design decision 40, #88): the corroded infected, after vanilla's zombie leaders. Each archetype has
 * one, an entity type of its own ({@code <archetype>_elite}, in {@code #apoc:elite}) so apoc-raid's director can name it
 * in a spawn pool and count it against its per-region cap. How often they come is the director's elite share, scaled by
 * the regional difficulty and the players' own difficulty (apoc-raid, design decision 39).
 *
 * <p>Its numbers are the server config's ({@code [elites]}: health ×2, claw ×1.5, knockback resistance 0.5, 15
 * experience, abilities drawn 15 above the threat level, and how it calls for help), so play can tune them; its core and
 * limbs are its anatomy's ({@code data/apoc_mobs/apoc_mobs/anatomy/elite.json}: core 24, limbs 12). It starts from its
 * archetype's attributes and is {@linkplain #strengthen strengthened} when it draws, before it heals: it spawns at full
 * health, unlike vanilla 1.21.1's leaders, whose bonus health stayed empty. It never falls dormant, and grows crystals on
 * its right shoulder.
 */
public final class Elite {
    static final ResourceLocation HEALTH = ApocMobs.id("elite_health");
    static final ResourceLocation DAMAGE = ApocMobs.id("elite_damage");
    static final ResourceLocation KNOCKBACK = ApocMobs.id("elite_knockback");

    private Elite() {}

    /**
     * Gives {@code elite} the config's health and claw (times its total, threat level included) and knockback resistance.
     * Replaces what it had, so drawing again does not stack.
     */
    static void strengthen(Infected elite) {
        set(elite, Attributes.MAX_HEALTH, HEALTH, MobsConfig.eliteHealth() - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        set(elite, Attributes.ATTACK_DAMAGE, DAMAGE, MobsConfig.eliteDamage() - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        set(elite, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, MobsConfig.eliteKnockbackResistance(), AttributeModifier.Operation.ADD_VALUE);
    }

    private static void set(Infected elite, Holder<Attribute> attribute, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        AttributeInstance a = elite.getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(id);
        if (amount != 0) a.addPermanentModifier(new AttributeModifier(id, amount, op));
    }
}
