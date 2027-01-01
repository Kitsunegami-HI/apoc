package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.LyingPart;
import dev.apoc.mobs.entity.Ray;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Finds where a hit landed (design doc, mobs: arrows and bullets by their line of flight, melee by where the attacker
 * looked, and only a fully charged blow reaches the core). The core is a small box that turns and nods with the head; the
 * limbs are read off the bounding box. Everything here is server side and reads only what vanilla already syncs.
 */
public final class HitLocator {
    /** How far a projectile's hit box reaches past the target's (vanilla's projectiles test against it inflated so). */
    static final double PROJECTILE_MARGIN = 0.3;
    /**
     * How far into the body's box the core may still be struck: it sits proud of the forehead, so from the front the
     * line meets it first; from behind or the side it would have to pass through the head.
     */
    static final double CORE_DEPTH = 0.1;
    /** Arrows and bullets: the damage types placed by the line of flight of what dealt them. Guns' are none of vanilla's projectiles. */
    public static final TagKey<DamageType> STRUCK = TagKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("hits_where_struck"));
    /** The damage types that strike the core wherever they land: the rounds made to break it. */
    public static final TagKey<DamageType> STRIKES_CORE = TagKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("strikes_core"));
    /** Plain melee: the damage types placed by the attacker's line of sight. */
    public static final TagKey<DamageType> MELEE = TagKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("melee"));
    /** Above this share of the box's height is the head. */
    static final double HEAD_FROM = 0.75;
    /** The head's middle over its pivot, along the head's own up, and its edge (blocks): the model's cube. */
    private static final Vec3 HEAD_CENTRE = new Vec3(0, 0.25, 0);
    private static final double HEAD_SIZE = 0.5;
    /**
     * Where the head's pivot is while lying or crawling, from the feet (blocks, along the body's facing): at the front of
     * a body flat on the ground, the head raised to look ahead. The model draws it there.
     */
    public static final Vec3 LYING_NECK = new Vec3(0, 0.125, 0);

    private HitLocator() {}

    public static Hit locate(LivingEntity target, Anatomy anatomy, AnatomyState state, DamageSource source) {
        DamageCategory category = DamageCategory.of(source);
        // Blasts have no line to follow, even when a fireball or a firework is what went off.
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return new Hit(source, Hit.Where.UNAIMED, null, category);
        if (source.is(STRIKES_CORE)) return new Hit(source, Hit.Where.CORE, null, category);
        if (target instanceof Ray ray) return new Hit(source, ray.coreHit() ? Hit.Where.CORE : Hit.Where.TRUNK, null, category);
        Entity direct = source.getDirectEntity();
        if (direct != null && source.is(STRUCK)) {
            // The step it took this tick, from a little behind to well past where it struck. A dispenser's arrow has no
            // owner (it is its own cause); it is placed all the same.
            Vec3 at = direct.position();
            Vec3 step = direct.getDeltaMovement();
            if (step.lengthSqr() < 1e-4) step = target.getBoundingBox().getCenter().subtract(at);
            return onLine(target, anatomy, state, source, category, at.subtract(step), at.add(step.scale(2)), true, true);
        }
        // Plain melee only (#apoc_mobs:melee): thorns, sonic booms, beams and the like come from a living thing too, but
        // not along its line of sight.
        if (source.is(MELEE) && direct instanceof LivingEntity attacker) {
            // Whom a blow at somebody else only sweeps along it finds on the trunk, though he stands in line behind.
            if (Strikes.swept(attacker, target)) return new Hit(source, Hit.Where.TRUNK, null, category);
            // Unawares, the head is as good as the core, from any side.
            if (Strikes.ambushes(attacker, target)) return new Hit(source, Hit.Where.CORE, anatomy.limbs().isPresent() ? Limb.HEAD : null, category);
            Vec3 eye = attacker.getEyePosition(), to = sight(attacker, target);
            // Only players charge a blow; NeoForge resets the charge after the attack's damage events, so it reads true here.
            boolean charged = attacker instanceof Player player && player.getAttackStrengthScale(0.5F) >= anatomy.core().meleeCharge();
            // A line that misses the target is a sweep or a lagging swing: the trunk.
            return onLine(target, anatomy, state, source, category, eye, to, charged, false);
        }
        return new Hit(source, Hit.Where.UNAIMED, null, category);
    }

    /** Where {@code attacker}'s line of sight ends, a little past {@code target}. */
    private static Vec3 sight(LivingEntity attacker, LivingEntity target) {
        return attacker.getEyePosition().add(attacker.getViewVector(1.0F).scale(attacker.distanceTo(target) + 3));
    }

    /** Whether {@code attacker} looks at {@code target}'s head: an infected's (the core is in it) wherever it is now, anybody else's in the top quarter of the box. */
    static boolean atHead(LivingEntity target, LivingEntity attacker) {
        Vec3 eye = attacker.getEyePosition(), to = sight(attacker, target);
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy != null && anatomy.limbs().isPresent()) {
            DamageSource any = attacker.damageSources().generic();
            return onLine(target, anatomy, Anatomies.state(target), any, DamageCategory.NONE, eye, to, true, false).limb() == Limb.HEAD;
        }
        AABB box = target.getBoundingBox();
        return box.clip(eye, to).filter(at -> at.y >= box.minY + box.getYsize() * HEAD_FROM).isPresent();
    }

    /**
     * The part the line from {@code from} to {@code to} strikes. The core only if it may, and only where it shows: the
     * line must reach the core before it has gone {@link #CORE_DEPTH} into the body, so a blow or a shot through the
     * back or the side of the head does not count (design doc: the core is in the forehead). Otherwise the head or the
     * limb where the line meets the body, or the trunk. A stump is the trunk too, but for the blow that made it: what
     * else of a shot lands there still counts for the limb.
     */
    static Hit onLine(LivingEntity target, Anatomy anatomy, AnatomyState state, DamageSource source, DamageCategory category,
                      Vec3 from, Vec3 to, boolean coreAllowed, boolean nearestIfMissed) {
        LyingPart on = target instanceof Infected infected ? infected.met(from, to) : null;
        AABB box = on != null ? on.getBoundingBox() : target.getBoundingBox();
        if (coreAllowed && reachesCore(coreBox(target, anatomy.core()), box, from, to)) {
            return new Hit(source, Hit.Where.CORE, anatomy.limbs().isPresent() ? Limb.HEAD : null, category);
        }
        if (anatomy.limbs().isEmpty()) return new Hit(source, Hit.Where.TRUNK, null, category);
        if (on != null) return part(state, source, category, on.limb());
        if (lying(target)) {
            // Its own box is only as long as it is wide, round the head; what trails out of it has boxes of its own (LyingPart).
            AABB skull = headBox(target, anatomy.core());
            boolean head = skull.contains(from) || skull.clip(from, to).isPresent();
            return part(state, source, category, head ? Limb.HEAD : null);
        }
        Vec3 point = box.clip(from, to).or(() -> box.inflate(PROJECTILE_MARGIN).clip(from, to)).orElse(null);
        if (point == null) {
            if (!nearestIfMissed) return new Hit(source, Hit.Where.TRUNK, null, category);
            point = closest(box, from, to);
        }
        return part(state, source, category, limbAt(target, anatomy.limbs().get(), point));
    }

    /** A hit on {@code limb}, or on the trunk where there is none (any more). */
    private static Hit part(AnatomyState state, DamageSource source, DamageCategory category, @Nullable Limb limb) {
        boolean there = limb != null && (!state.limb(limb).gone() || state.blow != null && state.blow.struck(limb));
        return new Hit(source, there ? Hit.Where.LIMB : Hit.Where.TRUNK, there ? limb : null, category);
    }

    /** Whether the line meets the core before it is {@link #CORE_DEPTH} into the body's box (or meets it outside the box). */
    static boolean reachesCore(AABB core, AABB body, Vec3 from, Vec3 to) {
        Vec3 coreIn = core.contains(from) ? from : core.clip(from, to).orElse(null);
        if (coreIn == null) return false;
        Vec3 bodyIn = body.clip(from, to).orElse(null);
        return bodyIn == null || from.distanceTo(coreIn) <= from.distanceTo(bodyIn) + CORE_DEPTH;
    }

    /** The head or the limb at {@code point}, by height on the box and by side; null for the trunk. */
    static @Nullable Limb limbAt(LivingEntity target, Anatomy.Limbs limbs, Vec3 point) {
        AABB box = target.getBoundingBox();
        double height = (point.y - box.minY) / Math.max(box.getYsize(), 1e-3);
        double side = side(target, point);
        if (height < limbs.legTop()) return side >= 0 ? Limb.RIGHT_LEG : Limb.LEFT_LEG;
        if (height >= HEAD_FROM) return Limb.HEAD;
        if (Math.abs(side) > box.getXsize() * limbs.armFrom()) return side > 0 ? Limb.RIGHT_ARM : Limb.LEFT_ARM;
        return null;
    }

    /** How far {@code point} is to the target's right (negative: left), going by which way its body faces. */
    static double side(LivingEntity target, Vec3 point) {
        float yaw = target.yBodyRot * Mth.DEG_TO_RAD;
        double dx = point.x - target.getX(), dz = point.z - target.getZ();
        // Facing (-sin, cos); the right hand points to (-cos, -sin).
        return dx * -Mth.cos(yaw) + dz * -Mth.sin(yaw);
    }

    /** The core's box, where it is now. */
    public static AABB coreBox(LivingEntity target, Anatomy.Core core) {
        Vec3 c = coreCentre(target, core);
        double r = core.size() * target.getAgeScale() * target.getScale() / 2;
        return new AABB(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r);
    }

    /** The core's centre: the neck along the body's facing, then the offset along the head's (turned and nodded). */
    public static Vec3 coreCentre(LivingEntity target, Anatomy.Core core) {
        if (target instanceof Ray ray) return ray.belly(core.offset());
        return onHead(target, core, core.offset());
    }

    /** The head's box, where it is now, as if it were square to the world. */
    static AABB headBox(LivingEntity target, Anatomy.Core core) {
        double edge = HEAD_SIZE * target.getAgeScale() * target.getScale();
        return AABB.ofSize(onHead(target, core, HEAD_CENTRE), edge, edge, edge);
    }

    /** The middle of {@code limb}, about where it is (or was), for what is seen and heard of it. */
    static Vec3 centre(LivingEntity target, Anatomy anatomy, Limb limb) {
        if (limb == Limb.HEAD) return onHead(target, anatomy.core(), HEAD_CENTRE);
        double side = (limb == Limb.RIGHT_ARM || limb == Limb.RIGHT_LEG ? 1 : -1) * (limb.isArm() ? 0.36 : 0.12);
        double up = limb.isArm() ? 1.1 : 0.37;
        // Lying, the body trails behind the neck.
        Vec3 at = lying(target) ? new Vec3(side, lyingNeck(target).y, up - anatomy.core().neck().y) : new Vec3(side, up, 0);
        Vec3 to = lying(target) ? askew((Infected) target, at) : alongBody(target.yBodyRot, at);
        return target.position().add(to.scale(target.getAgeScale() * target.getScale()));
    }

    /** A place on the head, given from its pivot along its facing. */
    private static Vec3 onHead(LivingEntity target, Anatomy.Core core, Vec3 from) {
        float scale = target.getAgeScale() * target.getScale();
        Vec3 neck = lying(target) ? lyingNeck(target) : core.neck();
        Vec3 pivot = target.position().add(alongBody(target.yBodyRot, neck).scale(scale));
        return pivot.add(alongHead(target.getYHeadRot(), target instanceof Infected infected ? infected.nod() : target.getXRot(), from).scale(scale));
    }

    /** {@link #LYING_NECK}, or as much higher as {@code target} lies ({@link Infected#lies()}). */
    private static Vec3 lyingNeck(LivingEntity target) {
        return target instanceof Infected infected ? LYING_NECK.with(Direction.Axis.Y, infected.lies()) : LYING_NECK;
    }

    /**
     * Whether the body is down on the ground (crawling on its stumps, playing dead), where the limbs are not read off the
     * box. By its pose, as its box is: a leg shot off lets it down on its next tick, not between two pellets of the shot.
     */
    static boolean lying(LivingEntity target) {
        return target instanceof Infected && target.getPose() == Pose.SWIMMING;
    }

    /** {@code v} (x right, y up, z forward) turned to a body facing {@code yaw}. */
    public static Vec3 alongBody(float yaw, Vec3 v) {
        double s = Mth.sin(yaw * Mth.DEG_TO_RAD), c = Mth.cos(yaw * Mth.DEG_TO_RAD);
        return new Vec3(-c * v.x - s * v.z, v.y, -s * v.x + c * v.z);
    }

    /** {@code v} (x right, y up, z forward, from its feet) on the body of one that lies, which may swim up or down, round its neck ({@link Infected#bodyPitch}). */
    public static Vec3 askew(Infected of, Vec3 v) {
        return LYING_NECK.add(alongHead(of.yBodyRot, of.bodyPitch(), v.subtract(LYING_NECK)));
    }

    /** {@code v} (x right, y up, z forward) turned to a head facing {@code yaw} and pitched {@code pitch} (down positive). */
    static Vec3 alongHead(float yaw, float pitch, Vec3 v) {
        double sy = Mth.sin(yaw * Mth.DEG_TO_RAD), cy = Mth.cos(yaw * Mth.DEG_TO_RAD);
        double sp = Mth.sin(pitch * Mth.DEG_TO_RAD), cp = Mth.cos(pitch * Mth.DEG_TO_RAD);
        Vec3 right = new Vec3(-cy, 0, -sy);
        Vec3 up = new Vec3(-sy * sp, cp, cy * sp);
        Vec3 forward = new Vec3(-sy * cp, -sp, cy * cp);
        return right.scale(v.x).add(up.scale(v.y)).add(forward.scale(v.z));
    }

    /** The point of {@code box} nearest where the line passes its middle: for a line that just misses it (latency, sweeps). */
    static Vec3 closest(AABB box, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        double along = way.lengthSqr() > 0 ? Mth.clamp(box.getCenter().subtract(from).dot(way) / way.lengthSqr(), 0, 1) : 0;
        Vec3 by = from.add(way.scale(along));
        return new Vec3(Mth.clamp(by.x, box.minX, box.maxX), Mth.clamp(by.y, box.minY, box.maxY), Mth.clamp(by.z, box.minZ, box.maxZ));
    }
}
