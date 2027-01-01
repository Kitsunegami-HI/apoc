package dev.apoc.mobs.threat;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * What being far out makes of an infected's numbers, on top of its threat level's: {@code [farEnd]} says what they are at the
 * far end, and {@link Peril} how much of the way there it is. What it can do there is the ladder's ({@link AbilityLadder}).
 */
public final class FarEnd {
    private static final ResourceLocation ID = ApocMobs.id("far_out");

    private FarEnd() {}

    public static void strengthen(LivingEntity mob, float peril) {
        set(mob, Attributes.MAX_HEALTH, Peril.times(peril, MobsConfig.farHealth()) - 1, Operation.ADD_MULTIPLIED_TOTAL);
        set(mob, Attributes.ATTACK_DAMAGE, Peril.times(peril, MobsConfig.farDamage()) - 1, Operation.ADD_MULTIPLIED_TOTAL);
        // A mob covers ground by the square of this: vanilla takes it for how hard it pushes and for how far it leans, too.
        set(mob, Attributes.MOVEMENT_SPEED, Math.sqrt(Peril.times(peril, MobsConfig.farPace())) - 1, Operation.ADD_MULTIPLIED_TOTAL);
        set(mob, Attributes.FOLLOW_RANGE, Peril.times(peril, MobsConfig.farSight()) - 1, Operation.ADD_MULTIPLIED_TOTAL);
        set(mob, Attributes.ARMOR, peril * MobsConfig.farArmor(), Operation.ADD_VALUE);
        set(mob, Attributes.KNOCKBACK_RESISTANCE, peril * MobsConfig.farKnockbackResistance(), Operation.ADD_VALUE);
    }

    /** How many times as much its core takes as near the origin. */
    public static float core(float peril) {
        return (float) Peril.times(peril, MobsConfig.farCore());
    }

    private static void set(LivingEntity mob, Holder<Attribute> attribute, double by, Operation how) {
        AttributeInstance a = mob.getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(ID);
        if (by != 0) a.addPermanentModifier(new AttributeModifier(ID, by, how));
    }
}
