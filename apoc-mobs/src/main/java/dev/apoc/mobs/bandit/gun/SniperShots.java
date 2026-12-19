package dev.apoc.mobs.bandit.gun;

import dev.apoc.lib.event.NearMissEvent;
import dev.apoc.mobs.ApocMobs;
import java.util.Comparator;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Instant-hit (hitscan) resolution for sniper shots: warning shots graze just past the target for a {@link NearMissEvent}
 * with zero damage, while lethal shots check solid block cover first and otherwise strike immediately along the ray.
 */
public final class SniperShots {
    public static final ResourceKey<DamageType> SNIPER_ROUND_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("sniper_round"));
    public static final ResourceLocation ROUND_ID = ApocMobs.id("sniper_round");

    private record Struck(Entity entity, Vec3 at) {}

    private SniperShots() {}

    /** A point beside {@code foe} outside its hitbox graze radius yet well inside {@link NearMissEvent#RADIUS}. */
    public static Vec3 missPoint(Vec3 from, Vec3 targetPoint, LivingEntity foe, RandomSource random) {
        Vec3 ahead = targetPoint.subtract(from);
        if (ahead.lengthSqr() < 1e-6) ahead = new Vec3(0, 0, 1);
        Vec3 horizontal = new Vec3(ahead.x, 0, ahead.z);
        Vec3 right = horizontal.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : horizontal.cross(new Vec3(0, 1, 0)).normalize();
        double side = (random.nextBoolean() ? 1 : -1) * (foe.getBbWidth() * 0.5 + 0.75);
        return targetPoint.add(right.scale(side));
    }

    /**
     * Resolves an instant shot from {@code from} towards {@code aimAt}: stops at solid {@link ClipContext.Block#COLLIDER}
     * blocks, posts {@link NearMissEvent#along}, and when {@code !warning} damages the first non-allied entity struck.
     */
    public static void resolveRay(ServerLevel level, Mob shooter, Vec3 from, Vec3 aimAt, float damage, boolean warning) {
        Vec3 delta = aimAt.subtract(from);
        if (delta.lengthSqr() < 1e-6) return;
        Vec3 dir = delta.normalize();
        Vec3 far = from.add(dir.scale(delta.length() + 4.0));
        BlockHitResult wall = level.clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        Vec3 stop = wall.getType() == HitResult.Type.MISS ? far : wall.getLocation();
        if (warning) {
            NearMissEvent.along(level, from, stop, shooter, ROUND_ID, 0, e -> false);
            return;
        }
        Optional<Struck> first = level.getEntities(shooter, new AABB(from, stop).inflate(1),
                        e -> e.canBeHitByProjectile() && !e.isSpectator() && !shooter.isAlliedTo(e))
                .stream()
                .flatMap(e -> {
                    AABB box = e.getBoundingBox().inflate(e.getPickRadius());
                    Optional<Vec3> at = box.contains(from) ? Optional.of(from) : box.clip(from, stop);
                    return at.map(p -> new Struck(e, p)).stream();
                })
                .min(Comparator.comparingDouble(s -> s.at.distanceToSqr(from)));
        if (first.isPresent()) {
            Struck hit = first.get();
            Marker round = new Marker(EntityType.MARKER, level);
            round.setPos(hit.at.subtract(dir.scale(0.5)));
            round.setDeltaMovement(dir.scale(3));
            DamageSource source = new DamageSource(level.registryAccess().holderOrThrow(SNIPER_ROUND_DAMAGE), round, shooter);
            hit.entity.hurt(source, damage);
            NearMissEvent.along(level, from, hit.at, shooter, ROUND_ID, 0, e -> e == hit.entity);
        } else {
            NearMissEvent.along(level, from, stop, shooter, ROUND_ID, 0, e -> false);
        }
    }
}
