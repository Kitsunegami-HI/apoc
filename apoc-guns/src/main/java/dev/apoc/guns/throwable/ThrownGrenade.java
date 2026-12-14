package dev.apoc.guns.throwable;

import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import dev.apoc.guns.ApocGuns;
import dev.apoc.lib.event.NoiseEvent;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A grenade in flight or on the ground: it bounces off what it hits, rolls to a stop, and goes off its fuse after it was
 * thrown. A fragmentation grenade bursts ({@link #burst}): hurting all about it, the most at the middle and none at its
 * edge, less for what is in the way, and breaking no block. A flashbang flashes ({@link #flash}): whitening the screen of
 * players who have it in sight, the longer the more they face it, and blinding anyone else in sight a while.
 */
public class ThrownGrenade extends ThrowableItemProjectile {
    /** Of its speed into what it hits, how much it keeps bouncing off; of its speed along it, how much it keeps. */
    private static final double BOUNCE = 0.35, SLIDE = 0.6;
    /** Slower than this (squared, blocks a tick) after a bounce, it lies still. */
    private static final double STILL = 0.0025;

    private int fuse;

    public ThrownGrenade(EntityType<? extends ThrownGrenade> type, Level level) {
        super(type, level);
        fuse = Grenades.Kind.FRAG.fuse;
    }

    public ThrownGrenade(Level level, LivingEntity thrower, ItemStack grenade) {
        super(Grenades.THROWN.get(), thrower, level);
        setItem(grenade);
        fuse = kind().fuse;
    }

    public ThrownGrenade(Level level, double x, double y, double z, ItemStack grenade) {
        super(Grenades.THROWN.get(), x, y, z, level);
        setItem(grenade);
        fuse = kind().fuse;
    }

    @Override
    protected Item getDefaultItem() {
        return Grenades.FRAG.get();
    }

    public Grenades.Kind kind() {
        return Grenades.kindOf(getItem().getItem());
    }

    /** Ticks until it goes off. */
    public int fuse() {
        return fuse;
    }

    /** Sets how many ticks until it goes off (tests, commands). */
    public void setFuse(int fuse) {
        this.fuse = fuse;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || isRemoved() || --fuse > 0) return;
        switch (kind()) {
            case FRAG -> burst((ServerLevel) level());
            case FLASH -> flash((ServerLevel) level());
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        Vec3 v = getDeltaMovement();
        Direction face = hit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        double into = v.dot(normal);
        Vec3 off = v.subtract(normal.scale(into)).scale(SLIDE).add(normal.scale(-into * BOUNCE));
        setPos(hit.getLocation().add(normal.scale(0.05)));
        if (off.lengthSqr() < STILL && face == Direction.UP) {
            setDeltaMovement(Vec3.ZERO);
            setNoGravity(true);
        } else {
            setDeltaMovement(off);
            if (v.lengthSqr() > 0.01) level().playSound(null, getX(), getY(), getZ(), Grenades.BOUNCE.get(), SoundSource.NEUTRAL, 0.5F, 1);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        setDeltaMovement(getDeltaMovement().scale(-0.1));
    }

    /** What it lay on may be gone: it falls again. */
    @Override
    public void baseTick() {
        super.baseTick();
        if (isNoGravity() && !level().isClientSide && level().noCollision(this, getBoundingBox().move(0, -0.1, 0))) setNoGravity(false);
    }

    /** Fragments all about: see {@link Grenades#FRAG_DAMAGE}. */
    private void burst(ServerLevel level) {
        Entity thrower = getOwner();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Grenades.FRAG_DAMAGE_TYPE), this, thrower);
        // A little off the ground, as its fragments fly: not along it, where every ridge would shield.
        level.explode(this, source, FRAGMENTS, getX(), getY() + 0.3, getZ(), Grenades.FRAG_RADIUS, false, Level.ExplosionInteraction.NONE);
        NoiseEvent.post(level, position(), Grenades.FRAG_LOUDNESS, ApocGuns.id("frag_grenade"), thrower);
    }

    /** How much a grenade's fragments hurt: the most at the middle, none at the edge, less for what is in the way. Breaks nothing. */
    public static final ExplosionDamageCalculator FRAGMENTS = new ExplosionDamageCalculator() {
        @Override
        public boolean shouldBlockExplode(Explosion explosion, net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos,
                net.minecraft.world.level.block.state.BlockState state, float power) {
            return false;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            return fragments(explosion.center(), entity);
        }
    };

    /** How much fragments from {@code at} hurt {@code entity}. */
    public static float fragments(Vec3 at, Entity entity) {
        double off = Math.sqrt(entity.distanceToSqr(at)) / Grenades.FRAG_RADIUS;
        if (off >= 1) return 0;
        return (float) (Grenades.FRAG_DAMAGE * (1 - off) * Explosion.getSeenPercent(at, entity));
    }

    /** A blinding flash and a bang: see {@link Grenades#FLASH_REACH}. */
    private void flash(ServerLevel level) {
        Vec3 at = position().add(0, 0.2, 0);
        level.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        level.playSound(null, at.x, at.y, at.z, Grenades.BANG.get(), SoundSource.NEUTRAL, 4, 1);
        NoiseEvent.post(level, at, Grenades.FLASH_LOUDNESS, ApocGuns.id("flashbang"), getOwner());
        double reach = Grenades.FLASH_REACH;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach), e -> e.isAlive() && !e.isSpectator())) {
            Vec3 eyes = e.getEyePosition();
            if (eyes.distanceToSqr(at) > reach * reach || level.clip(new ClipContext(at, eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                    .getType() != HitResult.Type.MISS) continue;
            if (e instanceof ServerPlayer player) {
                int ticks = Math.round(dazzled(player, at) * 20);
                int in = ScreenCover.MIN_FADE, out = Math.max(ScreenCover.MIN_FADE, ticks / 2);
                ScreenFx.cover(player, ScreenCover.white(in, Math.max(0, ticks - in - out), out));
                player.playNotifySound(Grenades.RINGING.get(), SoundSource.PLAYERS, 1, 1);
            } else {
                e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, Grenades.FLASH_BLIND), getOwner());
            }
        }
    }

    /** How many seconds a flash at {@code at} whitens the screen of {@code viewer}: by how they face it. */
    public static float dazzled(LivingEntity viewer, Vec3 at) {
        Vec3 toward = at.subtract(viewer.getEyePosition());
        if (toward.lengthSqr() < 1e-6) return Grenades.FLASH_FACING;
        double facing = viewer.getViewVector(1).dot(toward.normalize());
        return facing > 0.5 ? Grenades.FLASH_FACING : facing > -0.2 ? Grenades.FLASH_SIDE : Grenades.FLASH_AWAY;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Fuse", fuse);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Fuse")) fuse = tag.getInt("Fuse");
    }

    /** Whoever threw it; for tests. */
    public @Nullable Entity thrower() {
        return getOwner();
    }
}
