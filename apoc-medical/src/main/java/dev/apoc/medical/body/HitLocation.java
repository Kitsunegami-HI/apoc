package dev.apoc.medical.body;

import dev.apoc.lib.body.BodyPart;
import dev.apoc.medical.MedicalTags;
import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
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
     * Per-part line-of-sight exposure (1 exposed, 0 occluded) from {@code source.getSourcePosition()} to seven sample
     * points on {@code target}'s bounding box. Guarantees at least one exposed part via nearest-point fallback so a
     * corner-grazing blast never drops to zero.
     */
    public static float[] exposure(LivingEntity target, DamageSource source) {
        float[] out = new float[Part.COUNT];
        Vec3 origin = source.getSourcePosition();
        if (origin == null) {
            Arrays.fill(out, 1.0F);
            return out;
        }
        AABB box = target.getBoundingBox();
        double h = box.getYsize();
        double w = box.getXsize();
        double cx = target.getX();
        double cz = target.getZ();
        float yaw = target.yBodyRot * Mth.DEG_TO_RAD;
        // Facing (-sin, cos); right hand points to (-cos, -sin), matching BodyPart#side.
        double rx = -Mth.cos(yaw);
        double rz = -Mth.sin(yaw);
        Vec3[] points = new Vec3[Part.COUNT];
        points[Part.HEAD.ordinal()] = new Vec3(cx, box.minY + h * 0.88, cz);
        points[Part.CHEST.ordinal()] = new Vec3(cx, box.minY + h * 0.66, cz);
        points[Part.ABDOMEN.ordinal()] = new Vec3(cx, box.minY + h * 0.47, cz);
        points[Part.RIGHT_ARM.ordinal()] = new Vec3(cx + rx * w * 0.45, box.minY + h * 0.64, cz + rz * w * 0.45);
        points[Part.LEFT_ARM.ordinal()] = new Vec3(cx - rx * w * 0.45, box.minY + h * 0.64, cz - rz * w * 0.45);
        points[Part.RIGHT_LEG.ordinal()] = new Vec3(cx + rx * w * 0.20, box.minY + h * 0.20, cz + rz * w * 0.20);
        points[Part.LEFT_LEG.ordinal()] = new Vec3(cx - rx * w * 0.20, box.minY + h * 0.20, cz - rz * w * 0.20);

        float sum = 0.0F;
        for (int i = 0; i < Part.COUNT; i++) {
            HitResult hit = target.level().clip(new ClipContext(
                    origin, points[i], ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
            if (hit.getType() == HitResult.Type.MISS) {
                out[i] = 1.0F;
                sum += 1.0F;
            }
        }
        if (sum <= 0.0F) {
            Vec3 clamped = new Vec3(
                    Mth.clamp(origin.x, box.minX, box.maxX),
                    Mth.clamp(origin.y, box.minY, box.maxY),
                    Mth.clamp(origin.z, box.minZ, box.maxZ));
            Part nearest = Part.of(BodyPart.at(target, clamped));
            out[nearest.ordinal()] = 1.0F;
        }
        return out;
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
