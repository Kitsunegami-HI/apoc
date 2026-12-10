package dev.apoc.medical.body;

import dev.apoc.medical.MedicalTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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

    /** Height bands of the player model, as fractions of the bounding box: legs below, then abdomen, chest, head. */
    static final double ABDOMEN_FROM = 0.375, CHEST_FROM = 0.5625, HEAD_FROM = 0.75;
    /** Beyond this fraction of the box width from the middle, a hit at trunk height is on an arm. */
    static final double ARM_FROM = 0.375;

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

    /**
     * The part a projectile strikes: where its last step of flight crosses the target's box, or the space around it that
     * counts as a hit, or else about where it passes nearest (a gun that makes up for lag strikes where the target was a
     * moment ago).
     */
    public static Part struck(LivingEntity target, Entity projectile) {
        AABB box = target.getBoundingBox();
        Vec3 from = projectile.position(), step = projectile.getDeltaMovement(), to = from.add(step);
        Vec3 hit = box.clip(from, to).or(() -> box.inflate(0.3).clip(from, to)).orElseGet(() -> {
            double along = step.lengthSqr() > 0 ? Mth.clamp(box.getCenter().subtract(from).dot(step) / step.lengthSqr(), 0, 1) : 0;
            Vec3 near = from.add(step.scale(along));
            return new Vec3(Mth.clamp(near.x, box.minX, box.maxX), Mth.clamp(near.y, box.minY, box.maxY), Mth.clamp(near.z, box.minZ, box.maxZ));
        });
        return at(target, hit);
    }

    /** The part at {@code point}, by height on the target's box and by side. */
    public static Part at(LivingEntity target, Vec3 point) {
        AABB box = target.getBoundingBox();
        double height = (point.y - box.minY) / Math.max(box.getYsize(), 1e-3);
        double side = side(target, point);
        if (height >= HEAD_FROM) return Part.HEAD;
        if (height >= ABDOMEN_FROM) {
            if (Math.abs(side) > box.getXsize() * ARM_FROM) return side > 0 ? Part.RIGHT_ARM : Part.LEFT_ARM;
            return height >= CHEST_FROM ? Part.CHEST : Part.ABDOMEN;
        }
        return side >= 0 ? Part.RIGHT_LEG : Part.LEFT_LEG;
    }

    /** How far {@code point} is to the target's right (negative: left), going by which way its body faces. */
    static double side(LivingEntity target, Vec3 point) {
        float yaw = target.yBodyRot * Mth.DEG_TO_RAD;
        double dx = point.x - target.getX(), dz = point.z - target.getZ();
        // Facing (-sin, cos); the right hand points to (-cos, -sin).
        return dx * -Mth.cos(yaw) + dz * -Mth.sin(yaw);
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
