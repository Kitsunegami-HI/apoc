package dev.apoc.facility.weapon;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.CeilingRailNetwork;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.lib.event.NoiseEvent;
import java.util.Comparator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Firing, impact resolution, arming-distance checks, rear Venturi backblast, and non-terrain-breaking HE detonation
 * for {@link EmplacementBlock} weapons.
 */
public final class OrdnanceWeapons {
    private static final double BACKBLAST_COS = Math.cos(Math.toRadians(28.0));
    private static final double REFLECTION_DISTANCE = 1.8;
    private static final float REFLECTION_DAMAGE = 8.0F;

    private OrdnanceWeapons() {}

    /** {@code gunner} fires one round: a player where they look, anyone else where they have it pointed. */
    static void fire(ServerLevel level, LivingEntity gunner, EmplacementSeat seat, EmplacementBlockEntity be) {
        BlockPos gunPos = seat.gun();
        EmplacementKind kind = be.kind();
        float yaw = seat.barrelYaw(gunner);
        float pitch = seat.barrelPitch(gunner);
        Vec3 aim = Vec3.directionFromRotation(pitch, yaw);
        Vec3 pivot = Vec3.atLowerCornerOf(gunPos).add(kind.pivot());
        Vec3 muzzle = pivot.add(aim.scale(kind.barrel()));

        EntityType<OrdnanceProjectile> entityType = switch (kind) {
            case GRENADE_LAUNCHER -> FixedWeapons.GRENADE_ROUND.get();
            case MORTAR -> FixedWeapons.MORTAR_SHELL.get();
            case RECOILLESS_RIFLE -> FixedWeapons.RECOILLESS_ROUND.get();
        };
        OrdnanceProjectile round = new OrdnanceProjectile(entityType, level, kind);
        round.setOwner(gunner);
        round.setOriginGun(gunPos);
        Vec3 vel = aim.scale(kind.speed());

        BlockHitResult boreBlocked = OrdnanceProjectile.raycastBlocks(level, gunPos, pivot, muzzle);
        if (boreBlocked != null) {
            round.setPos(boreBlocked.getLocation());
            handleImpact(level, round, boreBlocked, vel, pivot.distanceTo(boreBlocked.getLocation()));
        } else {
            round.setPos(muzzle.x, muzzle.y, muzzle.z);
            round.setDeltaMovement(vel);
            level.addFreshEntity(round);
        }

        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, kind.fireSound(), SoundSource.BLOCKS,
                2.0F, 0.95F + level.random.nextFloat() * 0.1F);

        WeaponPayloads.EmplacementShot shotPacket = new WeaponPayloads.EmplacementShot(
                seat.getId(), kind.ordinal(), muzzle, aim);
        sendTracking(level, gunPos, WeaponPayloads.EmplacementShot.TYPE, shotPacket);

