package dev.apoc.gear.ordnance;

import dev.apoc.fx.Envelope;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.Smokes;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.FireEvent;
import dev.apoc.lib.event.NoiseEvent;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Persistent non-colliding area hazard created by Molotov cocktails, tactical smoke canisters, and CS tear gas grenades.
 * Its apoc-fx smoke lives exactly as long as the zone is in the level: gone with it (discarded, unloaded with its chunk),
 * spawned again with the time left if it is lost while the zone still has time. Pulses go by the zone's saved age, so a
 * reload neither skips nor repeats one.
 */
public class HazardZoneEntity extends Entity {
    public enum Kind {
        FIRE,
        SMOKE_WHITE,
        SMOKE_GREEN,
        SMOKE_RED,
        SMOKE_GREY,
        CS_GAS,
        WHITE_PHOSPHORUS;

        public boolean isCloud() {
            return this != FIRE;
        }

        public boolean isTearGas() {
            return this == CS_GAS;
        }

        public boolean isWhitePhosphorus() {
            return this == WHITE_PHOSPHORUS;
        }

        public int rgb() {
            return switch (this) {
                case SMOKE_WHITE -> 0xE4E8EC;
                case SMOKE_GREEN -> 0x46BE64;
                case SMOKE_RED -> 0xDC483E;
                case SMOKE_GREY -> 0xB8B6AE;
                case CS_GAS -> 0xC6D286;
                case WHITE_PHOSPHORUS -> 0xF5F7FA;
                default -> 0xFF8822;
            };
        }
    }

    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(
            HazardZoneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> DATA_KIND = SynchedEntityData.defineId(
            HazardZoneEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_AGE = SynchedEntityData.defineId(
            HazardZoneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DURATION = SynchedEntityData.defineId(
            HazardZoneEntity.class, EntityDataSerializers.INT);

    private int remainingTicks = 200;
    private float damagePerPulse = 4.0F;
    private @Nullable UUID ownerUuid;
    private int smokeHandle;

    public HazardZoneEntity(EntityType<? extends HazardZoneEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static HazardZoneEntity molotov(
            ServerLevel level, Vec3 center, OrdnanceBlast.OrdnanceOwner owner, double radius, int durationTicks) {
        HazardZoneEntity zone = new HazardZoneEntity(Ordnance.HAZARD_ZONE.get(), level);
        zone.setPos(center.x, center.y, center.z);
        zone.entityData.set(DATA_KIND, (byte) Kind.FIRE.ordinal());
        zone.entityData.set(DATA_RADIUS, (float) radius);
        zone.entityData.set(DATA_DURATION, durationTicks);
        zone.entityData.set(DATA_AGE, 0);
        zone.remainingTicks = durationTicks;
        zone.damagePerPulse = OrdnanceSpec.MOLOTOV.maxDamage;
        zone.ownerUuid = owner.uuid();
        return zone;
    }

    public static HazardZoneEntity cloud(
            ServerLevel level, Vec3 center, @Nullable Entity owner, Kind kind, double radius, int durationTicks) {
        HazardZoneEntity zone = new HazardZoneEntity(Ordnance.HAZARD_ZONE.get(), level);
        zone.setPos(center.x, center.y, center.z);
        zone.entityData.set(DATA_KIND, (byte) kind.ordinal());
        zone.entityData.set(DATA_RADIUS, (float) radius);
        zone.entityData.set(DATA_DURATION, durationTicks);
        zone.entityData.set(DATA_AGE, 0);
        zone.remainingTicks = durationTicks;
        zone.damagePerPulse = kind.isTearGas() ? 1.0F : (kind.isWhitePhosphorus() ? 3.5F : 0.0F);
        zone.ownerUuid = owner == null ? null : owner.getUUID();
        return zone;
    }

    public static HazardZoneEntity whitePhosphorus(
            ServerLevel level, Vec3 center, @Nullable Entity owner, double radius, int durationTicks) {
        return cloud(level, center, owner, Kind.WHITE_PHOSPHORUS, radius, durationTicks);
    }

    public float radius() {
        return entityData.get(DATA_RADIUS);
    }

    public Kind kind() {
        int idx = entityData.get(DATA_KIND) & 0xFF;
        Kind[] all = Kind.values();
        return idx < all.length ? all[idx] : Kind.FIRE;
    }

    public boolean isCloud() {
        return kind().isCloud();
    }

    /** The apoc-fx smoke handle the zone holds now (0 when it has none). */
    public int smokeHandle() {
        return smokeHandle;
    }

    public int durationTicks() {
        return Math.max(1, entityData.get(DATA_DURATION));
    }

    public float ageSeconds(float partialTick) {
        return (Math.max(0, entityData.get(DATA_AGE)) + partialTick) / 20.0F;
    }

    /** Smooth bloom-in (first 25t) and fade-out (last 45t) envelope for volumetric clouds. */
    public float cloudEnvelope(float partialTick) {
        float t = Math.max(0.0F, entityData.get(DATA_AGE) + partialTick);
        float dur = durationTicks();
        if (t >= dur) return 0.0F;
        float in = Mth.clamp(t / 25.0F, 0.0F, 1.0F);
        float out = Mth.clamp((dur - t) / 45.0F, 0.0F, 1.0F);
        return Mth.clamp(in * in * (3.0F - 2.0F * in), 0.0F, 1.0F)
                * Mth.clamp(out * out * (3.0F - 2.0F * out), 0.0F, 1.0F);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_RADIUS, 3.5F);
        builder.define(DATA_KIND, (byte) Kind.FIRE.ordinal());
        builder.define(DATA_AGE, 0);
        builder.define(DATA_DURATION, 200);
    }

    @Override
    public void tick() {
        super.tick();
        Kind kind = kind();
        if (level().isClientSide) {
            tickClientParticles(kind);
            return;
        }

        if (!(level() instanceof ServerLevel serverLevel)) return;
        if (remainingTicks <= 0) {
            discard();
            return;
        }
        if (kind.isCloud() && !Smokes.active(smokeHandle)) {
            // First tick, back in a loaded chunk, or the fx dropped it: the cloud is drawn for the time the zone has left.
            float r = radius();
            Vec3 cloudCenter = position().add(0.0, r * 0.34, 0.0);
            if (kind.isTearGas()) {
                smokeHandle = Smokes.spawn(
                        serverLevel, cloudCenter, r, r * 1.05F, kind.rgb(), 0.38F, remainingTicks,
                        (getId() & 1023) * 0.37F);
            } else {
                smokeHandle = Smokes.dense(serverLevel, cloudCenter, r, r * 1.15F, kind.rgb(), 1.55F, remainingTicks);
            }
        }
        remainingTicks--;
        int age = entityData.get(DATA_AGE) + 1;
        entityData.set(DATA_AGE, age);

        if (kind == Kind.FIRE) {
            tickFire(serverLevel, age);
        } else if (kind == Kind.CS_GAS) {
            tickTearGas(serverLevel, age);
        } else if (kind == Kind.WHITE_PHOSPHORUS) {
            tickWhitePhosphorus(serverLevel, age);
        } else {
            tickSmokeScreen(serverLevel, age);
        }
    }

    private void tickClientParticles(Kind kind) {
        float r = radius();
        if (kind == Kind.FIRE) {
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
        } else if (kind == Kind.WHITE_PHOSPHORUS && remainingTicks > 20) {
            for (int i = 0; i < 3; i++) {
                double ang = random.nextDouble() * Math.TAU;
                double dist = Math.sqrt(random.nextDouble()) * (r * 0.78);
                level().addParticle(i == 0 ? ParticleTypes.FIREWORK : ParticleTypes.FLAME,
                        getX() + Math.cos(ang) * dist,
                        getY() + 0.1 + random.nextDouble() * 0.85,
                        getZ() + Math.sin(ang) * dist,
                        (random.nextDouble() - 0.5) * 0.04, 0.03 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.04);
            }
            if (tickCount % 3 == 0) {
                double ang = random.nextDouble() * Math.TAU;
                double dist = Math.sqrt(random.nextDouble()) * (r * 0.55);
                level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        getX() + Math.cos(ang) * dist,
                        getY() + 0.35 + random.nextDouble() * 0.6,
                        getZ() + Math.sin(ang) * dist,
                        0.0, 0.03, 0.0);
            }
        } else if (tickCount % 4 == 0 && remainingTicks > 20) {
            // Subtle drifting aerosol wisps complementing SmokeClouds volumetric volume.
            double ang = random.nextDouble() * Math.TAU;
            double dist = Math.sqrt(random.nextDouble()) * (r * 0.45);
            level().addParticle(kind.isTearGas() ? ParticleTypes.EFFECT : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    getX() + Math.cos(ang) * dist,
                    getY() + 0.2 + random.nextDouble() * 0.6,
                    getZ() + Math.sin(ang) * dist,
                    0.0, 0.015, 0.0);
        }
    }

    private void tickFire(ServerLevel serverLevel, int age) {
        float r = radius();
        if (age % 10 == 1) {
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
            FireEvent.post(serverLevel, center, r, 2.4, owner);
        }
        if (age % 20 == 1) {
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.85F, 0.9F + random.nextFloat() * 0.2F);
        }
    }

    private void tickWhitePhosphorus(ServerLevel serverLevel, int age) {
        tickSmokeScreen(serverLevel, age);
        float r = radius();
        if (age % 15 == 1) {
            Vec3 center = position();
            AABB box = new AABB(center.x - r, center.y - 1.2, center.z - r,
                    center.x + r, center.y + Math.max(2.6, r * 0.8), center.z + r);
            double rSq = r * r;
            Entity owner = OrdnanceBlast.resolveOwner(serverLevel, ownerUuid);
            for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !e.isSpectator())) {
                double dx = target.getX() - center.x;
                double dz = target.getZ() - center.z;
                if (dx * dx + dz * dz > rSq) continue;
                if (Explosion.getSeenPercent(center.add(0, 0.35, 0), target) <= 0.0F) continue;
                target.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.THERMITE_FIRE, owner), damagePerPulse);
                target.igniteForSeconds(4);
            }
            FireEvent.post(serverLevel, center, r, 2.6, owner);
        }
        if (age % 25 == 1) {
            serverLevel.sendParticles(ParticleTypes.FIREWORK, getX(), getY() + 0.5, getZ(), 8, r * 0.45, 0.4, r * 0.45, 0.06);
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.9F, 1.35F);
        }
    }

    private void tickSmokeScreen(ServerLevel serverLevel, int age) {
        float r = radius();
        if (age % 15 == 1) {
            Vec3 center = position();
            AABB box = new AABB(center.x - r, center.y - 1.2, center.z - r,
                    center.x + r, center.y + r * 1.15, center.z + r);
            double rSq = r * r;
            for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !e.isSpectator() && !(e instanceof ServerPlayer))) {
                double dx = target.getX() - center.x;
                double dz = target.getZ() - center.z;
                if (dx * dx + dz * dz > rSq) continue;
                if (Explosion.getSeenPercent(center.add(0, 0.4, 0), target) <= 0.0F) continue;
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 35, 0, false, false));
            }
        }
        if (age % 30 == 1) {
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.32F, 1.35F);
        }
    }

    private void tickTearGas(ServerLevel serverLevel, int age) {
        float r = radius();
        if (age % 20 == 1) {
            Vec3 center = position();
            AABB box = new AABB(center.x - r, center.y - 1.2, center.z - r,
                    center.x + r, center.y + r * 1.1, center.z + r);
            double rSq = r * r;
            boolean spendFilter = age % 40 == 1;
            Entity owner = OrdnanceBlast.resolveOwner(serverLevel, ownerUuid);
            for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !e.isSpectator())) {
                double dx = target.getX() - center.x;
                double dz = target.getZ() - center.z;
                if (dx * dx + dz * dz > rSq) continue;
                if (Explosion.getSeenPercent(center.add(0, 0.4, 0), target) <= 0.0F) continue;
                if (OrdnanceBlast.tryFilterTearGas(target, spendFilter) || OrdnanceBlast.wearsGasSuit(target)) continue;

                // Never below 2 HP: it stings, it does not kill.
                float sting = Math.min(damagePerPulse, target.getHealth() - 2.0F);
                if (sting > 0.0F) {
                    target.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.TEAR_GAS, owner), sting);
                }
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 0));
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50, 0));
                if (target instanceof ServerPlayer sp) {
                    ScreenFx.blur(sp, new ScreenBlur(0.80F, new Envelope(4, 18, 20)));
                    ScreenFx.cover(sp, new ScreenCover(0x4CA8B86A, new Envelope(4, 14, 20)));
                } else {
                    target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 45, 0, false, false));
                }
                if (spendFilter) {
                    serverLevel.playSound(null, target.getX(), target.getEyeY(), target.getZ(),
                            SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.75F, 0.65F);
                    NoiseEvent.post(serverLevel, target.position(), 22.0F, ApocGear.id("tear_gas_cough"), target);
                }
            }
        }
        if (age % 30 == 1) {
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.36F, 1.55F);
        }
    }

    /**
     * Every way out of the level ends here: discarded, killed, changing dimension, and unloaded with its chunk (vanilla's
     * unload calls {@code setRemoved}, which is final and passes {@code remove}, but the entity manager still ends its
     * tracking, which calls this).
     */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide && smokeHandle > 0) {
            Smokes.remove(smokeHandle);
            smokeHandle = 0;
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Radius")) entityData.set(DATA_RADIUS, tag.getFloat("Radius"));
        if (tag.contains("Kind")) entityData.set(DATA_KIND, tag.getByte("Kind"));
        if (tag.contains("Age")) entityData.set(DATA_AGE, tag.getInt("Age"));
        if (tag.contains("Duration")) entityData.set(DATA_DURATION, tag.getInt("Duration"));
        remainingTicks = tag.getInt("RemainingTicks");
        if (tag.contains("Damage")) damagePerPulse = tag.getFloat("Damage");
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Radius", radius());
        tag.putByte("Kind", (byte) kind().ordinal());
        tag.putInt("Age", entityData.get(DATA_AGE));
        tag.putInt("Duration", entityData.get(DATA_DURATION));
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putFloat("Damage", damagePerPulse);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
    }
}
