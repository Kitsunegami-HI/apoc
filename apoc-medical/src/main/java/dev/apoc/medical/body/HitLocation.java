package dev.apoc.medical.body;

import dev.apoc.lib.body.BodyPart;
import dev.apoc.medical.MedicalTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Where a hit lands, as shares of the damage per part (by ordinal, summing to 1). Design doc, medical, parts and
 * injuries: projectiles by where they strike, melee at random weighted by part size, falls on the legs, fire and
 * explosions over the whole body, drowning and poison on the chest and abdomen. Which damage types count as which is
 * data: {@link MedicalTags}.
 */
public final class HitLocation {
    private HitLocation() {}

    /** Over every part by its size. Also what damage of no known kind does. */
    public static final float[] WHOLE_BODY = shares(Part.ALL);
    public static final float[] LEGS = shares(Part.LEFT_LEG, Part.RIGHT_LEG);
    public static final float[] TORSO = shares(Part.CHEST, Part.ABDOMEN);

    /** Shares for {@code source} hitting {@code target}. Not for {@link MedicalTags#PASSTHROUGH}, which skips the parts. */
    public static float[] of(LivingEntity target, DamageSource source) {
        if (source.is(MedicalTags.HITS_LEGS)) return LEGS;
        if (source.is(MedicalTags.HITS_TORSO)) return TORSO;
        if (source.is(MedicalTags.HITS_WHOLE_BODY)) return WHOLE_BODY;
        Entity direct = source.getDirectEntity();
        if (direct != null && source.is(MedicalTags.HITS_WHERE_STRUCK)) return only(struck(target, direct));
        if (direct instanceof LivingEntity && direct == source.getEntity()) return only(weighted(target.getRandom()));
        return WHOLE_BODY;
    }

    /** The part a projectile strikes: lib's {@link BodyPart#struck}, which apoc-guns asks too, so both find the same part. */
    public static Part struck(LivingEntity target, Entity projectile) {
        return Part.of(BodyPart.struck(target, projectile));
    }

    /** A part at random, each as likely as its share of the body. */
    public static Part weighted(RandomSource random) {
        float roll = random.nextFloat() * Part.BASE_TOTAL;
        for (Part p : Part.ALL) {
            roll -= p.baseMax();
            if (roll < 0) return p;
        }
        return Part.CHEST;
    }

    public static float[] only(Part part) {
        float[] shares = new float[Part.COUNT];
        shares[part.ordinal()] = 1;
        return shares;
    }

    private static float[] shares(Part... parts) {
        float total = 0;
        for (Part p : parts) total += p.baseMax();
        float[] shares = new float[Part.COUNT];
        for (Part p : parts) shares[p.ordinal()] = p.baseMax() / total;
        return shares;
    }
}