        if (kind == EmplacementKind.RECOILLESS_RIFLE) {
            applyBackblast(level, gunner, seat, gunPos, pivot, aim);
        }
    }

    static void handleImpact(
            ServerLevel level, OrdnanceProjectile projectile, HitResult hit, Vec3 vel, double distanceTraveled) {
        EmplacementKind kind = projectile.kind();
        Entity owner = projectile.getOwner();
        Vec3 at = hit.getLocation();
        Vec3 burstAt = hit instanceof BlockHitResult blockHit
                ? at.add(Vec3.atLowerCornerOf(blockHit.getDirection().getNormal()).scale(0.15))
                : at;

        switch (kind) {
            case GRENADE_LAUNCHER -> {
                if (distanceTraveled < FacilityConfig.grenadeLauncherArmingDistance()) {
                    if (hit instanceof EntityHitResult entityHit) {
                        entityHit.getEntity().hurt(
                                directionalDamage(level, FixedWeapons.GRENADE_DUD_DAMAGE, owner, at, vel),
                                FacilityConfig.grenadeLauncherDirectDudDamage());
                    }
                    dudImpact(level, burstAt);
                } else {
                    detonate(level, owner, burstAt, null,
                            FacilityConfig.grenadeLauncherBlastDamage(),
                            FacilityConfig.grenadeLauncherBlastRadius(), 1.5);
                }
            }
            case MORTAR -> {
                if (distanceTraveled < FacilityConfig.mortarArmingDistance()) {
                    dudImpact(level, burstAt);
                } else {
                    detonate(level, owner, burstAt, null,
                            FacilityConfig.mortarBlastDamage(),
                            FacilityConfig.mortarBlastRadius(), 2.5);
                }
            }
            case RECOILLESS_RIFLE -> {
                Entity direct = null;
                if (hit instanceof EntityHitResult entityHit) {
                    direct = entityHit.getEntity();
                    direct.hurt(
                            directionalDamage(level, FixedWeapons.RECOILLESS_DAMAGE, owner, at, vel),
                            FacilityConfig.recoillessDirectDamage());
                }
                detonate(level, owner, burstAt, direct,
                        FacilityConfig.recoillessBlastDamage(),
                        FacilityConfig.recoillessBlastRadius(), 2.0);
            }
        }
    }

    private static void dudImpact(ServerLevel level, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.5F, 1.5F);
        sendTracking(level, BlockPos.containing(at), WeaponPayloads.OrdnanceBlast.TYPE,
                new WeaponPayloads.OrdnanceBlast(at, 0.0F, true));
    }

    private static void applyBackblast(
            ServerLevel level, LivingEntity gunner, EmplacementSeat seat,
            BlockPos gunPos, Vec3 pivot, Vec3 aim) {
        Vec3 backDir = aim.scale(-1.0);
        Vec3 nozzle = pivot.subtract(aim.scale(EmplacementKind.RECOILLESS_RIFLE.breechBack()));

        // Reflected overpressure injures the gunner if a solid wall stands directly behind the Venturi nozzle.
        BlockHitResult wallBehind = OrdnanceProjectile.raycastBlocks(
                level, gunPos, nozzle, nozzle.add(backDir.scale(REFLECTION_DISTANCE)));
        if (wallBehind != null) {
            gunner.hurt(directionalDamage(level, FixedWeapons.BACKBLAST_DAMAGE, null, wallBehind.getLocation(), aim),
                    REFLECTION_DAMAGE);
        }

        double range = FacilityConfig.recoillessBackblastRange();
        float dmg = FacilityConfig.recoillessBackblastDamage();
        if (range <= 0.0 || dmg <= 0.0F) return;

        AABB area = new AABB(nozzle, nozzle.add(backDir.scale(range))).inflate(2.5);
        for (Entity target : level.getEntities(seat, area,
                e -> e != gunner && whole(e) == e && e.canBeHitByProjectile() && !e.isSpectator())) {
            Vec3 center = target.getBoundingBox().getCenter();
            Vec3 delta = center.subtract(nozzle);
            double dist = delta.length();
            if (dist > range || dist < 1.0e-4) continue;
            if (delta.scale(1.0 / dist).dot(backDir) < BACKBLAST_COS) continue;
            if (OrdnanceProjectile.raycastBlocks(level, gunPos, nozzle, center) != null) continue;
            target.hurt(directionalDamage(level, FixedWeapons.BACKBLAST_DAMAGE, gunner, nozzle, backDir), dmg);
            target.igniteForSeconds(3);
        }
    }

    /** Whom {@code e} is a piece of, if it is one of a living thing's (a lying infected's leg); else {@code e}. A blast finds it once, not each piece. */
    private static Entity whole(Entity e) {
        return e instanceof net.neoforged.neoforge.entity.PartEntity<?> part && part.getParent() instanceof LivingEntity body ? body : e;
    }

    /** Deals cover-occluded HE blast damage and shatters fragile glass without breaking structural blocks. */
    public static void detonate(
            ServerLevel level, @Nullable Entity attacker, Vec3 center, @Nullable Entity directTarget,
            float maxDamage, double radius, double glassBreakRadius) {
        if (radius > 0.0 && maxDamage > 0.0F) {
            Entity struck = directTarget == null ? null : whole(directTarget);
            AABB area = new AABB(center, center).inflate(radius);
            double radiusSq = radius * radius;
            for (Entity target : level.getEntities((Entity) null, area,
                    e -> e != struck && whole(e) == e
                            && !(e instanceof EmplacementSeat) && !(e instanceof BallTurretSeat)
                            && e.canBeHitByProjectile() && !e.isSpectator())) {
                double distSq = target.getBoundingBox().distanceToSqr(center);
                if (distSq > radiusSq) continue;
                float seen = Explosion.getSeenPercent(center, target);
                if (seen <= 0.0F) continue;
                double dist = Math.sqrt(distSq);
                double falloff = Math.max(0.25, 1.0 - 0.75 * (dist / radius)) * seen;
                Vec3 dir = target.getBoundingBox().getCenter().subtract(center);
                Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
                target.hurt(directionalDamage(level, FixedWeapons.ORDNANCE_DAMAGE, attacker, center, norm),
                        (float) (maxDamage * falloff));
            }
        }

        shatterGlass(level, attacker, center, glassBreakRadius);
        CeilingRailNetwork.applyBlast(level, center, (float) Math.min(radius, 4.2), attacker);

        level.playSound(null, center.x, center.y, center.z, FixedWeapons.ORDNANCE_EXPLODE.get(),
                SoundSource.BLOCKS, 2.5F, 0.9F + level.random.nextFloat() * 0.15F);
        NoiseEvent.post(level, center, 64.0F, FixedWeapons.ORDNANCE_NOISE, attacker);
        // It is no explosion of the game's, which tell of themselves.
        Reactors.struck(level, center);
        sendTracking(level, BlockPos.containing(center), WeaponPayloads.OrdnanceBlast.TYPE,
                new WeaponPayloads.OrdnanceBlast(center, (float) radius, false));
    }

    private static void shatterGlass(ServerLevel level, @Nullable Entity attacker, Vec3 center, double radius) {
        int r = Mth.ceil(radius);
        double rSq = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(Tags.Blocks.GLASS_BLOCKS) && !state.is(Tags.Blocks.GLASS_PANES)) continue;
            if (state.getDestroySpeed(level, pos) < 0) continue;
            if (attacker instanceof ServerPlayer sp) {
                if (!level.mayInteract(sp, pos)) continue;
                if (CommonHooks.fireBlockBreak(level, sp.gameMode.getGameModeForPlayer(), sp, pos, state).isCanceled()) continue;
            }
            level.destroyBlock(pos, false, attacker);
        }
    }

    private static DamageSource directionalDamage(
            ServerLevel level, ResourceKey<DamageType> key, @Nullable Entity attacker, Vec3 at, Vec3 dir) {
        Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
        Marker marker = new Marker(EntityType.MARKER, level);
        marker.setPos(at.subtract(norm.scale(0.5)));
        marker.setDeltaMovement(norm.scale(3.0));
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),
                marker, attacker);
    }

    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void sendTracking(
            ServerLevel level, BlockPos pos,
            net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type, T payload) {
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false)) {
            if (player.connection.hasChannel(type)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    /** Highest priority shortest check comparator if needed by tests. */
    static boolean isSandbag(BlockState state) {
        return state.getBlock() instanceof SandbagBlock;
    }
}
