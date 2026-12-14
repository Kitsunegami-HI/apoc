package dev.apoc.gear.ordnance;

import java.util.Comparator;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Thrown (or tripwire-triggered) tactical ordnance projectile with damped block bounces, impact arming (RGN / Molotov),
 * and multi-stage thermite burn for AN-M14.
 */
public class ThrownOrdnanceEntity extends Projectile implements ItemSupplier {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM_STACK = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> DATA_BURNING = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int THERMITE_BURN_TICKS = 200;

    private int ageTicks;
    private int fuseTicks = 80;
    private int burningTicks;
    private boolean fromTrap;
    private boolean settled;

    public ThrownOrdnanceEntity(EntityType<? extends ThrownOrdnanceEntity> type, Level level) {
        super(type, level);
    }

    public void setItem(ItemStack stack) {
        this.entityData.set(DATA_ITEM_STACK, stack.copyWithCount(1));
    }

    @Override
    public ItemStack getItem() {
        ItemStack stack = this.entityData.get(DATA_ITEM_STACK);
        return stack.isEmpty() ? new ItemStack(Ordnance.M67_GRENADE.get()) : stack;
    }

    public void setFuse(int ticks) {
        this.fuseTicks = Math.max(1, ticks);
    }

    public void setFromTrap(boolean fromTrap) {
        this.fromTrap = fromTrap;
    }

    public boolean isBurning() {
        return this.entityData.get(DATA_BURNING);
    }

