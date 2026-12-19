package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.RailMotorBlock;
import dev.apoc.lib.event.NearMissEvent;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Twin-barrel alternating hitscan autocannon for the Ark AA Ball Turret: harmonizes the active left/right barrel
 * onto the gunner's sightline, deals direct hit damage plus non-block-breaking flak splash, and sends tracers.
 */
public final class BallTurretWeapon {
    public static final Vec3 PIVOT = new Vec3(0.5, 0.5, 0.5);
    public static final double BARREL_OFFSET = 11.0 / 16.0;
    public static final double BARREL_LENGTH = 32.0 / 16.0;
    private static final double MIN_HARMONIZE_DISTANCE = 4.0;
    private static final double DEFAULT_HARMONIZE_DISTANCE = 48.0;
    /** What its rounds are, to those that hear of them going past ({@link NearMissEvent}). */
    public static final ResourceLocation ROUND = ApocFacility.id("aa_round");
    /** How fast a round flies, in blocks a tick: as fast as its tracer is drawn, so that it goes past when its tracer does. */
    public static final double ROUND_SPEED = 24;

    private BallTurretWeapon() {}

    private record Struck(Entity entity, Vec3 at) {}

    /** Fires one round from either the left or right barrel along the gunner's clamped view. */
    static void fire(ServerLevel level, ServerPlayer gunner, BallTurretSeat seat, boolean left) {
        BlockPos core = seat.turret();
        float yaw = gunner.getYRot();
        float pitch = BallTurretSeat.clampPitch(gunner.getXRot(), seat.hanging());
        Vec3 aim = Vec3.directionFromRotation(pitch, yaw);
        Vec3 right = Vec3.directionFromRotation(0.0F, yaw + 90.0F).normalize();
        double side = left ? -1.0 : 1.0;

        Vec3 pivot = Vec3.atLowerCornerOf(core).add(PIVOT);
        double range = FacilityConfig.arkAaTurretRange();
        Vec3 focus = sightFocus(level, gunner, seat, core, pivot, aim, range);

        Vec3 barrelOrigin = pivot.add(right.scale(side * BARREL_OFFSET));
        Vec3 shotDir = focus.subtract(barrelOrigin).normalize();
        Vec3 far = barrelOrigin.add(shotDir.scale(range));

        BlockHitResult wall = wall(level, core, barrelOrigin, far);
        Vec3 stop = wall == null ? far : wall.getLocation();
        List<Struck> entities = struck(level, gunner, seat, barrelOrigin, stop);
        Struck direct = entities.isEmpty() ? null : entities.getFirst();

        Vec3 end;
        boolean blockHit;
        boolean flakBurst;
        if (direct != null) {
            end = direct.at();
            blockHit = false;
            flakBurst = true;
            direct.entity().hurt(aaRound(level, gunner, end, shotDir), FacilityConfig.arkAaTurretDamage());
        } else if (wall != null && wall.getType() == HitResult.Type.BLOCK) {
            end = wall.getLocation();
            blockHit = true;
            flakBurst = true;
            RailMotorBlock.onWeaponHit(level, gunner, wall.getBlockPos());
        } else {
            end = far;
            blockHit = false;
            flakBurst = false;
        }

        if (flakBurst) {
            applyFlakSplash(level, gunner, seat, direct == null ? null : direct.entity(), end);
        }

        Vec3 muzzle = barrelOrigin.distanceToSqr(end) < BARREL_LENGTH * BARREL_LENGTH
                ? barrelOrigin
                : barrelOrigin.add(shotDir.scale(BARREL_LENGTH));
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, FixedWeapons.AA_FIRE.get(), SoundSource.BLOCKS,
                1.6F, 0.95F + level.random.nextFloat() * 0.1F);
        // What it hit was not missed: nor, for one of a big thing's parts (a dragon's wing), the thing itself.
        Entity hit = direct == null ? null : direct.entity();
        Entity whole = hit instanceof PartEntity<?> part ? part.getParent() : hit;
        List<NearMissEvent> past = NearMissEvent.along(level, muzzle, end, gunner, ROUND, ROUND_SPEED, e -> e == seat || e == hit || e == whole);

        // Those that see the turret or where the round ends, and those it went past, if they see neither: all may see it.
        WeaponPayloads.TurretShot packet = new WeaponPayloads.TurretShot(
                seat.getId(), muzzle, end, blockHit, flakBurst, left);
        Set<ServerPlayer> seeing = new LinkedHashSet<>(level.getChunkSource().chunkMap.getPlayers(new ChunkPos(core), false));
        seeing.addAll(level.getChunkSource().chunkMap.getPlayers(new ChunkPos(BlockPos.containing(end)), false));
        for (NearMissEvent e : past) if (e.target() instanceof ServerPlayer player) seeing.add(player);
        for (ServerPlayer player : seeing) {
            if (player.connection.hasChannel(WeaponPayloads.TurretShot.TYPE)) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }

