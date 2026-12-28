package dev.apoc.gear.ordnance;

import dev.apoc.lib.event.FireEvent;
import dev.apoc.lib.event.NoiseEvent;
import java.util.Comparator;
import java.util.Optional;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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
 * Thrown (or tripwire-triggered / bandit-tossed) tactical ordnance projectile supporting damped bounces, impact arming
 * (RGN / Molotov), thermite burn, flashbangs, 9-Bang multi-pop, Stinger, smokes, CS gas, and tactical decoys.
 */
public class ThrownOrdnanceEntity extends Projectile implements ItemSupplier {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM_STACK = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> DATA_BURNING = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_ACTIVE_MODE = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_SETTLED = SynchedEntityData.defineId(
            ThrownOrdnanceEntity.class, EntityDataSerializers.BOOLEAN);

    private static final byte MODE_NONE = 0, MODE_THERMITE = 1, MODE_NINE_BANG = 2, MODE_DECOY = 3;
    private static final int THERMITE_BURN_TICKS = 200;
    private static final int NINE_BANG_DURATION = 48;
    private static final int DECOY_DURATION = 240;

    private int ageTicks;
    private int fuseTicks = 80;
    private int activeTicks;
    private int decoyNextShotTick;
    private boolean fromTrap;
    private @Nullable UUID recordedOwnerUuid;
    private boolean playerPlaced;

    public ThrownOrdnanceEntity(EntityType<? extends ThrownOrdnanceEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected double getDefaultGravity() {
        return 0.045;
    }

    @Override
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (owner != null) {
            this.recordedOwnerUuid = owner.getUUID();
            this.playerPlaced = owner instanceof Player;
        }
    }

    public void setOwnerInfo(OrdnanceBlast.OrdnanceOwner ownerInfo) {
        this.recordedOwnerUuid = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        if (level() instanceof ServerLevel serverLevel && ownerInfo.uuid() != null) {
            super.setOwner(ownerInfo.resolve(serverLevel));
        }
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        Entity current = getOwner();
        if (current != null) {
            return OrdnanceBlast.OrdnanceOwner.of(current);
        }
        return new OrdnanceBlast.OrdnanceOwner(recordedOwnerUuid, playerPlaced);
    }

    public boolean isSettled() {
        return this.entityData.get(DATA_SETTLED);
    }

    private void setSettled(boolean settled) {
        this.entityData.set(DATA_SETTLED, settled);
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
        builder.define(DATA_ACTIVE_MODE, MODE_NONE);
        builder.define(DATA_SETTLED, false);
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

        byte mode = activeMode();
        if (mode == MODE_THERMITE) {
            // Lit while still in the air (thrown high), it burns on as it falls, and stops where it comes down.
            move(spec);
            tickThermiteBurn(spec);
            return;
        }

        if (move(spec)) return;

        if (mode == MODE_NINE_BANG) {
            tickNineBang(spec);
            return;
        }
        if (mode == MODE_DECOY) {
            tickDecoy(spec);
            return;
        }

        if (level().isClientSide) {
            level().addParticle(spec.isIncendiaryPool() ? ParticleTypes.FLAME : ParticleTypes.SMOKE,
                    getX(), getY() + 0.12, getZ(), 0.0, 0.02, 0.0);
        } else if (level() instanceof ServerLevel serverLevel && ageTicks >= fuseTicks) {
            triggerFuse(serverLevel, spec);
        }
    }

    private byte activeMode() {
        byte mode = entityData.get(DATA_ACTIVE_MODE);
        if (mode == MODE_NONE && isBurning()) return MODE_THERMITE;
        return mode;
    }

    /** One tick of flight, unless it lies still; true if it hit something and is gone. */
    private boolean move(OrdnanceSpec spec) {
        if (isSettled()) return false;
        Vec3 vel = getDeltaMovement();
        Vec3 pos = position();
        if (level() instanceof ServerLevel serverLevel) {
            HitResult hit = traceStep(serverLevel, pos, vel);
            if (hit != null) return handleImpact(serverLevel, spec, hit, vel);
        }
        advanceMotion(pos, vel);
        return false;
    }

