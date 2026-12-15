package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Someone manning a heavy machine gun: where they stand behind it, as something they ride. There is nothing to see, and
 * it is gone as soon as they leave it (vanilla's sneaking) or the gun is. While they hold the trigger it fires; which
 * way is where a player looks, kept within the gun's arc, or where anyone else was pointed ({@link Gunners}).
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class GunSeat extends Entity {
    private static final EntityDataAccessor<BlockPos> GUN = SynchedEntityData.defineId(GunSeat.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(GunSeat.class, EntityDataSerializers.INT);
    /** Ticks between two noises while it fires. */
    private static final int NOISE_EVERY = 20;

    private boolean trigger;
    /** Ticks until it can fire again; below zero by what it is late. */
    private float wait;
    private long nextNoise;
    /** Where a gunner that is not a player points it, within its arc. */
    private float aimYaw, aimPitch;

    public GunSeat(EntityType<? extends GunSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Where whoever mans the gun at {@code pos}, facing {@code facing}, stands: the block behind it. */
    static Vec3 stand(BlockPos pos, Direction facing) {
        return Vec3.atBottomCenterOf(pos.relative(facing.getOpposite()));
    }

    /**
     * {@code gunner} mans the gun at {@code pos}, unless someone does, it is broken, there is no room to stand behind it,
     * or a player may not; nor from in front of it, or one in a window would be a way in. Whether they now man it.
     */
    public static boolean man(LivingEntity gunner, BlockPos pos, BlockState state) {
        if (!(gunner.level() instanceof ServerLevel level)) return false;
        if (gunner instanceof FakePlayer || gunner.isPassenger() || state.getValue(FixedWeaponBlock.BROKEN)) return false;
        if (!(level.getBlockEntity(pos) instanceof MachineGunBlockEntity gun) || gun.seat() != null) return false;
        Direction facing = state.getValue(FixedWeaponBlock.FACING);
        Vec3 behind = stand(pos, facing);
        if (gunner.position().subtract(Vec3.atBottomCenterOf(pos)).dot(Vec3.atLowerCornerOf(facing.getNormal())) > 0.5) return false;
        if (!level.noCollision(gunner, gunner.getDimensions(Pose.STANDING).makeBoundingBox(behind))) return false;
        if (gunner instanceof Player player && !PlayerActionEvent.allowed(player, FixedWeapons.ACTION)) return false;
        gun.roll(level);
        GunSeat seat = new GunSeat(FixedWeapons.SEAT.get(), level);
        seat.entityData.set(GUN, pos);
        seat.entityData.set(AMMO, gun.ammo());
        seat.moveTo(behind.x, behind.y, behind.z, facing.toYRot(), 0);
        seat.aimYaw = seat.arcYaw(gunner.getYHeadRot());
        seat.aimPitch = arcPitch(gunner.getXRot());
        // Riding something that is not in the world (a mod refused it), they could not move.
        if (!level.addFreshEntity(seat)) return false;
        if (!gunner.startRiding(seat)) {
            seat.discard();
            return false;
        }
        gun.setSeat(seat);
        seat.turn(gunner);
        return true;
    }

    /** The gun's block. */
    public BlockPos gun() {
        return entityData.get(GUN);
    }

    /** Rounds left in it. */
    public int ammo() {
        return entityData.get(AMMO);
    }

    /** {@code yaw} kept within the gun's arc, which is round the way it faces. */
    public float arcYaw(float yaw) {
        float arc = FacilityConfig.machineGunArc();
        float off = Mth.wrapDegrees(yaw - getYRot());
        return yaw + Mth.clamp(off, -arc, arc) - off;
    }

    /** {@code pitch} kept within how far the gun tilts. */
    public static float arcPitch(float pitch) {
        return Mth.clamp(pitch, -FacilityConfig.machineGunUp(), FacilityConfig.machineGunDown());
    }

    /** The gunner takes hold of the trigger, or lets it go; a player only if they may. */
    public void pull(LivingEntity gunner, boolean held) {
        trigger = held && (!(gunner instanceof Player player) || PlayerActionEvent.allowed(player, FixedWeapons.ACTION));
    }

    /** Whether its trigger is held. */
    public boolean held() {
        return trigger;
    }

    /** A gunner that is not a player points it so, kept within its arc; it looks that way. */
    void aim(float yaw, float pitch) {
        aimYaw = arcYaw(yaw);
        aimPitch = arcPitch(pitch);
        if (getFirstPassenger() instanceof LivingEntity gunner) turn(gunner);
    }

    /** Which way a gunner that is not a player has it pointed. */
    float aimYaw() {
        return aimYaw;
    }

    Vec3 aimed() {
        return Vec3.directionFromRotation(aimPitch, aimYaw);
    }

    /**
     * A gunner that is not a player looks where it has the gun pointed: so everyone sees it, and the gun, turn that way
     * (they are drawn by where its gunner looks). A player looks where they will.
     */
    private void turn(LivingEntity gunner) {
        if (gunner instanceof Player) return;
        gunner.setYRot(aimYaw);
        gunner.setYHeadRot(aimYaw);
        gunner.setYBodyRot(aimYaw);
        gunner.setXRot(aimPitch);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GUN, BlockPos.ZERO).define(AMMO, 0);
    }

    @Override
    public void tick() {
        MachineGunBlockEntity gun = level().getBlockEntity(gun()) instanceof MachineGunBlockEntity g ? g : null;
        if (gun != null) gun.setSeat(this);
        if (!(level() instanceof ServerLevel level)) return;
        if (gun == null || gun.getBlockState().getValue(FixedWeaponBlock.BROKEN) || !(getFirstPassenger() instanceof LivingEntity gunner) || !gunner.isAlive()) {
            discard();
            return;
        }
        wait = trigger ? wait - 1 : Math.max(0, wait - 1);
        while (trigger && wait <= 0) {
            if (gun.ammo() <= 0) {
                trigger = false;
                level.playSound(null, gun(), FixedWeapons.EMPTY.get(), SoundSource.BLOCKS, 1, 1);
                break;
            }
            gun.spend();
            entityData.set(AMMO, gun.ammo());
            MachineGun.fire(level, gunner, this);
            wait += 20 / FacilityConfig.machineGunRate();
            if (level.getGameTime() >= nextNoise) {
                nextNoise = level.getGameTime() + NOISE_EVERY;
                NoiseEvent.post(level, Vec3.atCenterOf(gun()), FacilityConfig.machineGunNoise(), FixedWeapons.NOISE, gunner);
            }
        }
    }

    /**
     * They stand, and look no further round than the gun turns. One that is not a player is turned after its own tick,
     * so its own looking about does not take its eyes off where it aims.
     */
    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        if (!level().isClientSide() && passenger instanceof LivingEntity gunner) turn(gunner);
        onPassengerTurned(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        if (!level().isClientSide()) return;
        float turn = arcYaw(passenger.getYRot()) - passenger.getYRot();
        passenger.yRotO += turn;
        passenger.setYRot(passenger.getYRot() + turn);
        passenger.setYHeadRot(passenger.getYRot());
        passenger.setXRot(arcPitch(passenger.getXRot()));
        passenger.xRotO = arcPitch(passenger.xRotO);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return position();
    }

    /** Off it before the player is saved, who would be saved with it. */
    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof GunSeat) event.getEntity().stopRiding();
    }

    /**
     * Never saved itself, but whoever mans it that is not a player is saved in its place, standing where it is: else they
     * would be lost with it as their chunk is saved.
     */
    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return getFirstPassenger() instanceof LivingEntity gunner && !(gunner instanceof Player) && gunner.saveAsPassenger(tag);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
