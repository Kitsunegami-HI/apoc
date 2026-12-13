package dev.apoc.facility.weapon;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.SandbagBlock;
import java.util.Comparator;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Ballistic projectile fired by {@link EmplacementBlock} weapons: 40mm grenades (with minimum arming distance),
 * 82mm mortar shells (pure zero-drag indirect arc), and high-velocity recoilless rounds.
 */
public class OrdnanceProjectile extends Projectile {
    private static final double COVER_RADIUS = 2.5;
    private static final int MAX_AGE_TICKS = 240;

    private final EmplacementKind kind;
    private BlockPos originGun = BlockPos.ZERO;
    private double distanceTraveled;
    private int ageTicks;
    private boolean whistled;

    public OrdnanceProjectile(EntityType<? extends OrdnanceProjectile> type, Level level, EmplacementKind kind) {
        super(type, level);
        this.kind = kind;
    }

    public EmplacementKind kind() {
        return kind;
    }

    void setOriginGun(BlockPos originGun) {
        this.originGun = originGun.immutable();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        if (++ageTicks > MAX_AGE_TICKS || getY() < level().getMinBuildHeight() - 32) {
            if (!level().isClientSide) discard();
            return;
        }
        if (!level().isLoaded(blockPosition())) {
            if (!level().isClientSide) discard();
            return;
        }

        Vec3 vel = getDeltaMovement();
        Vec3 pos = position();

        if (level() instanceof ServerLevel serverLevel) {
            HitResult hit = traceStep(serverLevel, pos, vel);
            if (hit != null) {
                double travelToHit = distanceTraveled + pos.distanceTo(hit.getLocation());
                OrdnanceWeapons.handleImpact(serverLevel, this, hit, vel, travelToHit);
                discard();
                return;
            }
        }

        Vec3 nextPos = pos.add(vel);
        distanceTraveled += vel.length();
        setPos(nextPos.x, nextPos.y, nextPos.z);

        double drag = switch (kind) {
            case GRENADE_LAUNCHER -> 0.99;
            case MORTAR -> 1.0;
            case RECOILLESS_RIFLE -> 0.995;
        };
        double gravity = switch (kind) {
            case GRENADE_LAUNCHER -> 0.04;
            case MORTAR -> 0.05;
            case RECOILLESS_RIFLE -> 0.008;
        };
        Vec3 nextVel = vel.scale(drag).add(0.0, -gravity, 0.0);
        setDeltaMovement(nextVel);
        faceVelocity(nextVel);

        if (level().isClientSide) {
            spawnFlightEffects(vel, nextPos);
        }
    }

    private void spawnFlightEffects(Vec3 vel, Vec3 at) {
        switch (kind) {
            case GRENADE_LAUNCHER -> level().addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, 0.0, 0.01, 0.0);
            case MORTAR -> {
                level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, 0.0, 0.02, 0.0);
                if (!whistled && vel.y < -0.2) {
                    whistled = true;
                    level().playLocalSound(at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH,
                            SoundSource.PLAYERS, 0.5F, 0.6F, false);
                }
            }
            case RECOILLESS_RIFLE -> {
                level().addParticle(ParticleTypes.FLAME, at.x, at.y, at.z, 0.0, 0.0, 0.0);
                level().addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, 0.0, 0.02, 0.0);
            }
        }
    }

    private void faceVelocity(Vec3 vel) {
        double horiz = Math.hypot(vel.x, vel.z);
        if (horiz > 1.0e-5) {
            setYRot((float) (Mth.atan2(-vel.x, vel.z) * Mth.RAD_TO_DEG));
            setXRot((float) (-Mth.atan2(vel.y, horiz) * Mth.RAD_TO_DEG));
        }
    }

    private @Nullable HitResult traceStep(ServerLevel level, Vec3 pos, Vec3 vel) {
        double len = vel.length();
        if (len < 1.0e-6) return null;
        int steps = Math.max(1, Mth.ceil(len * 2.0));
        Vec3 step = vel.scale(1.0 / steps);
        Vec3 cur = pos;
        for (int i = 0; i < steps; i++) {
            Vec3 nxt = cur.add(step);
            BlockHitResult blockHit = raycastBlocks(level, originGun, cur, nxt);
            Vec3 entityEnd = blockHit == null ? nxt : blockHit.getLocation();
            EntityHitResult entityHit = raycastEntity(level, cur, entityEnd);
            if (entityHit != null) return entityHit;
            if (blockHit != null) return blockHit;
            cur = nxt;
        }
        return null;
    }

    static @Nullable BlockHitResult raycastBlocks(ServerLevel level, BlockPos originGun, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (l, at) -> {
            if (!l.isLoaded(at)) return null;
            BlockState state = l.getBlockState(at);
            if (at.equals(originGun) || (state.getBlock() instanceof SandbagBlock && at.closerThan(originGun, COVER_RADIUS))) {
                return null;
            }
            return state.getCollisionShape(l, at).clip(from, to, at.immutable());
        }, l -> null);
    }

    private @Nullable EntityHitResult raycastEntity(ServerLevel level, Vec3 from, Vec3 to) {
        Entity owner = getOwner();
        return level.getEntities(this, new AABB(from, to).inflate(0.5),
                        e -> !(e instanceof EmplacementSeat)
                                && (ageTicks >= 3 || e != owner)
                                && e.canBeHitByProjectile()
                                && !e.isSpectator())
                .stream()
                .flatMap(e -> {
                    AABB box = e.getBoundingBox().inflate(e.getPickRadius() + 0.15);
                    Optional<Vec3> hitAt = box.contains(from) ? Optional.of(from) : box.clip(from, to);
                    return hitAt.map(p -> new EntityHitResult(e, p)).stream();
                })
                .min(Comparator.comparingDouble(r -> r.getLocation().distanceToSqr(from)))
                .orElse(null);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("originX", originGun.getX());
        tag.putInt("originY", originGun.getY());
        tag.putInt("originZ", originGun.getZ());
        tag.putDouble("dist", distanceTraveled);
        tag.putInt("age", ageTicks);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        originGun = new BlockPos(tag.getInt("originX"), tag.getInt("originY"), tag.getInt("originZ"));
        distanceTraveled = tag.getDouble("dist");
        ageTicks = tag.getInt("age");
    }

    /** Estimates flat-ground mortar range in meters using the exact tick-by-tick gravity integration. */
    public static int estimateFlatMeters(float pitchXRot) {
        Vec3 v = Vec3.directionFromRotation(pitchXRot, 0.0F).scale(FacilityConfig.mortarSpeed());
        double x = 0.0;
        double y = 1.2;
        double vy = v.y;
        double vz = v.z;
        for (int t = 0; t < MAX_AGE_TICKS; t++) {
            x += vz;
            y += vy;
            vy -= 0.05;
            if (y <= 0.0 && vy < 0.0) break;
        }
        return (int) Math.round(Math.abs(x));
    }
}