    private void advanceMotion(Vec3 pos, Vec3 vel) {
        Vec3 nextPos = pos.add(vel);
        setPos(nextPos.x, nextPos.y, nextPos.z);
        double drag = isInWater() ? 0.8 : 0.99;
        Vec3 nextVel = vel.scale(drag).add(0.0, -getGravity(), 0.0);
        setDeltaMovement(nextVel);
        double horiz = Math.hypot(nextVel.x, nextVel.z);
        if (horiz > 1.0e-4) {
            setYRot((float) (Mth.atan2(-nextVel.x, nextVel.z) * Mth.RAD_TO_DEG));
        }
    }

    private boolean handleImpact(ServerLevel level, OrdnanceSpec spec, HitResult hit, Vec3 vel) {
        Vec3 at = hit.getLocation();
        Entity owner = getOwner();
        OrdnanceBlast.OrdnanceOwner ownerInfo = ownerInfo();

        if (spec.isIncendiaryPool()) {
            Vec3 burstAt = hit instanceof BlockHitResult bh
                    ? at.add(Vec3.atLowerCornerOf(bh.getDirection().getNormal()).scale(0.15))
                    : at;
            ThrowableOrdnanceItem.shatterMolotov(level, ownerInfo, burstAt);
            discard();
            return true;
        }

        if (spec.impactArmTicks > 0 && (fromTrap || ageTicks >= spec.impactArmTicks)) {
            Vec3 burstAt = hit instanceof BlockHitResult bh
                    ? at.add(Vec3.atLowerCornerOf(bh.getDirection().getNormal()).scale(0.28))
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
                setSettled(true);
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
        Vec3 center = position().add(0.0, 0.2, 0.0);
        if (spec.isIncendiaryPool()) {
            ThrowableOrdnanceItem.shatterMolotov(level, ownerInfo(), center);
            discard();
            return;
        }
        if (spec.isThermite()) {
            this.entityData.set(DATA_BURNING, true);
            this.entityData.set(DATA_ACTIVE_MODE, MODE_THERMITE);
            this.activeTicks = 1;
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.4F, 0.85F);
            NoiseEvent.post(level, center, spec.noiseLoudness, spec.noiseKind, getOwner());
            return;
        }
        if (spec.isWhitePhosphorus()) {
            OrdnanceBlast.detonateWhitePhosphorus(level, ownerInfo(), center, spec);
            discard();
            return;
        }
        if (spec.isMultiBang()) {
            OrdnanceBlast.detonateFlashbang(level, getOwner(), this, center, spec, 0.85F);
            this.entityData.set(DATA_ACTIVE_MODE, MODE_NINE_BANG);
            this.activeTicks = 1;
            smallHop(0.14);
            return;
        }
        if (spec.isFlashbang()) {
            OrdnanceBlast.detonateFlashbang(level, getOwner(), this, center, spec, 1.0F);
            discard();
            return;
        }
        if (spec.isStinger()) {
            OrdnanceBlast.detonateStinger(level, ownerInfo(), center, spec);
            discard();
            return;
        }
        if (spec.isSmokeOrGas()) {
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.2F, 1.4F);
            NoiseEvent.post(level, center, spec.noiseLoudness, spec.noiseKind, getOwner());
            HazardZoneEntity cloud = HazardZoneEntity.cloud(
                    level, position(), getOwner(), spec.hazardKind(), spec.radius, spec.cloudDurationTicks());
            level.addFreshEntity(cloud);
            discard();
            return;
        }
        if (spec.isDecoy()) {
            this.entityData.set(DATA_ACTIVE_MODE, MODE_DECOY);
            this.activeTicks = 1;
            this.decoyNextShotTick = 1;
            return;
        }
        detonateExplosive(level, spec, center);
        discard();
    }

    private void tickNineBang(OrdnanceSpec spec) {
        if (level().isClientSide) {
            level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.15, getZ(), 0.0, 0.03, 0.0);
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) return;
        if (activeTicks > NINE_BANG_DURATION) {
            discard();
            return;
        }
        if (activeTicks % 6 == 0) {
            Vec3 center = position().add(0.0, 0.22, 0.0);
            OrdnanceBlast.detonateFlashbang(serverLevel, getOwner(), this, center, spec, 0.85F);
            smallHop(0.12);
        }
        activeTicks++;
    }

    private void tickDecoy(OrdnanceSpec spec) {
        if (level().isClientSide) {
            if (tickCount % 5 == 0) {
                level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.12, getZ(), 0.0, 0.02, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) return;
        if (activeTicks > DECOY_DURATION) {
            serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.2, getZ(), 5, 0.15, 0.1, 0.15, 0.02);
            discard();
            return;
        }
        if (activeTicks >= decoyNextShotTick) {
            Vec3 at = position().add(0.0, 0.18, 0.0);
            serverLevel.playSound(null, at.x, at.y, at.z,
                    SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.55F, 1.55F + random.nextFloat() * 0.35F);
            serverLevel.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.18);
            serverLevel.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.02);
            NoiseEvent.post(serverLevel, at, spec.noiseLoudness, spec.noiseKind, getOwner());
            smallHop(0.06);
            boolean burstFollowup = random.nextFloat() < 0.45F;
            decoyNextShotTick = activeTicks + (burstFollowup ? 4 + random.nextInt(4) : 14 + random.nextInt(14));
        }
        activeTicks++;
    }

    private void smallHop(double yVel) {
        setSettled(false);
        setDeltaMovement((random.nextDouble() - 0.5) * 0.18, yVel, (random.nextDouble() - 0.5) * 0.18);
    }

    private void detonateExplosive(ServerLevel level, OrdnanceSpec spec, Vec3 center) {
        OrdnanceBlast.detonateShrapnel(
                level, ownerInfo(), center, spec.radius, spec.maxDamage, spec.glassRadius,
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
        if ((activeTicks - 1) % 10 == 0) {
            AABB area = new AABB(center, center).inflate(spec.radius);
            double rSq = spec.radius * spec.radius;
            for (Entity target : serverLevel.getEntities((Entity) null, area,
                    e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
                if (target.getBoundingBox().distanceToSqr(center) > rSq) continue;
                if (Explosion.getSeenPercent(center, target) <= 0.0F) continue;
                target.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.THERMITE_FIRE, getOwner()), spec.maxDamage);
                target.igniteForSeconds(4);
            }
            FireEvent.post(serverLevel, center, spec.radius, spec.radius, getOwner());
        }
        if ((activeTicks - 1) % 25 == 0) {
            OrdnanceBlast.breakBreakables(serverLevel, ownerInfo(), center, 1.8);
            serverLevel.playSound(null, center.x, center.y, center.z,
                    SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 1.0F, 1.4F);
        }
        activeTicks++;
        if (activeTicks > THERMITE_BURN_TICKS) {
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
        tag.putInt("ActiveTicks", activeTicks);
        tag.putByte("ActiveMode", activeMode());
        tag.putInt("DecoyNext", decoyNextShotTick);
        tag.putBoolean("FromTrap", fromTrap);
        tag.putBoolean("Settled", isSettled());
        if (recordedOwnerUuid != null) tag.putUUID("RecordedOwner", recordedOwnerUuid);
        tag.putBoolean("PlayerPlaced", playerPlaced);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Item")) {
            setItem(ItemStack.parseOptional(registryAccess(), tag.getCompound("Item")));
        }
        ageTicks = tag.getInt("AgeTicks");
        fuseTicks = Math.max(1, tag.getInt("FuseTicks"));
        activeTicks = tag.contains("ActiveTicks") ? tag.getInt("ActiveTicks") : tag.getInt("BurningTicks");
        byte mode = tag.contains("ActiveMode") ? tag.getByte("ActiveMode") : (activeTicks > 0 ? MODE_THERMITE : MODE_NONE);
        entityData.set(DATA_ACTIVE_MODE, mode);
        entityData.set(DATA_BURNING, mode == MODE_THERMITE && activeTicks > 0);
        decoyNextShotTick = tag.getInt("DecoyNext");
        fromTrap = tag.getBoolean("FromTrap");
        setSettled(tag.getBoolean("Settled"));
        if (tag.hasUUID("RecordedOwner")) recordedOwnerUuid = tag.getUUID("RecordedOwner");
        else if (tag.hasUUID("Owner")) recordedOwnerUuid = tag.getUUID("Owner");
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : recordedOwnerUuid != null;
    }
}