    public int ageTicks() {
        return ageTicks;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ITEM_STACK, ItemStack.EMPTY);
        builder.define(DATA_BURNING, false);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isLoaded(blockPosition()) || getY() < level().getMinBuildHeight() - 32) {
            if (!level().isClientSide) discard();
            return;
        }

        OrdnanceSpec spec = OrdnanceSpec.fromStack(getItem());
        ageTicks++;

        if (isBurning()) {
            tickThermiteBurn(spec);
            return;
        }

        Vec3 vel = getDeltaMovement();
        Vec3 pos = position();

        if (!settled && level() instanceof ServerLevel serverLevel) {
            HitResult hit = traceStep(serverLevel, pos, vel);
            if (hit != null) {
                if (handleImpact(serverLevel, spec, hit, vel)) {
                    return;
                }
            } else {
                advanceMotion(pos, vel);
            }
        } else if (!settled) {
            advanceMotion(pos, vel);
        }

        if (level().isClientSide) {
            level().addParticle(spec.isIncendiaryPool() ? ParticleTypes.FLAME : ParticleTypes.SMOKE,
                    getX(), getY() + 0.12, getZ(), 0.0, 0.02, 0.0);
        } else if (level() instanceof ServerLevel serverLevel && ageTicks >= fuseTicks) {
            triggerFuse(serverLevel, spec);
        }
    }

    private void advanceMotion(Vec3 pos, Vec3 vel) {
        Vec3 nextPos = pos.add(vel);
        setPos(nextPos.x, nextPos.y, nextPos.z);
        Vec3 nextVel = vel.scale(0.985).add(0.0, -0.045, 0.0);
        setDeltaMovement(nextVel);
        double horiz = Math.hypot(nextVel.x, nextVel.z);
        if (horiz > 1.0e-4) {
            setYRot((float) (Mth.atan2(-nextVel.x, nextVel.z) * Mth.RAD_TO_DEG));
        }
    }

    private boolean handleImpact(ServerLevel level, OrdnanceSpec spec, HitResult hit, Vec3 vel) {
        Vec3 at = hit.getLocation();
        Entity owner = getOwner();

        if (spec.isIncendiaryPool()) {
            Vec3 burstAt = hit instanceof BlockHitResult bh
                    ? at.add(Vec3.atLowerCornerOf(bh.getDirection().getNormal()).scale(0.15))
                    : at;
            ThrowableOrdnanceItem.shatterMolotov(level, owner, burstAt);
            discard();
            return true;
        }

        if (spec.impactArmTicks > 0 && (fromTrap || ageTicks >= spec.impactArmTicks)) {
            Vec3 burstAt = hit instanceof BlockHitResult bh
                    ? at.add(Vec3.atLowerCornerOf(bh.getDirection().getNormal()).scale(0.12))
                    : at;
            setPos(burstAt.x, burstAt.y, burstAt.z);
            detonateExplosive(level, spec, burstAt);
            discard();
            return true;
        }

        if (hit instanceof EntityHitResult entityHit) {
            if (vel.lengthSqr() > 0.08) {
                entityHit.getEntity().hurt(
                        OrdnanceDamage.directional(level, OrdnanceDamage.GRENADE_THUD, owner, at, vel), 2.0F);
            }
            Vec3 bounce = vel.scale(-0.25);
            setPos(at.x, at.y, at.z);
            setDeltaMovement(bounce.x, Math.max(0.05, bounce.y), bounce.z);
            return false;
        }

        if (hit instanceof BlockHitResult blockHit) {
            Vec3 normal = Vec3.atLowerCornerOf(blockHit.getDirection().getNormal());
            Vec3 backedOff = at.add(normal.scale(0.08));
            double vn = vel.dot(normal);
            Vec3 vnVec = normal.scale(vn);
            Vec3 vtVec = vel.subtract(vnVec);
            Vec3 bounced = vtVec.scale(0.55).subtract(vnVec.scale(0.32));
            setPos(backedOff.x, backedOff.y, backedOff.z);

            if (blockHit.getDirection().getAxis().isVertical() && normal.y > 0 && bounced.length() < 0.08) {
                setDeltaMovement(Vec3.ZERO);
                settled = true;
            } else {
                setDeltaMovement(bounced);
                if (vel.length() > 0.18) {
                    level.playSound(null, backedOff.x, backedOff.y, backedOff.z,
                            SoundEvents.METAL_HIT, SoundSource.PLAYERS, 0.45F, 1.4F);
                }
            }
        }
        return false;
    }

    private void triggerFuse(ServerLevel level, OrdnanceSpec spec) {
        Vec3 center = position().add(0.0, 0.15, 0.0);
        if (spec.isIncendiaryPool()) {
            ThrowableOrdnanceItem.shatterMolotov(level, getOwner(), center);
            discard();
            return;
        }
        if (spec.isThermite()) {
            this.entityData.set(DATA_BURNING, true);
            this.burningTicks = 1;
            this.settled = true;
            setDeltaMovement(Vec3.ZERO);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.4F, 0.85F);
            dev.apoc.lib.event.NoiseEvent.post(level, center, spec.noiseLoudness, spec.noiseKind, getOwner());
            return;
        }
        detonateExplosive(level, spec, center);
        discard();
    }

    private void detonateExplosive(ServerLevel level, OrdnanceSpec spec, Vec3 center) {
        OrdnanceBlast.detonateShrapnel(
                level, getOwner(), center, spec.radius, spec.maxDamage, spec.glassRadius,
                OrdnanceDamage.SHRAPNEL_BLAST, spec.noiseLoudness, spec.noiseKind);
    }

    private void tickThermiteBurn(OrdnanceSpec spec) {
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.FLAME,
                        getX() + (random.nextDouble() - 0.5) * 0.35,
                        getY() + 0.15 + random.nextDouble() * 0.4,
                        getZ() + (random.nextDouble() - 0.5) * 0.35,
                        0.0, 0.06, 0.0);
            }
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.LAVA, getX(), getY() + 0.25, getZ(), 0.0, 0.08, 0.0);
                level().addParticle(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.4, getZ(), 0.0, 0.04, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) return;
        Vec3 center = position().add(0.0, 0.2, 0.0);
        if ((burningTicks - 1) % 10 == 0) {
            AABB area = new AABB(center, center).inflate(spec.radius);
            double rSq = spec.radius * spec.radius;
            for (Entity target : serverLevel.getEntities((Entity) null, area,
                    e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
                if (target.getBoundingBox().distanceToSqr(center) > rSq) continue;
                if (Explosion.getSeenPercent(center, target) <= 0.0F) continue;
                target.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.THERMITE_FIRE, getOwner()), spec.maxDamage);
                target.igniteForSeconds(4);
            }
        }
        if ((burningTicks - 1) % 25 == 0) {
            OrdnanceBlast.breakBreakables(serverLevel, getOwner(), center, 1.8);
            serverLevel.playSound(null, center.x, center.y, center.z,
                    SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 1.0F, 1.4F);
        }
        burningTicks++;
        if (burningTicks > THERMITE_BURN_TICKS) {
            discard();
        }
    }

    private @Nullable HitResult traceStep(ServerLevel level, Vec3 pos, Vec3 vel) {
        double len = vel.length();
        if (len < 1.0e-5) return null;
        int steps = Math.max(1, Mth.ceil(len * 2.0));
        Vec3 step = vel.scale(1.0 / steps);
        Vec3 cur = pos;
        for (int i = 0; i < steps; i++) {
            Vec3 nxt = cur.add(step);
            BlockHitResult blockHit = raycastBlocks(level, cur, nxt);
            Vec3 entityEnd = blockHit == null ? nxt : blockHit.getLocation();
            EntityHitResult entityHit = raycastEntity(level, cur, entityEnd);
            if (entityHit != null) return entityHit;
            if (blockHit != null) return blockHit;
            cur = nxt;
        }
        return null;
    }

    private static @Nullable BlockHitResult raycastBlocks(ServerLevel level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (l, at) -> {
            if (!l.isLoaded(at)) return null;
            BlockState state = l.getBlockState(at);
            return state.getCollisionShape(l, at).clip(from, to, at.immutable());
        }, l -> null);
    }

    private @Nullable EntityHitResult raycastEntity(ServerLevel level, Vec3 from, Vec3 to) {
        Entity owner = getOwner();
        return level.getEntities(this, new AABB(from, to).inflate(0.35),
                        e -> (ageTicks >= 4 || e != owner)
                                && e.canBeHitByProjectile()
                                && !e.isSpectator())
                .stream()
                .flatMap(e -> {
                    AABB box = e.getBoundingBox().inflate(e.getPickRadius() + 0.12);
                    Optional<Vec3> hitAt = box.contains(from) ? Optional.of(from) : box.clip(from, to);
                    return hitAt.map(p -> new EntityHitResult(e, p)).stream();
                })
                .min(Comparator.comparingDouble(r -> r.getLocation().distanceToSqr(from)))
                .orElse(null);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        ItemStack stack = this.entityData.get(DATA_ITEM_STACK);
        if (!stack.isEmpty()) {
            tag.put("Item", stack.save(registryAccess()));
        }
        tag.putInt("AgeTicks", ageTicks);
        tag.putInt("FuseTicks", fuseTicks);
        tag.putInt("BurningTicks", burningTicks);
        tag.putBoolean("FromTrap", fromTrap);
        tag.putBoolean("Settled", settled);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Item")) {
            setItem(ItemStack.parseOptional(registryAccess(), tag.getCompound("Item")));
        }
        ageTicks = tag.getInt("AgeTicks");
        fuseTicks = Math.max(1, tag.getInt("FuseTicks"));
        burningTicks = tag.getInt("BurningTicks");
        fromTrap = tag.getBoolean("FromTrap");
        settled = tag.getBoolean("Settled");
        this.entityData.set(DATA_BURNING, burningTicks > 0);
    }
}
