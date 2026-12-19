package dev.apoc.facility.weapon;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.RailMotorBlock;
import dev.apoc.facility.military.SandbagBlock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A heavy machine gun's round: it strikes at once, from the muzzle to whatever is in a player's sights, or along where
 * anyone else has the gun pointed.
 */
public final class MachineGun {
    /** Where the gun turns, in its block, and how far out its muzzle is from there: the model's. */
    public static final Vec3 PIVOT = new Vec3(0.5, 19.6 / 16, 0.5);
    public static final double BARREL = 24.0 / 16;
    /** Sandbags this near the gun are its own cover, which it shoots over. */
    private static final double COVER = 3;

    private MachineGun() {}

    /** Something in a round's way, and where. */
    private record Struck(Entity entity, Vec3 at) {}

    /** {@code gunner} fires one round: a player where they look, anyone else where they have it pointed. */
    static void fire(ServerLevel level, LivingEntity gunner, GunSeat seat) {
        BlockPos gun = seat.gun();
        double range = FacilityConfig.machineGunRange();
        Vec3 pivot = Vec3.atLowerCornerOf(gun).add(PIVOT);
        Vec3 aim = gunner instanceof ServerPlayer player ? aim(level, player, seat, pivot, range) : seat.aimed();
        // Looked for from where the gun turns: what its barrel is in, it hits.
        Vec3 muzzle = pivot.add(aim.scale(BARREL)), to = muzzle.add(aim.scale(range)), from = pivot, end = null;
        boolean block = false;
        int targets = FacilityConfig.machineGunTargets();
        float damage = FacilityConfig.machineGunDamage();
        Set<Entity> done = new HashSet<>();
        while (end == null) {
            BlockHitResult wall = wall(level, gun, from, to);
            Vec3 stop = wall == null ? to : wall.getLocation();
            for (Struck s : struck(level, gunner, from, stop)) {
                if (!done.add(s.entity)) continue;
                s.entity.hurt(round(level, gunner, s.at, aim), damage);
                damage *= FacilityConfig.machineGunPierce();
                if (done.size() == targets) {
                    end = s.at;
                    break;
                }
            }
            if (end != null) break;
            if (wall != null && shatter(level, gunner, wall)) {
                from = stop;
                continue;
            }
            if (wall != null && wall.getType() == HitResult.Type.BLOCK) {
                RailMotorBlock.onWeaponHit(level, gunner instanceof ServerPlayer sp ? sp : null, wall.getBlockPos());
            }
            end = stop;
            block = wall != null && wall.getType() == HitResult.Type.BLOCK;
        }
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, FixedWeapons.FIRE.get(), SoundSource.PLAYERS, 4, 0.95F + level.getRandom().nextFloat() * 0.1F);
        // What is right in front of the gun has the muzzle in it: the flash is seen on this side of it.
        Vec3 flash = pivot.add(aim.scale(Math.min(BARREL, pivot.distanceTo(end) - 0.1)));
        WeaponPayloads.Shot shot = new WeaponPayloads.Shot(seat.getId(), flash, end, block);
        for (ServerPlayer p : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(gun), false)) {
            if (p.connection.hasChannel(WeaponPayloads.Shot.TYPE)) PacketDistributor.sendToPlayer(p, shot);
        }
    }

    /**
     * Which way the barrel points: at what is in the gunner's sights, who looks over it, as far as it turns. At anything
     * all but touching it, the way they look.
     */
    private static Vec3 aim(ServerLevel level, ServerPlayer gunner, GunSeat seat, Vec3 pivot, double range) {
        Vec3 look = Vec3.directionFromRotation(GunSeat.arcPitch(gunner.getXRot()), seat.arcYaw(gunner.getYRot()));
        Vec3 eye = gunner.getEyePosition(), far = eye.add(look.scale(range));
        BlockHitResult wall = wall(level, seat.gun(), eye, far);
        Vec3 sighted = wall == null ? far : wall.getLocation();
        List<Struck> seen = struck(level, gunner, eye, sighted);
        if (!seen.isEmpty()) sighted = seen.getFirst().at;
        if (sighted.distanceToSqr(pivot) < 4) return look;
        Vec3 to = sighted.subtract(pivot).normalize();
        float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG), pitch = (float) (-Math.asin(to.y) * Mth.RAD_TO_DEG);
        return Vec3.directionFromRotation(GunSeat.arcPitch(pitch), seat.arcYaw(yaw));
    }

    /**
     * The first block that stops a round on its way; null for none. The gun and its cover do not. What is not loaded does:
     * looking would load it.
     */
    private static @Nullable BlockHitResult wall(ServerLevel level, BlockPos gun, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (l, at) -> {
            if (!l.isLoaded(at)) {
                BlockHitResult edge = Shapes.block().clip(from, to, at);
                return BlockHitResult.miss(edge == null ? from : edge.getLocation(), Direction.UP, at.immutable());
            }
            BlockState state = l.getBlockState(at);
            if (at.equals(gun) || state.getBlock() instanceof SandbagBlock && at.closerThan(gun, COVER)) return null;
            return state.getCollisionShape(l, at).clip(from, to, at.immutable());
        }, l -> null);
    }

    /** What a round strikes between two points, in order. */
    private static List<Struck> struck(ServerLevel level, LivingEntity gunner, Vec3 from, Vec3 to) {
        return level.getEntities(gunner, new AABB(from, to).inflate(1), e -> e.canBeHitByProjectile() && !e.isSpectator()).stream()
                .flatMap(e -> {
                    AABB box = e.getBoundingBox().inflate(e.getPickRadius());
                    Optional<Vec3> at = box.contains(from) ? Optional.of(from) : box.clip(from, to);
                    return at.map(p -> new Struck(e, p)).stream();
                })
                .sorted(Comparator.comparingDouble(s -> s.at.distanceToSqr(from))).toList();
    }

    /**
     * The hit of a round that came along {@code aim} to {@code at}. What struck is a marker there, moving as a round does:
     * by that apoc-mobs tells a hit to the core and apoc-medical the part of the body. It is never in the world.
     */
    private static DamageSource round(ServerLevel level, LivingEntity gunner, Vec3 at, Vec3 aim) {
        Marker round = new Marker(EntityType.MARKER, level);
        round.setPos(at.subtract(aim.scale(0.5)));
        round.setDeltaMovement(aim.scale(3));
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(FixedWeapons.MACHINE_GUN_DAMAGE), round, gunner);
    }

    /** Breaks the glass a round came to, if it is: a player's round only where they could break it, anyone else's as a blast does. */
    private static boolean shatter(ServerLevel level, LivingEntity gunner, BlockHitResult wall) {
        if (wall.getType() != HitResult.Type.BLOCK) return false;
        BlockPos pos = wall.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(Tags.Blocks.GLASS_BLOCKS) && !state.is(Tags.Blocks.GLASS_PANES)) return false;
        if (state.getDestroySpeed(level, pos) < 0) return false;
        if (gunner instanceof ServerPlayer player && (!level.mayInteract(player, pos)
                || CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled())) return false;
        return level.destroyBlock(pos, false, gunner);
    }
}
