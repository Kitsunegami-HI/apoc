package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Persistent non-colliding area hazard created by Molotov cocktails (and extensible to smoke / CS gas clouds in Batch 2).
 */
public class HazardZoneEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(
            HazardZoneEntity.class, EntityDataSerializers.FLOAT);

    private int remainingTicks = 200;
    private float damagePerPulse = 4.0F;
    private @Nullable UUID ownerUuid;

    public HazardZoneEntity(EntityType<? extends HazardZoneEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static HazardZoneEntity molotov(
            ServerLevel level, Vec3 center, @Nullable Entity owner, double radius, int durationTicks) {
        HazardZoneEntity zone = new HazardZoneEntity(Ordnance.HAZARD_ZONE.get(), level);
        zone.setPos(center.x, center.y, center.z);
        zone.entityData.set(DATA_RADIUS, (float) radius);
        zone.remainingTicks = durationTicks;
        zone.damagePerPulse = OrdnanceSpec.MOLOTOV.maxDamage;
        zone.ownerUuid = owner == null ? null : owner.getUUID();
        return zone;
    }

    public float radius() {
        return entityData.get(DATA_RADIUS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_RADIUS, 3.5F);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            float r = radius();
            for (int i = 0; i < 6; i++) {
                double ang = random.nextDouble() * Math.TAU;
                double dist = Math.sqrt(random.nextDouble()) * r;
                level().addParticle(ParticleTypes.FLAME,
                        getX() + Math.cos(ang) * dist,
                        getY() + 0.08 + random.nextDouble() * 0.2,
                        getZ() + Math.sin(ang) * dist,
                        0.0, 0.025, 0.0);
            }
            if (tickCount % 3 == 0) {
                double ang = random.nextDouble() * Math.TAU;
                double dist = Math.sqrt(random.nextDouble()) * (r * 0.8);
                level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        getX() + Math.cos(ang) * dist,
                        getY() + 0.3,
                        getZ() + Math.sin(ang) * dist,
                        0.0, 0.035, 0.0);
            }
            return;
        }

        if (!(level() instanceof ServerLevel serverLevel)) return;
        if (remainingTicks <= 0) {
            discard();
            return;
        }
        remainingTicks--;

        float r = radius();
        if (tickCount % 10 == 1) {
            Vec3 center = position();
            AABB box = new AABB(center.x - r, center.y - 1.2, center.z - r, center.x + r, center.y + 2.4, center.z + r);
            double rSq = r * r;
            Entity owner = OrdnanceBlast.resolveOwner(serverLevel, ownerUuid);
            for (Entity target : serverLevel.getEntities(this, box,
                    e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
                double dx = target.getX() - center.x;
                double dz = target.getZ() - center.z;
                if (dx * dx + dz * dz > rSq) continue;
                if (Explosion.getSeenPercent(center.add(0, 0.25, 0), target) <= 0.0F) continue;
                target.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.MOLOTOV_FIRE, owner), damagePerPulse);
                target.igniteForSeconds(5);
            }
        }
        if (tickCount % 20 == 1) {
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.85F, 0.9F + random.nextFloat() * 0.2F);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Radius")) entityData.set(DATA_RADIUS, tag.getFloat("Radius"));
        remainingTicks = tag.getInt("RemainingTicks");
        if (tag.contains("Damage")) damagePerPulse = tag.getFloat("Damage");
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Radius", radius());
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putFloat("Damage", damagePerPulse);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
    }
}
