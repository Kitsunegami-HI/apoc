package dev.apoc.mobs.kind;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import javax.annotation.Nullable;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** A gob of acid in the air ({@link Spit}): it hurts whom it hits, and leaves a {@link Puddle} where it comes down. */
public class Gob extends ThrowableProjectile {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("acid"));
    private static final double GRAVITY = 0.05;
    /** How fast it goes over the ground, in blocks a tick, and the least and most ticks it is in the air. */
    private static final double PACE = 0.75, SHORTEST = 9, LONGEST = 26;
    private static final DustParticleOptions DROPS = new DustParticleOptions(new Vector3f(0.6F, 0.9F, 0.3F), 1.1F);

    private @Nullable Spit spit;

    public Gob(EntityType<? extends Gob> type, Level level) {
        super(type, level);
    }

    /** {@code from} spits at {@code at}. */
    public static void spit(ServerLevel level, Infected from, Vec3 at, Spit spit) {
        Gob gob = new Gob(InfectedTypes.GOB.get(), level);
        Vec3 mouth = from.getEyePosition().add(from.getViewVector(1).multiply(1, 0, 1).normalize().scale(0.5)).add(0, -0.15, 0);
        gob.setOwner(from);
        gob.spit = spit;
        gob.setPos(mouth);
        Vec3 way = at.subtract(mouth);
        // An arc that comes down there after so many ticks: the air takes a hundredth of its speed each, gravity adds up.
        double ticks = Mth.clamp(way.horizontalDistance() / PACE, SHORTEST, LONGEST), slowed = (1 - Math.pow(0.99, ticks)) / 0.01;
        double fall = 0, speed = 0;
        for (int i = 0; i < Math.round(ticks); i++) {
            fall += speed;
            speed = speed * 0.99 - GRAVITY;
        }
        gob.setDeltaMovement(way.x / slowed, (way.y - fall) / slowed, way.z / slowed);
        level.addFreshEntity(gob);
        level.playSound(null, mouth.x, mouth.y, mouth.z, MobsSounds.SPIT.get(), SoundSource.HOSTILE, 1.4F, 0.9F + level.getRandom().nextFloat() * 0.2F);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) level().addParticle(DROPS, getX(), getY() + 0.2, getZ(), 0, 0, 0);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (spit == null || !(level() instanceof ServerLevel server)) return;
        Entity owner = getOwner();
        hit.getEntity().hurt(new DamageSource(server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE), this, owner), spit.damage());
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel server)) return;
        if (spit != null) {
            // Off a wall it runs down to the ground at its foot.
            Vec3 at = hit instanceof EntityHitResult e ? e.getEntity().position() : hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.2));
            Puddle.spill(server, spit.puddle(), at, getOwner() instanceof LivingEntity l ? l : null);
        }
        server.sendParticles(DROPS, getX(), getY() + 0.2, getZ(), 18, 0.35, 0.15, 0.35, 0.05);
        server.playSound(null, getX(), getY(), getZ(), MobsSounds.SPLASH.get(), SoundSource.HOSTILE, 1.2F, 0.9F + random.nextFloat() * 0.2F);
        discard();
    }
}
