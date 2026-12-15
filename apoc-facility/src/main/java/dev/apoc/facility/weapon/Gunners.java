package dev.apoc.facility.weapon;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.service.FixedWeaponQuery;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * The lib's {@link FixedWeaponQuery}: the heavy machine guns and the three emplacements, for anyone to man (the ark's
 * ball turrets are not among them). Whoever is not a player is pointed by {@link #aim}, worked out from each weapon's
 * own rounds, and fires where it is pointed; a player still points by looking. Their rounds are the weapon's one store.
 */
public final class Gunners implements FixedWeaponQuery {
    public static final FixedWeaponQuery QUERY = new Gunners();
    /** How near where its gunner stands one must be to man a weapon by this. */
    private static final double MAN_REACH = 2;

    /** Each emplacement's least and most range, worked out for the numbers it was last worked out with. */
    private static final Map<EmplacementKind, Reach> REACH = new EnumMap<>(EmplacementKind.class);

    private record Reach(double speed, float up, float down, double safety, double min, double max) {}

    private Gunners() {}

    @Override
    public List<Weapon> near(ServerLevel level, Vec3 around, double radius) {
        List<Weapon> found = new ArrayList<>();
        double r2 = radius * radius;
        int x0 = SectionPos.blockToSectionCoord(Mth.floor(around.x - radius)), x1 = SectionPos.blockToSectionCoord(Mth.floor(around.x + radius));
        int z0 = SectionPos.blockToSectionCoord(Mth.floor(around.z - radius)), z1 = SectionPos.blockToSectionCoord(Mth.floor(around.z + radius));
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                // Only what is loaded: looking does not load it.
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof MachineGunBlockEntity || be instanceof EmplacementBlockEntity)) continue;
                    if (Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(around) > r2) continue;
                    Weapon weapon = weapon(level, be);
                    if (weapon != null) found.add(weapon);
                }
            }
        }
        return found;
    }

    @Override
    public @Nullable Weapon at(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) ? weapon(level, level.getBlockEntity(pos)) : null;
    }

    @Override
    public @Nullable Weapon manning(LivingEntity gunner) {
        BlockPos gun = gun(gunner);
        return gun != null && gunner.level() instanceof ServerLevel level ? at(level, gun) : null;
    }

    @Override
    public boolean man(LivingEntity gunner, BlockPos pos) {
        if (!(gunner.level() instanceof ServerLevel level) || !level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof FixedWeaponBlock) || state.getValue(FixedWeaponBlock.BROKEN)) return false;
        Direction facing = state.getValue(FixedWeaponBlock.FACING);
        if (state.getBlock() instanceof HeavyMachineGunBlock) {
            return within(gunner, GunSeat.stand(pos, facing)) && GunSeat.man(gunner, pos, state);
        }
        if (state.getBlock() instanceof EmplacementBlock block) {
            Vec3 stand = EmplacementSeat.standPosition(level, gunner, gunner.getDimensions(Pose.STANDING), pos, facing, block.kind());
            return stand != null && within(gunner, stand) && EmplacementSeat.man(gunner, pos, state);
        }
        return false;
    }

    private static boolean within(LivingEntity gunner, Vec3 stand) {
        return gunner.position().distanceToSqr(stand) <= MAN_REACH * MAN_REACH;
    }

    /** A player points by looking: not by this. */
    @Override
    public boolean aim(LivingEntity gunner, Vec3 at) {
        if (gunner instanceof Player) return false;
        if (gunner.getVehicle() instanceof GunSeat seat) {
            Vec3 pivot = Vec3.atLowerCornerOf(seat.gun()).add(MachineGun.PIVOT), to = at.subtract(pivot);
            float yaw = yaw(to, seat.aimYaw()), pitch = (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
            seat.aim(yaw, pitch);
            return same(seat.arcYaw(yaw), yaw) && same(GunSeat.arcPitch(pitch), pitch)
                    && to.length() <= FacilityConfig.machineGunRange() + MachineGun.BARREL;
        }
        if (gunner.getVehicle() instanceof EmplacementSeat seat) {
            EmplacementKind kind = seat.kind();
            Vec3 pivot = Vec3.atLowerCornerOf(seat.gun()).add(kind.pivot()), to = at.subtract(pivot);
            float yaw = yaw(to, seat.aimYaw());
            Ballistics.Shot shot = Ballistics.solve(kind, to.horizontalDistance(), to.y,
                    EmplacementSeat.barrelUp(kind), EmplacementSeat.barrelDown(kind), kind == EmplacementKind.MORTAR);
            seat.aim(yaw, shot.pitch());
            return same(seat.arcYaw(yaw), yaw) && shot.hits();
        }
        return false;
    }

    /** Whether two angles are the same, but for rounding. */
    private static boolean same(float a, float b) {
        return Math.abs(Mth.wrapDegrees(a - b)) < 1.0e-3F;
    }

    /** The yaw that looks along {@code to}; {@code otherwise} straight up or down it. */
    private static float yaw(Vec3 to, float otherwise) {
        return to.horizontalDistanceSqr() < 1.0e-12 ? otherwise : (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG);
    }

    @Override
    public void trigger(LivingEntity gunner, boolean held) {
        if (gunner.getVehicle() instanceof GunSeat seat) seat.pull(gunner, held);
        else if (gunner.getVehicle() instanceof EmplacementSeat seat) seat.pull(gunner, held);
    }

    @Override
    public void leave(LivingEntity gunner) {
        if (gun(gunner) != null) gunner.stopRiding();
    }

    /** The block of the weapon {@code gunner} mans; null for none. */
    private static @Nullable BlockPos gun(LivingEntity gunner) {
        if (gunner.getVehicle() instanceof GunSeat seat) return seat.gun();
        if (gunner.getVehicle() instanceof EmplacementSeat seat) return seat.gun();
        return null;
    }

    /**
     * The weapon {@code be} is, if it works. What is in it is rolled first as it would be as it is manned (once in a
     * region's epoch), so the rounds told are the rounds there.
     */
    private static @Nullable Weapon weapon(ServerLevel level, @Nullable BlockEntity be) {
        if (be == null || be.isRemoved()) return null;
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof FixedWeaponBlock) || state.getValue(FixedWeaponBlock.BROKEN)) return null;
        BlockPos pos = be.getBlockPos();
        Direction facing = state.getValue(FixedWeaponBlock.FACING);
        Vec3 ahead = Vec3.atLowerCornerOf(facing.getNormal());
        if (be instanceof MachineGunBlockEntity gun) {
            gun.roll(level);
            return new Weapon(pos, Kind.MACHINE_GUN, GunSeat.stand(pos, facing), Vec3.atLowerCornerOf(pos).add(MachineGun.PIVOT), ahead,
                    FacilityConfig.machineGunArc(), FacilityConfig.machineGunUp(), FacilityConfig.machineGunDown(),
                    0, FacilityConfig.machineGunRange() + MachineGun.BARREL, gun.ammo(), gun.seat() != null);
        }
        if (be instanceof EmplacementBlockEntity emplacement && state.getBlock() instanceof EmplacementBlock block) {
            EmplacementKind kind = block.kind();
            emplacement.roll(level);
            Vec3 stand = EmplacementSeat.standPosition(level, null, EntityType.PLAYER.getDimensions(), pos, facing, kind);
            if (stand == null) stand = GunSeat.stand(pos, facing);
            Reach reach = reach(kind);
            boolean indirect = kind == EmplacementKind.MORTAR;
            return new Weapon(pos, kind(kind), stand, Vec3.atLowerCornerOf(pos).add(kind.pivot()), ahead, kind.arc(),
                    indirect ? 90 : -kind.minPitch(), indirect ? 90 : kind.maxPitch(),
                    reach.min, reach.max, emplacement.ammo(), emplacement.seat() != null);
        }
        return null;
    }

    private static Kind kind(EmplacementKind kind) {
        return switch (kind) {
            case GRENADE_LAUNCHER -> Kind.GRENADE_LAUNCHER;
            case MORTAR -> Kind.MORTAR;
            case RECOILLESS_RIFLE -> Kind.RECOILLESS_RIFLE;
        };
    }

    /**
     * How near and far from its pivot {@code kind} is of use, on the level: as far as its rounds come back down to the
     * pivot's height, pitched anywhere it goes; as near as a mortar's steepest shell comes down, or a round goes before
     * its fuze is armed (from the muzzle, so the barrel's length further).
     */
    private static Reach reach(EmplacementKind kind) {
        float up = EmplacementSeat.barrelUp(kind), down = EmplacementSeat.barrelDown(kind);
        double safety = switch (kind) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherArmingDistance();
            case MORTAR -> FacilityConfig.mortarArmingDistance();
            case RECOILLESS_RIFLE -> 0;
        };
        Reach known = REACH.get(kind);
        if (known != null && known.speed == kind.speed() && known.up == up && known.down == down && known.safety == safety) return known;
        double min = safety > 0 ? safety + kind.barrel() : 0;
        if (kind == EmplacementKind.MORTAR) min = Math.max(min, Ballistics.reach(kind, up));
        Reach reach = new Reach(kind.speed(), up, down, safety, min, Ballistics.furthest(kind, up, down));
        REACH.put(kind, reach);
        return reach;
    }
}
