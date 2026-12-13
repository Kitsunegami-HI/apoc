package dev.apoc.lib.body;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The seven parts of a body, and which one a shot strikes (design doc, medical, parts and injuries). Shared so that every
 * mod asking where a bullet struck gets the same part: apoc-medical books the damage there, apoc-guns asks whether
 * armour covers it. Measured on the target's box, so it fits anything shaped about like a player.
 */
public enum BodyPart {
    HEAD, CHEST, ABDOMEN, LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG;

    /** Height bands of the player model, as fractions of the bounding box: legs below, then abdomen, chest, head. */
    public static final double ABDOMEN_FROM = 0.375, CHEST_FROM = 0.5625, HEAD_FROM = 0.75;
    /** Beyond this fraction of the box width from the middle, a hit at trunk height is on an arm. */
    public static final double ARM_FROM = 0.375;
    /** Around the box, this far out still counts as a hit. */
    public static final double GRAZE = 0.3;

    /**
     * The part a projectile strikes: where its last step of flight crosses the target's box, or the space around it that
     * counts as a hit, or else about where it passes nearest (a gun that makes up for lag strikes where the target was a
     * moment ago).
     */
    public static BodyPart struck(LivingEntity target, Entity projectile) {
        return at(target, strikePoint(target.getBoundingBox(), projectile.position(), projectile.getDeltaMovement()));
    }

    /** The part at {@code point}, by height on the target's box and by side, going by which way its body faces. */
    public static BodyPart at(LivingEntity target, Vec3 point) {
        return at(target.getBoundingBox(), target.getX(), target.getZ(), target.yBodyRot, point);
    }

    /** Where a flight from {@code from} along {@code step} strikes {@code box}, as {@link #struck} finds it. */
    public static Vec3 strikePoint(AABB box, Vec3 from, Vec3 step) {
        Vec3 to = from.add(step);
        return box.clip(from, to).or(() -> box.inflate(GRAZE).clip(from, to)).orElseGet(() -> {
            double along = step.lengthSqr() > 0 ? Mth.clamp(box.getCenter().subtract(from).dot(step) / step.lengthSqr(), 0, 1) : 0;
            Vec3 near = from.add(step.scale(along));
            return new Vec3(Mth.clamp(near.x, box.minX, box.maxX), Mth.clamp(near.y, box.minY, box.maxY), Mth.clamp(near.z, box.minZ, box.maxZ));
        });
    }

    /**
     * The part at {@code point} on a body standing in {@code box} at ({@code x}, {@code z}) and facing {@code bodyYaw}
     * (degrees, as an entity's body rotation).
     */
    public static BodyPart at(AABB box, double x, double z, float bodyYaw, Vec3 point) {
        double height = (point.y - box.minY) / Math.max(box.getYsize(), 1e-3);
        double side = side(x, z, bodyYaw, point);
        if (height >= HEAD_FROM) return HEAD;
        if (height >= ABDOMEN_FROM) {
            if (Math.abs(side) > box.getXsize() * ARM_FROM) return side > 0 ? RIGHT_ARM : LEFT_ARM;
            return height >= CHEST_FROM ? CHEST : ABDOMEN;
        }
        return side >= 0 ? RIGHT_LEG : LEFT_LEG;
    }

    /** How far {@code point} is to the right (negative: left) of a body at ({@code x}, {@code z}) facing {@code bodyYaw}. */
    public static double side(double x, double z, float bodyYaw, Vec3 point) {
        float yaw = bodyYaw * Mth.DEG_TO_RAD;
        double dx = point.x - x, dz = point.z - z;
        // Facing (-sin, cos); the right hand points to (-cos, -sin).
        return dx * -Mth.cos(yaw) + dz * -Mth.sin(yaw);
    }

    /** The torso: chest or abdomen. */
    public boolean torso() {
        return this == CHEST || this == ABDOMEN;
    }

    public boolean arm() {
        return this == LEFT_ARM || this == RIGHT_ARM;
    }

    public boolean leg() {
        return this == LEFT_LEG || this == RIGHT_LEG;
    }
}