    private static Vec3 sightFocus(
            ServerLevel level, ServerPlayer gunner, BallTurretSeat seat,
            BlockPos core, Vec3 pivot, Vec3 aim, double range) {
        Vec3 sightFar = pivot.add(aim.scale(range));
        BlockHitResult wall = wall(level, core, pivot, sightFar);
        Vec3 stop = wall == null ? sightFar : wall.getLocation();
        List<Struck> entities = struck(level, gunner, seat, pivot, stop);
        Vec3 focus = !entities.isEmpty()
                ? entities.getFirst().at()
                : (wall != null && wall.getType() == HitResult.Type.BLOCK
                        ? wall.getLocation()
                        : pivot.add(aim.scale(DEFAULT_HARMONIZE_DISTANCE)));
        if (pivot.distanceToSqr(focus) < MIN_HARMONIZE_DISTANCE * MIN_HARMONIZE_DISTANCE) {
            return pivot.add(aim.scale(MIN_HARMONIZE_DISTANCE));
        }
        return focus;
    }

    private static void applyFlakSplash(
            ServerLevel level, ServerPlayer gunner, BallTurretSeat seat,
            @Nullable Entity directEntity, Vec3 burstAt) {
        double radius = FacilityConfig.arkAaTurretSplashRadius();
        float maxSplash = FacilityConfig.arkAaTurretSplashDamage();
        if (radius <= 0.0 || maxSplash <= 0.0F) return;

        double radiusSq = radius * radius;
        AABB box = new AABB(burstAt, burstAt).inflate(radius);
        for (Entity target : level.getEntities(gunner, box, e -> e != seat && e != directEntity && e.canBeHitByProjectile() && !e.isSpectator())) {
            double distSq = target.getBoundingBox().distanceToSqr(burstAt);
            if (distSq > radiusSq) continue;
            float dmg = (float) (maxSplash * (1.0 - 0.5 * Math.sqrt(distSq) / radius));
            Vec3 pushDir = target.getBoundingBox().getCenter().subtract(burstAt);
            Vec3 norm = pushDir.lengthSqr() > 1.0e-6 ? pushDir.normalize() : new Vec3(0.0, 1.0, 0.0);
            target.hurt(aaRound(level, gunner, target.getBoundingBox().getCenter(), norm), dmg);
        }
    }

    /** Raycasts blocks from {@code from} to {@code to}, ignoring the turret's own {@code 3x3x3} volume. */
    private static @Nullable BlockHitResult wall(ServerLevel level, BlockPos core, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (l, at) -> {
            if (!l.isLoaded(at)) {
                BlockHitResult edge = Shapes.block().clip(from, to, at);
                return BlockHitResult.miss(edge == null ? from : edge.getLocation(), Direction.UP, at.immutable());
            }
            if (Math.abs(at.getX() - core.getX()) <= 1
                    && Math.abs(at.getY() - core.getY()) <= 1
                    && Math.abs(at.getZ() - core.getZ()) <= 1) {
                return null;
            }
            BlockState state = l.getBlockState(at);
            return state.getCollisionShape(l, at).clip(from, to, at.immutable());
        }, l -> null);
    }

    private static List<Struck> struck(ServerLevel level, ServerPlayer gunner, BallTurretSeat seat, Vec3 from, Vec3 to) {
        return level.getEntities(gunner, new AABB(from, to).inflate(1.0),
                e -> e != seat && e.canBeHitByProjectile() && !e.isSpectator()).stream()
                .flatMap(e -> {
                    AABB box = e.getBoundingBox().inflate(e.getPickRadius());
                    Optional<Vec3> at = box.contains(from) ? Optional.of(from) : box.clip(from, to);
                    return at.map(p -> new Struck(e, p)).stream();
                })
                .sorted(Comparator.comparingDouble(s -> s.at().distanceToSqr(from)))
                .toList();
    }

    private static DamageSource aaRound(ServerLevel level, ServerPlayer gunner, Vec3 at, Vec3 aim) {
        Marker round = new Marker(EntityType.MARKER, level);
        round.setPos(at.subtract(aim.scale(0.5)));
        round.setDeltaMovement(aim.scale(4.0));
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(FixedWeapons.AA_TURRET_DAMAGE),
                round, gunner);
    }
}
